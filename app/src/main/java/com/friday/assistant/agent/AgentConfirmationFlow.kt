package com.friday.assistant.agent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * How a pending sensitive-action confirmation ended.
 *
 * Produced by [AgentConfirmationFlow.request] and consumed by
 * [AgentConfirmationGate], which maps each outcome onto the step result shown
 * in the run UI.
 */
enum class AgentConfirmationOutcome {
    /** The user allowed the action. */
    ALLOWED,

    /**
     * The action was not performed: the user denied it, a cancel/stop path
     * denied it, or a newer request superseded it.
     */
    DENIED,

    /** The confirmation timeout elapsed before any answer. */
    TIMED_OUT
}

/**
 * Lifecycle coordinator for pending sensitive-action confirmations.
 *
 * Owns the request/await half of the confirmation flow on top of
 * [AgentConfirmationRegistry] (which owns identity and slot semantics):
 * [request] registers a fresh request, superseding any earlier one, publishes
 * it through [onRequest] so the UI can show the dialog, then awaits the user's
 * answer under an injectable [timeoutMs].
 *
 * Lifecycle rules:
 * - Allow: the UI resolves the request with true -> [AgentConfirmationOutcome.ALLOWED].
 * - Deny: the UI resolves it with false, or a cancel/stop path calls
 *   [AgentConfirmationRegistry.denyPending] -> [AgentConfirmationOutcome.DENIED].
 * - Timeout: [timeoutMs] elapses with no answer -> [AgentConfirmationOutcome.TIMED_OUT]
 *   and the request is cleared, so a stuck dialog fails the step instead of
 *   hanging the run forever.
 * - Supersede: a newer [request] takes the slot; the registry cancels the
 *   older deferred, so the superseded waiter observes [AgentConfirmationOutcome.DENIED]
 *   (never ALLOWED) as long as its own coroutine is still active. When the
 *   waiter's coroutine itself is cancelled (the run was stopped), the
 *   cancellation propagates untouched so structured concurrency holds.
 * - Cleanup: allow, deny, timeout, supersede and cancellation all run the
 *   same finally: complete the deferred (nothing keeps awaiting it) and clear
 *   the slot only while this request still owns it
 *   ([AgentConfirmationRegistry.clearIf]), firing [onCleared] only then, so a
 *   newer request's dialog is never cleared by an older request's cleanup.
 *
 * Pure Kotlin (no Android types): the timeout runs on the caller's coroutine
 * context, so unit tests drive the whole lifecycle with kotlinx.coroutines.test
 * virtual time. [timeoutMs] is injectable for exactly that reason.
 *
 * Known limitations (documented, not addressed in this pass):
 * - Only [AgentAction]-based agent runs go through this flow. The /browser
 *   BrowserAction path (BrowserAgentRunner) is not covered by this gate.
 * - [SensitiveActionPolicy] classifies a nodeId-only target as not sensitive
 *   by itself (it carries no label). [AgentConfirmationGate] resolves the
 *   nodeId against the live screen first and classifies/describes the
 *   resolved label; when no trustworthy label resolves, the gate fails closed
 *   instead of running the action ungated, and after ALLOWED it re-resolves
 *   the target after the settle delay and fails closed if the label is gone
 *   or changed. The one exception is an action whose own reason already
 *   proves sensitivity while no label resolves: it is confirmed by that
 *   reason and is not re-verified (see [AgentConfirmationGate]).
 */
class AgentConfirmationFlow(
    private val registry: AgentConfirmationRegistry,
    private val timeoutMs: Long
) {

    /**
     * Registers a confirmation for [action] under a fresh unique id, publishes
     * it through [onRequest], and suspends until the user answers, the request
     * is denied or superseded, or [timeoutMs] elapses.
     *
     * [onCleared] fires exactly once, only when this request still owned the
     * pending slot at cleanup time, so the UI can drop the dialog. It does not
     * fire when this request was superseded (the newer request owns the slot
     * and its dialog) or when a deny path already cleared the slot itself.
     *
     * [goal] is the task goal shown in the dialog (trimmed and capped at
     * [MAX_GOAL_CHARS]). It is passed per request so the caller's per-run
     * value travels with this request instead of shared mutable state.
     *
     * If [onRequest] itself throws (broken UI wiring), this request releases
     * its own slot and deferred so nothing leaks, then rethrows; the gate
     * maps that to a clean step result with
     * [AgentConfirmationGate.CONFIRMATION_FAILED_MESSAGE] ("Could not ask for
     * confirmation, so the task stopped."). A newer request that superseded
     * this one in the meantime is never touched. [onCleared]
     * does not fire on this path: no dialog was published.
     */
    suspend fun request(
        action: AgentAction,
        goal: String? = null,
        onRequest: (AgentConfirmationRequest) -> Unit,
        onCleared: () -> Unit = {}
    ): AgentConfirmationOutcome {
        // Unique id for this request: the UI callback carries it back, and
        // only the request owning the pending slot can be resolved.
        val id = UUID.randomUUID().toString()
        // Supersedes any stale request: the registry cancels its deferred, so
        // an old dialog's answer can never leak into this run.
        val deferred = registry.begin(id)
        try {
            onRequest(
                AgentConfirmationRequest(
                    id = id,
                    action = action,
                    description = SensitiveActionPolicy.describe(action),
                    goal = goal?.trim().orEmpty().take(MAX_GOAL_CHARS),
                    explanation = SensitiveActionPolicy.explain(action)
                )
            )
        } catch (e: Exception) {
            // Publishing failed: release the slot this request just took and
            // complete its deferred, so neither leaks. clearIf only clears
            // while this request still owns the slot, so a newer request that
            // superseded it in the meantime is untouched. Rethrow (cancellation
            // included): the gate turns a plain failure into "Confirmation
            // failed" and lets cancellation propagate untouched.
            deferred.complete(false)
            registry.clearIf(id)
            throw e
        }
        return try {
            val allowed = withTimeoutOrNull(timeoutMs) { deferred.await() }
            when {
                allowed != null ->
                    if (allowed) AgentConfirmationOutcome.ALLOWED else AgentConfirmationOutcome.DENIED
                // withTimeoutOrNull returns null only for its own timeout. If
                // the deferred was cancelled in the meantime (a superseding
                // request landed at the same moment), report the supersede
                // denial rather than a timeout.
                deferred.isCancelled -> AgentConfirmationOutcome.DENIED
                else -> AgentConfirmationOutcome.TIMED_OUT
            }
        } catch (e: CancellationException) {
            // Two ways to land here. The caller's coroutine was cancelled (a
            // stopped run): propagate, structured concurrency demands it. Or
            // this request was superseded while waiting and the registry
            // cancelled its deferred while the caller is still active: deny,
            // never allow.
            if (currentCoroutineContext()[Job]?.isCancelled == true) throw e
            AgentConfirmationOutcome.DENIED
        } finally {
            // Allow, deny, timeout, supersede and cancellation all land here.
            // deferred.complete(false) is a safety net for a dangling deferred
            // (nothing keeps awaiting it past this point); on the ALLOWED path
            // it is a no-op because resolve already completed it. The slot is
            // cleared only while this request still owns it, so a newer
            // request is untouched.
            deferred.complete(false)
            if (registry.clearIf(id)) onCleared()
        }
    }

    private companion object {
        /** Keeps the goal line in the dialog readable. */
        const val MAX_GOAL_CHARS = 160
    }
}