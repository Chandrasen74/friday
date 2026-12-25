package com.friday.assistant.agent

import com.friday.assistant.accessibility.FridayAccessibilityService
import kotlinx.coroutines.flow.StateFlow

/**
 * Connects the agent's screen-reading and action-execution pieces
 * ([NodeTreeReader], [ScreenSummaryFormatter], [AccessibilityActionExecutor])
 * to the running [FridayAccessibilityService] instance.
 *
 * Every entry point is null-tolerant: the system can destroy the accessibility
 * service at any time, so [FridayAccessibilityService.instance] may be null
 * even immediately after it was non-null. Callers get a null result or a
 * failed [AgentActionResult] instead of an exception.
 */
object AgentBridge {

    /** True while the accessibility service is bound and reporting itself. */
    fun isServiceConnected(): Boolean = FridayAccessibilityService.instance != null

    /**
     * Live binding state for UI screens to observe. Emits immediately with the
     * current value and updates when the service connects, unbinds, or is
     * destroyed, so status does not go stale while a screen stays open.
     */
    val serviceConnected: StateFlow<Boolean>
        get() = FridayAccessibilityService.connected

    /**
     * Captures the current screen into a [ScreenSummary], or null when the
     * service is not connected. The activity name is not resolved in this
     * stage, so it is reported as null.
     */
    fun captureScreenSummary(): ScreenSummary? {
        val service = FridayAccessibilityService.instance ?: return null
        val root = service.rootInActiveWindow
        val pkg = root?.packageName?.toString()
        return NodeTreeReader.read(root, pkg, activityName = null)
    }

    /**
     * Captures the current screen and formats it for LLM context, or null
     * when the service is not connected. [maxChars] bounds the output size.
     */
    fun captureScreenText(maxChars: Int = 6000): String? {
        val summary = captureScreenSummary() ?: return null
        return ScreenSummaryFormatter.format(summary, maxChars)
    }

    /**
     * An [AccessibilityActionExecutor] whose service provider resolves to the
     * current [FridayAccessibilityService.instance] on every call.
     */
    fun executor(): AccessibilityActionExecutor =
        AccessibilityActionExecutor { FridayAccessibilityService.instance }

    /**
     * Resolves a trustworthy label for [selector] against the live screen, or
     * null when the service is gone or the node has no usable label. The
     * confirmation gate uses this to classify and describe nodeId-only
     * actions, and fails closed when it returns null.
     */
    fun describeTarget(selector: UiSelector): String? {
        val service = FridayAccessibilityService.instance ?: return null
        return AccessibilityActionExecutor { service }
            .labelFor(selector) { service.rootInActiveWindow }
    }

    /**
     * Performs [action] against the live UI. Returns a failed result when the
     * accessibility service is not connected; otherwise delegates to the
     * executor with a single captured service instance to avoid TOCTOU between
     * the null check and execution.
     */
    suspend fun execute(action: AgentAction): AgentActionResult {
        val service = FridayAccessibilityService.instance
            ?: return AgentActionResult(
                false,
                "Accessibility service is not connected. " +
                    "Enable F.R.I.D.A.Y. in Android Accessibility settings."
            )
        // Use the same captured service instance for both the executor provider
        // and the root supplier to prevent TOCTOU if the service is destroyed
        // between the null check and the executor call.
        return AccessibilityActionExecutor { service }
            .execute(action) { service.rootInActiveWindow }
    }
}