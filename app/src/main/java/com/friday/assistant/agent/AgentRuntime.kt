package com.friday.assistant.agent

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

sealed interface AgentEvent {
    data class Started(val goal: String) : AgentEvent
    data class Plan(val actions: List<AgentAction>) : AgentEvent
    data class StepPlanned(val step: Int, val action: AgentAction) : AgentEvent
    data class StepStarted(val step: Int, val action: AgentAction) : AgentEvent
    data class StepCompleted(val step: Int, val action: AgentAction, val result: AgentActionResult) : AgentEvent
    data class StepFailed(
        val step: Int,
        val action: AgentAction,
        val error: String,
        val reason: AgentResultReason = AgentResultReason.OTHER
    ) : AgentEvent
    data class Finished(val message: String) : AgentEvent
    data class Cancelled(val reason: String) : AgentEvent
    data class PlanningFailed(val message: String) : AgentEvent
}

data class AgentPlan(
    val goal: String,
    val actions: List<AgentAction>
)

interface AgentPlanner {
    suspend fun plan(goal: String, screenSummary: String?): Result<AgentPlan>
}

/**
 * Minimal runtime loop: asks planner for actions, executes them one by one,
 * emits progress events. Stops on failure, Done, AskUser, or cancellation.
 */
class AgentRuntime(
    private val planner: AgentPlanner,
    private val executor: suspend (AgentAction) -> AgentActionResult,
    private val maxSteps: Int = 12
) {
    fun run(goal: String, initialScreenSummary: String? = null): Flow<AgentEvent> = flow {
        emit(AgentEvent.Started(goal))
        val plan = planner.plan(goal, initialScreenSummary).getOrElse { e ->
            emit(AgentEvent.PlanningFailed("Planning failed: ${e.message ?: "unknown error"}"))
            return@flow
        }
        // Hard cap on plan size: refuse oversized plans before executing
        // anything, so a runaway planner cannot hold the device hostage.
        if (plan.actions.size > maxSteps) {
            emit(AgentEvent.PlanningFailed("Plan has ${plan.actions.size} steps, exceeds max $maxSteps"))
            return@flow
        }
        // Emit the full plan so the controller can initialize all steps as PENDING.
        emit(AgentEvent.Plan(plan.actions))
        for ((index, action) in plan.actions.withIndex()) {
            // Safety net in case the plan check is ever bypassed.
            if (index >= maxSteps) {
                emit(AgentEvent.PlanningFailed("Step $maxSteps limit reached, stopping"))
                return@flow
            }
            emit(AgentEvent.StepPlanned(index + 1, action))
            emit(AgentEvent.StepStarted(index + 1, action))
            val result = executor(action)
            if (result.ok) {
                emit(AgentEvent.StepCompleted(index + 1, action, result))
                when (action) {
                    is AgentAction.Done -> {
                        emit(AgentEvent.Finished(action.message))
                        return@flow
                    }
                    is AgentAction.AskUser -> {
                        emit(AgentEvent.Finished(action.message))
                        return@flow
                    }
                    else -> Unit
                }
            } else {
                emit(AgentEvent.StepFailed(index + 1, action, result.message, result.reason))
                emit(AgentEvent.Cancelled("Step ${index + 1} failed: ${result.message}"))
                return@flow
            }
        }
        emit(AgentEvent.Finished("Plan completed"))
    }
}