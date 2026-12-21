package com.friday.assistant.agent

/**
 * Single presentation mapping for an agent run, shared by the in-chat task
 * card ([com.friday.assistant.ui.components.AgentTaskCard]) and the transcript
 * written by ChatViewModel. Keeping the labels here means the card and the
 * transcript can never disagree about a state (for example a user-stopped run
 * shown as "Stopped" in one place and "Failed" in the other).
 *
 * Pure Kotlin: no Android or Compose types, unit-testable.
 */
object AgentPresentation {

    /**
     * Label for the overall run. A run ended by a denied or unanswered
     * confirmation stays [AgentRunStatus.FAILED] internally (so terminal
     * handling is unchanged) but is presented as "Stopped": nothing broke,
     * the user stopped it.
     */
    fun runStatusLabel(status: AgentRunStatus, stoppedByUser: Boolean = false): String = when {
        stoppedByUser && status == AgentRunStatus.FAILED -> "Stopped"
        else -> when (status) {
            AgentRunStatus.IDLE -> "Idle"
            AgentRunStatus.RUNNING -> "Running"
            AgentRunStatus.WAITING_FOR_USER -> "Waiting for input"
            AgentRunStatus.DONE -> "Done"
            AgentRunStatus.FAILED -> "Failed"
            AgentRunStatus.CANCELLED -> "Cancelled"
        }
    }

    /** Label for one step, including the distinct [StepStatus.STOPPED]. */
    fun stepStatusLabel(status: StepStatus): String = when (status) {
        StepStatus.PENDING -> "Pending"
        StepStatus.RUNNING -> "Running"
        StepStatus.DONE -> "Done"
        StepStatus.FAILED -> "Failed"
        StepStatus.CANCELLED -> "Cancelled"
        StepStatus.STOPPED -> "Stopped"
    }

    /** True when [status] is a terminal state (no further steps will run). */
    fun isTerminal(status: AgentRunStatus): Boolean =
        status == AgentRunStatus.DONE ||
            status == AgentRunStatus.FAILED ||
            status == AgentRunStatus.CANCELLED ||
            status == AgentRunStatus.WAITING_FOR_USER

    /** One transcript line for [step], matching the task card's labels. */
    fun transcriptLine(step: AgentStepUi): String = buildString {
        append("${step.index}. ${step.label} [${stepStatusLabel(step.status)}]")
        if (step.detail.isNotBlank()) append(" ${step.detail}")
    }
}
