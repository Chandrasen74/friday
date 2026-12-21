package com.friday.assistant.agent

/**
 * One thing `/agent` needs before a task can actually run.
 *
 * Ordered by how the setup guide presents them: the Android permission first
 * (it needs a trip to system settings), then the app-level switch, then the
 * model, and finally the confirmation preference (which is a safety choice,
 * not a blocker).
 */
enum class AgentRequirement {
    /** Friday's Accessibility service is enabled and bound. */
    ACCESSIBILITY,

    /** The in-app agent switch is on. */
    AGENT_ENABLED,

    /** A local model is loaded, or a remote endpoint is configured. */
    MODEL,

    /** Sensitive actions are confirmed before they run (recommended default). */
    CONFIRM_SENSITIVE
}

/**
 * Snapshot of everything `/agent` depends on, as the onboarding guide and the
 * agent setup screen need to show it.
 *
 * [isReady] is the hard gate: without accessibility, the agent switch and a
 * model, an agent task cannot run at all. [confirmSensitiveActions] is
 * deliberately excluded from [isReady]: turning confirmation off is a valid
 * (if riskier) user choice and must not be treated as "not set up".
 */
data class AgentReadiness(
    val accessibilityConnected: Boolean = false,
    val agentEnabled: Boolean = false,
    val modelReady: Boolean = false,
    val confirmSensitiveActions: Boolean = true
) {
    /** True when an agent task has everything it needs to start. */
    val isReady: Boolean get() = accessibilityConnected && agentEnabled && modelReady
}

/**
 * Decides when the first-run agent setup guide should be shown.
 *
 * Pure Kotlin (no Android types) so the decision is unit-testable:
 * [shouldPrompt] is only true before the user has acknowledged the guide and
 * while something is still missing. A user who already has a working setup is
 * never shown the guide, and acknowledging it (even with "Later") stops it
 * from reappearing on every launch, since the same settings stay reachable
 * from Settings > Agent setup.
 */
object AgentOnboardingPolicy {

    /**
     * Missing setup items in presentation order. Empty when [readiness] is
     * fully ready and confirmation is on.
     */
    fun missingRequirements(readiness: AgentReadiness): List<AgentRequirement> = buildList {
        if (!readiness.accessibilityConnected) add(AgentRequirement.ACCESSIBILITY)
        if (!readiness.agentEnabled) add(AgentRequirement.AGENT_ENABLED)
        if (!readiness.modelReady) add(AgentRequirement.MODEL)
        if (!readiness.confirmSensitiveActions) add(AgentRequirement.CONFIRM_SENSITIVE)
    }

    /**
     * True when the setup guide should be shown automatically: the user has
     * not acknowledged it yet and the agent is not ready to run.
     */
    fun shouldPrompt(acknowledged: Boolean, readiness: AgentReadiness): Boolean =
        !acknowledged && !readiness.isReady
}
