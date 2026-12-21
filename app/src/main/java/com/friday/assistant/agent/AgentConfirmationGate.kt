package com.friday.assistant.agent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Gates sensitive [AgentAction]s behind a user confirmation.
 *
 * When [confirmEnabled] is false or the action is not sensitive, [execute] is
 * called directly and the gate is invisible. When both are true,
 * [requestConfirmation] is consulted first and its [AgentConfirmationOutcome]
 * maps onto the step result:
 * - [AgentConfirmationOutcome.ALLOWED]: run the action after a brief settle
 *   delay (see [allowedSettleDelayMs]), re-verifying a resolved nodeId-only
 *   target first (see the TOCTOU guard below).
 * - [AgentConfirmationOutcome.DENIED]: fail the step with [DENIED_MESSAGE]
 *   and reason [AgentResultReason.DENIED].
 * - [AgentConfirmationOutcome.TIMED_OUT]: fail the step with
 *   [TIMED_OUT_MESSAGE] and reason [AgentResultReason.TIMED_OUT].
 *
 * nodeId-only actions: a Click/LongClick/TypeText whose selector only carries
 * [UiSelector.nodeId] has no label to classify. [resolveLabel] resolves the id
 * against the live screen; when it returns a trustworthy label the action is
 * classified and described using that label. When it cannot, the gate fails
 * closed ([UNRESOLVED_TARGET_MESSAGE]) instead of running the action ungated,
 * unless the action's own reason already classifies it as sensitive (then the
 * normal confirmation is shown). This is intentionally conservative: the
 * confirmation setting must never be bypassed by an unlabelled target.
 *
 * TOCTOU guard: a nodeId is a reference into the live node tree, so the node
 * it points at can change between the dialog and execution. When a label was
 * resolved and shown to the user (the confirmed label), the ALLOWED path
 * re-runs [resolveLabel] for the same selector after [allowedSettleDelayMs]
 * and compares the fresh label with the confirmed one: if it is null or
 * differs, the gate fails the step with [UNRESOLVED_TARGET_MESSAGE] instead
 * of executing. Residual limitation: when no label could be resolved at
 * dialog time and the action was gated by its sensitive reason alone (the
 * reason fallback above), there is no confirmed label to compare against, so
 * that path keeps the pre-existing behavior and executes the original
 * selector without re-verification.
 *
 * A failed step stops the run (see [AgentRuntime]). [confirmEnabled] is read
 * on every call, so toggling the setting mid-run takes effect from the next
 * step.
 *
 * Exception safety net: if [requestConfirmation] itself throws (broken wiring
 * in the caller, not coroutine cancellation), the gate fails the step with
 * [CONFIRMATION_FAILED_MESSAGE] instead of letting a raw exception escape.
 * [CancellationException] is never swallowed: a cancelled run must stay
 * cancelled.
 *
 * Known limitation (documented, not addressed in this pass): this gate covers
 * [AgentAction]-based agent runs only. The /browser BrowserAction path
 * (BrowserAgentRunner/WebViewBrowserExecutor) does not go through it.
 *
 * Pure Kotlin: no Android types, unit-testable with kotlinx.coroutines.test.
 */
class AgentConfirmationGate(
    private val confirmEnabled: () -> Boolean,
    private val requestConfirmation: suspend (AgentAction) -> AgentConfirmationOutcome,
    /**
     * Resolves a trustworthy, user-visible label for a nodeId-only selector
     * against the live screen, or null when it cannot be resolved. Production
     * wiring uses AgentBridge.describeTarget; tests inject a fake. Called once
     * to build the dialog copy and, after an ALLOWED outcome, once more after
     * [allowedSettleDelayMs] to confirm the target still resolves to the same
     * label.
     */
    private val resolveLabel: (UiSelector) -> String? = { null },
    /**
     * How long to wait after an ALLOWED outcome before running [execute],
     * so the confirmation dialog has time to dismiss and the active window
     * has returned to the target app (see the settle-wait comment in
     * [execute]). Default 2000 ms; callers never need to pass it. Unit tests
     * run under kotlinx.coroutines virtual time, so this costs no real time.
     */
    private val allowedSettleDelayMs: Long = 2000L
) {

    /**
     * Runs [action] through [execute], asking for user confirmation first
     * when [confirmEnabled] is true and [SensitiveActionPolicy] classifies
     * [action] as sensitive (after resolving a nodeId-only target to a live
     * label; unresolved targets fail closed, and a resolved target that is
     * ALLOWED is re-resolved after the settle delay and fails closed if its
     * label changed).
     */
    suspend fun execute(
        action: AgentAction,
        execute: suspend (AgentAction) -> AgentActionResult
    ): AgentActionResult {
        if (!confirmEnabled()) return execute(action)
        // What the gate classifies and describes. For a nodeId-only action this
        // is a copy carrying the resolved live label; the action actually
        // executed is always the original, so resolution never changes matching.
        val target = resolveForGate(action) ?: return unresolvedTarget()
        val described = target.described
        if (!SensitiveActionPolicy.isSensitive(described)) {
            return execute(action)
        }
        val outcome = try {
            requestConfirmation(described)
        } catch (e: CancellationException) {
            // Cancellation is not a gate failure: a stopped run must stay
            // stopped, so it propagates untouched.
            throw e
        } catch (e: Exception) {
            // Safety net: fail the step cleanly instead of letting a broken
            // confirmation path crash the whole run.
            return AgentActionResult(
                ok = false,
                message = CONFIRMATION_FAILED_MESSAGE,
                reason = AgentResultReason.CONFIRMATION_FAILED
            )
        }
        return when (outcome) {
            AgentConfirmationOutcome.ALLOWED -> {
                // Post-ALLOW window-settle race: the root-level confirmation
                // dialog is still dismissing/transitioning when the flow
                // resolves ALLOWED. If [execute] runs immediately, the
                // executor captures the dialog window (which lacks the
                // target app's nodes) instead of the chat window, so the
                // target element is not found. Briefly yield so the dialog
                // has dismissed and the active window is back to the target
                // app before the executor captures the root. Virtual time in
                // tests: this delay costs no real wall-clock time.
                delay(allowedSettleDelayMs)
                // TOCTOU guard: the tree may shift during the delay, so the
                // nodeId could now point at a different node. When a label was
                // resolved and shown for this target, re-resolve it now and
                // run only while it still matches the confirmed label.
                // Reason-gated actions have no confirmed label to compare
                // against and keep the existing behavior (see KDoc).
                val confirmedLabel = target.confirmedLabel
                if (confirmedLabel != null &&
                    !resolvesTo(action, confirmedLabel)
                ) {
                    return unresolvedTarget()
                }
                execute(action)
            }
            AgentConfirmationOutcome.DENIED -> AgentActionResult(
                ok = false,
                message = DENIED_MESSAGE,
                reason = AgentResultReason.DENIED
            )
            AgentConfirmationOutcome.TIMED_OUT -> AgentActionResult(
                ok = false,
                message = TIMED_OUT_MESSAGE,
                reason = AgentResultReason.TIMED_OUT
            )
        }
    }

    /**
     * Returns what the gate classifies/describes for [action], or null when
     * the gate must fail closed. Non-nodeId-only actions pass through
     * untouched with no confirmed label.
     */
    private fun resolveForGate(action: AgentAction): GateTarget? {
        val selector = selectorOf(action) ?: return GateTarget(action, null)
        if (!isNodeIdOnly(selector)) return GateTarget(action, null)
        val label = resolveLabelSafely(selector)
        if (label != null) return GateTarget(action.withLabel(label), label)
        // No live label: if the reason alone already proves sensitivity, show
        // the normal confirmation (describe() falls back to the reason).
        // Otherwise the target is unknown, so fail closed rather than act.
        return if (SensitiveActionPolicy.isSensitive(action)) {
            GateTarget(action, null)
        } else {
            null
        }
    }

    /**
     * What [execute] classifies/describes plus the live label the user is
     * confirming. [confirmedLabel] is non-null only when a nodeId-only
     * target's label was resolved for the dialog; reason-gated actions keep
     * it null because there was no label to show.
     */
    private data class GateTarget(
        val described: AgentAction,
        val confirmedLabel: String?
    )

    /**
     * True when [action]'s selector still resolves to [confirmedLabel] on the
     * live tree. A resolver failure or a null/blank label counts as a
     * mismatch, so the gate fails closed.
     */
    private fun resolvesTo(action: AgentAction, confirmedLabel: String): Boolean {
        val selector = selectorOf(action) ?: return false
        return resolveLabelSafely(selector) == confirmedLabel
    }

    private fun resolveLabelSafely(selector: UiSelector): String? =
        runCatching { resolveLabel(selector) }
            .getOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    private fun unresolvedTarget(): AgentActionResult = AgentActionResult(
        ok = false,
        message = UNRESOLVED_TARGET_MESSAGE
    )

    private fun selectorOf(action: AgentAction): UiSelector? = when (action) {
        is AgentAction.Click -> action.selector
        is AgentAction.LongClick -> action.selector
        is AgentAction.TypeText -> action.selector
        else -> null
    }

    private fun isNodeIdOnly(selector: UiSelector): Boolean =
        selector.nodeId != null &&
            selector.text == null &&
            selector.textContains == null &&
            selector.contentDesc == null &&
            selector.resourceId == null &&
            selector.className == null

    /**
     * Copy used only for classification and the dialog description. The typed
     * payload is untouched (describe() masks it); execution still uses the
     * original action.
     */
    private fun AgentAction.withLabel(label: String): AgentAction = when (this) {
        is AgentAction.Click -> copy(selector = selector.copy(text = label))
        is AgentAction.LongClick -> copy(selector = selector.copy(text = label))
        is AgentAction.TypeText -> copy(selector = selector.copy(text = label))
        else -> this
    }

    companion object {
        /** User-facing reasons shown as step details and in the transcript. */
        const val DENIED_MESSAGE = "You denied this action, so the task stopped."
        const val TIMED_OUT_MESSAGE = "No answer in time, so the task stopped."
        const val CONFIRMATION_FAILED_MESSAGE = "Could not ask for confirmation, so the task stopped."
        const val UNRESOLVED_TARGET_MESSAGE =
            "Blocked: this action targets an element the agent could not identify, so it was not run."
    }
}
