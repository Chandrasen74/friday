package com.friday.assistant.browser

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Events emitted by the browser agent control loop.
 */
sealed interface BrowserAgentEvent {
    data class Started(val goal: String) : BrowserAgentEvent
    data class ActionPlanned(val step: Int, val action: BrowserAction) : BrowserAgentEvent
    data class ActionStarted(val step: Int, val action: BrowserAction) : BrowserAgentEvent
    data class ActionCompleted(val step: Int, val action: BrowserAction, val output: String?) : BrowserAgentEvent
    data class ActionFailed(val step: Int, val action: BrowserAction, val reason: String) : BrowserAgentEvent
    data class PlanningFailed(val message: String) : BrowserAgentEvent
    data class Finished(val message: String, val awaitingUser: Boolean) : BrowserAgentEvent
    data class Cancelled(val reason: String) : BrowserAgentEvent
}

/**
 * Runs the browser agent loop: plans one action, executes it, repeats.
 * Stops on failure, Done, AskUser, maxSteps exceeded, or cancellation.
 */
class BrowserAgentRunner(
    private val planner: BrowserPlanner,
    private val executor: BrowserActionExecutor,
    private val maxSteps: Int = 12
) {
    fun run(goal: String): Flow<BrowserAgentEvent> = flow {
        val trimmedGoal = goal.trim()
        if (trimmedGoal.isBlank()) {
            emit(BrowserAgentEvent.PlanningFailed("Goal is blank"))
            return@flow
        }

        emit(BrowserAgentEvent.Started(trimmedGoal))
        val history = mutableListOf<BrowserHistoryEntry>()
        var consecutiveCaptureFailures = 0

        for (step in 1..maxSteps) {
            var summary: BrowserPageSummary? = null
            try {
                summary = executor.captureSummary()
                // Successful capture (including legitimate null) resets failure counter
                consecutiveCaptureFailures = 0
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Non-cancellation exceptions from captureSummary
                consecutiveCaptureFailures++
                if (consecutiveCaptureFailures >= 3) {
                    emit(BrowserAgentEvent.PlanningFailed("Could not read current page: ${e.message ?: "unknown error"}"))
                    return@flow
                }
                // Below threshold: proceed with summary=null to planner as today
                summary = null
            }

            val planResult = planner.planNext(trimmedGoal, summary, history)
            if (planResult.isFailure) {
                emit(BrowserAgentEvent.PlanningFailed("Planning failed: ${planResult.exceptionOrNull()?.message ?: "unknown error"}"))
                return@flow
            }

            val action = planResult.getOrNull()!!
            val label = actionLabel(action)

            emit(BrowserAgentEvent.ActionPlanned(step, action))
            emit(BrowserAgentEvent.ActionStarted(step, action))

            val result: BrowserActionResult
            try {
                result = executor.execute(action)
            } catch (e: CancellationException) {
                throw e
            }

            if (!result.success) {
                emit(BrowserAgentEvent.ActionFailed(step, action, result.message))
                emit(BrowserAgentEvent.Cancelled("Step $step failed: ${result.message}"))
                return@flow
            }

            emit(BrowserAgentEvent.ActionCompleted(step, action, result.output))

            val historyOutput = result.output?.takeIf { it.isNotBlank() } ?: result.message.takeIf { it.isNotBlank() }
            history.add(BrowserHistoryEntry(label, historyOutput))

            when (action) {
                is BrowserAction.AskUser -> {
                    emit(BrowserAgentEvent.Finished(action.message, awaitingUser = true))
                    return@flow
                }
                is BrowserAction.Done -> {
                    emit(BrowserAgentEvent.Finished(action.message, awaitingUser = false))
                    return@flow
                }
                else -> Unit
            }
        }

        emit(BrowserAgentEvent.PlanningFailed("Browser agent exceeded $maxSteps steps"))
    }

    private fun actionLabel(action: BrowserAction): String = when (action) {
        is BrowserAction.Navigate -> "Navigate to ${truncate(action.url, 60)}"
        is BrowserAction.ClickText -> "Click \"${truncate(action.text, 40)}\""
        is BrowserAction.TypeInto -> "Type into \"${truncate(action.targetHint, 40)}\""
        is BrowserAction.ScrollDown -> "Scroll down"
        is BrowserAction.ScrollUp -> "Scroll up"
        is BrowserAction.Wait -> "Wait ${action.ms}ms"
        is BrowserAction.ExtractText -> "Extract text"
        is BrowserAction.GoBack -> "Go back"
        is BrowserAction.AskUser -> "Ask user"
        is BrowserAction.Done -> "Done"
    }

    private fun truncate(s: String, max: Int): String =
        if (s.length <= max) s else s.substring(0, max - 1) + "\u2026"
}