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
 *   delay (see [allowedSettleDelayMs]).
 * - [AgentConfirmationOutcome.DENIED]: fail the step with "Action denied by user".
 * - [AgentConfirmationOutcome.TIMED_OUT]: fail the step with "Confirmation timed out".
 *
 * A failed step stops the run (see [AgentRuntime]). [confirmEnabled] is read
 * on every call, so toggling the setting mid-run takes effect from the next
 * step.
 *
 * Exception safety net: if [requestConfirmation] itself throws (broken wiring
 * in the caller, not coroutine cancellation), the gate fails the step with
 * "Confirmation failed" instead of letting a raw exception escape.
 * [CancellationException] is never swallowed: a cancelled run must stay
 * cancelled.
 *
 * Known limitations (documented, not addressed in this pass):
 * - This gate covers [AgentAction]-based agent runs only. The /browser
 *   BrowserAction path (BrowserAgentRunner/WebViewBrowserExecutor) does not
 *   go through it, so browser actions are not gated by the confirmation
 *   setting.
 * - nodeId-only clicks are intentionally not sensitive (see
 *   [SensitiveActionPolicy]); a planner that emits them bypasses the dialog
 *   by design.
 *
 * Pure Kotlin: no Android types, unit-testable with kotlinx.coroutines.test.
 */
class AgentConfirmationGate(
    private val confirmEnabled: () -> Boolean,
    private val requestConfirmation: suspend (AgentAction) -> AgentConfirmationOutcome,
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
     * [action] as sensitive.
     */
    suspend fun execute(
        action: AgentAction,
        execute: suspend (AgentAction) -> AgentActionResult
    ): AgentActionResult {
        if (!confirmEnabled() || !SensitiveActionPolicy.isSensitive(action)) {
            return execute(action)
        }
        val outcome = try {
            requestConfirmation(action)
        } catch (e: CancellationException) {
            // Cancellation is not a gate failure: a stopped run must stay
            // stopped, so it propagates untouched.
            throw e
        } catch (e: Exception) {
            // Safety net: fail the step cleanly instead of letting a broken
            // confirmation path crash the whole run.
            return AgentActionResult(false, "Confirmation failed")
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
                execute(action)
            }
            AgentConfirmationOutcome.DENIED -> AgentActionResult(false, "Action denied by user")
            AgentConfirmationOutcome.TIMED_OUT -> AgentActionResult(false, "Confirmation timed out")
        }
    }
}