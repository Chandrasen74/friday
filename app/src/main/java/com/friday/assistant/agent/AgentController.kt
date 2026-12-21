package com.friday.assistant.agent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Lifecycle state of one agent run, for UI observation. */
enum class AgentRunStatus { IDLE, RUNNING, WAITING_FOR_USER, DONE, FAILED, CANCELLED }

/** Lifecycle state of a single step inside an [AgentUiState]. */
enum class StepStatus {
    PENDING,
    RUNNING,
    DONE,
    FAILED,
    CANCELLED,

    /**
     * The step did not run because the user denied its confirmation (or never
     * answered it). Distinct from [FAILED]: nothing broke, the user stopped it.
     */
    STOPPED
}

/** One planned/executed step as shown in the UI. */
data class AgentStepUi(
    val index: Int,
    val label: String,
    val status: StepStatus,
    val detail: String = ""
)

/** Immutable snapshot of an agent run, exposed as a [StateFlow] for UI layers. */
data class AgentUiState(
    val status: AgentRunStatus = AgentRunStatus.IDLE,
    val goal: String = "",
    val steps: List<AgentStepUi> = emptyList(),
    val message: String = "",
    /**
     * True when the run ended because the user denied a sensitive action or
     * let its confirmation time out. The status stays [AgentRunStatus.FAILED]
     * so existing terminal handling applies, but the UI should present the
     * run as "Stopped" rather than an error.
     */
    val stoppedByUser: Boolean = false
)

/**
 * Owns one agent run at a time: drives [AgentRuntime], maps its [AgentEvent]s
 * onto [AgentUiState] and exposes the result as a [StateFlow].
 *
 * Pure JVM: no Android types, so it can be exercised in unit tests.
 */
class AgentController(
    private val planner: AgentPlanner,
    private val executor: suspend (AgentAction) -> AgentActionResult,
    private val maxSteps: Int = 12
) {

    private val _uiState = MutableStateFlow(AgentUiState())

    /** Observable run state for UI layers. */
    val uiState: StateFlow<AgentUiState> = _uiState.asStateFlow()

    private var currentJob: Job? = null

    /**
     * Starts a run for [goal], cancelling any run already in flight. Returns
     * the job so callers can await or cancel it.
     */
    fun run(goal: String, screenSummary: String? = null, scope: CoroutineScope): Job {
        if (goal.isBlank()) {
            _uiState.update {
                it.copy(
                    status = AgentRunStatus.FAILED,
                    goal = "",
                    steps = emptyList(),
                    message = "Goal is blank",
                    stoppedByUser = false
                )
            }
            return scope.launch { }
        }

        cancel()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val self = coroutineContext[Job]
            // Set when the last completed action was an AskUser, so the
            // following Finished maps to WAITING_FOR_USER instead of DONE.
            var awaitingUserInput = false
            try {
                AgentRuntime(planner, executor, maxSteps).run(goal, screenSummary).collect { event ->
                    // Gate all event handling: ignore stale events from a replaced run.
                    if (!isCurrentJob(self)) return@collect
                    when (event) {
                        is AgentEvent.Started -> _uiState.update {
                            it.copy(
                                status = AgentRunStatus.RUNNING,
                                goal = event.goal,
                                steps = emptyList(),
                                message = "Planning steps...",
                                stoppedByUser = false
                            )
                        }

                        is AgentEvent.Plan -> _uiState.update { state ->
                            val steps = event.actions.mapIndexed { index, action ->
                                AgentStepUi(
                                    index = index + 1,
                                    label = actionLabel(action),
                                    status = StepStatus.PENDING
                                )
                            }
                            state.copy(steps = steps, message = "")
                        }

                        is AgentEvent.StepPlanned -> _uiState.update { state ->
                            val step = AgentStepUi(
                                index = event.step,
                                label = actionLabel(event.action),
                                status = StepStatus.PENDING
                            )
                            val updated = (state.steps.filterNot { it.index == step.index } + step)
                                .sortedBy { it.index }
                            state.copy(steps = updated)
                        }

                        is AgentEvent.StepStarted -> updateStep(event.step) {
                            it.copy(status = StepStatus.RUNNING)
                        }

                        is AgentEvent.StepCompleted -> {
                            awaitingUserInput = event.action is AgentAction.AskUser
                            updateStep(event.step) {
                                it.copy(status = StepStatus.DONE, detail = event.result.message)
                            }
                        }

                        is AgentEvent.StepFailed -> {
                            // A denied (or unanswered) confirmation is the
                            // user stopping the run, not a malfunction: mark
                            // the step STOPPED and remember why so the card
                            // says "Stopped" instead of a red "Failed".
                            val stoppedByUser = event.reason == AgentResultReason.DENIED ||
                                event.reason == AgentResultReason.TIMED_OUT
                            updateStep(event.step) {
                                it.copy(
                                    status = if (stoppedByUser) StepStatus.STOPPED else StepStatus.FAILED,
                                    detail = event.error
                                )
                            }
                            // Mark all later PENDING steps as CANCELLED (never run).
                            _uiState.update { state ->
                                val updatedSteps = state.steps.map { step ->
                                    if (step.index > event.step && step.status == StepStatus.PENDING) {
                                        step.copy(status = StepStatus.CANCELLED)
                                    } else {
                                        step
                                    }
                                }
                                state.copy(
                                    status = AgentRunStatus.FAILED,
                                    stoppedByUser = stoppedByUser,
                                    message = event.error,
                                    steps = updatedSteps
                                )
                            }
                        }

                        is AgentEvent.Finished -> _uiState.update { state ->
                            val updatedSteps = state.steps.map { step ->
                                if (step.status == StepStatus.PENDING) {
                                    step.copy(status = StepStatus.CANCELLED)
                                } else {
                                    step
                                }
                            }
                            state.copy(
                                status = if (awaitingUserInput) {
                                    AgentRunStatus.WAITING_FOR_USER
                                } else {
                                    AgentRunStatus.DONE
                                },
                                message = event.message,
                                steps = updatedSteps
                            )
                        }

                        is AgentEvent.Cancelled -> _uiState.update { state ->
                            // The runtime emits Cancelled right after StepFailed;
                            // a failed run must stay FAILED, not flip to CANCELLED,
                            // and must keep the step's own message (a user stop
                            // must not be prefixed with "Step N failed").
                            if (state.status == AgentRunStatus.FAILED) {
                                state
                            } else {
                                state.copy(status = AgentRunStatus.CANCELLED, message = event.reason)
                            }
                        }

                        is AgentEvent.PlanningFailed -> _uiState.update {
                            it.copy(
                                status = AgentRunStatus.FAILED,
                                message = event.message,
                                steps = emptyList(),
                                stoppedByUser = false
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                // Only mark CANCELLED if no newer run has replaced this job,
                // so a stale cancellation cannot overwrite fresh state.
                if (isCurrentJob(self)) {
                    _uiState.update { it.copy(status = AgentRunStatus.CANCELLED, message = "Cancelled") }
                }
                throw e
            } catch (e: Exception) {
                if (isCurrentJob(self)) {
                    _uiState.update {
                        it.copy(
                            status = AgentRunStatus.FAILED,
                            message = e.message ?: "Unexpected error",
                            stoppedByUser = false
                        )
                    }
                }
            }
        }
        synchronized(this) { currentJob = job }
        job.start()
        job.invokeOnCompletion {
            synchronized(this) { if (currentJob === job) currentJob = null }
        }
        return job
    }

    /** Cancels the run in flight, if any. */
    fun cancel() {
        synchronized(this) { currentJob?.cancel() }
    }

    private fun updateStep(index: Int, transform: (AgentStepUi) -> AgentStepUi) {
        _uiState.update { state ->
            state.copy(steps = state.steps.map { if (it.index == index) transform(it) else it })
        }
    }

    private fun isCurrentJob(job: Job?): Boolean = synchronized(this) { currentJob === job }

    private fun actionLabel(action: AgentAction): String = when (action) {
        is AgentAction.Click -> "Click${targetSuffix(action.selector)}"
        is AgentAction.LongClick -> "Long press${targetSuffix(action.selector)}"
        // The typed payload is masked: it can be a card number, password or
        // OTP. The target label is kept via targetSuffix.
        is AgentAction.TypeText -> "Type \"${SensitiveActionPolicy.maskedTypedText()}\"${targetSuffix(action.selector)}"
        is AgentAction.Scroll -> "Scroll ${action.direction.name.lowercase()}"
        is AgentAction.Swipe -> "Swipe"
        is AgentAction.Wait -> "Wait ${action.ms} ms"
        is AgentAction.Back -> "Go back"
        is AgentAction.Home -> "Go home"
        is AgentAction.OpenApp -> "Open ${action.packageName}"
        is AgentAction.ReadScreen -> "Read screen"
        is AgentAction.Done -> "Finish"
        is AgentAction.AskUser -> "Ask user: ${action.message.replace("\n", " ").take(40)}"
    }

    private fun targetSuffix(selector: UiSelector): String {
        val target = selector.text
            ?: selector.textContains
            ?: selector.contentDesc
            ?: selector.resourceId
            ?: selector.className
        return if (target != null) ": $target" else ""
    }
}