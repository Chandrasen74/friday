package com.friday.assistant.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the shared run/step presentation mapping used by both the
 * in-chat task card and the transcript.
 */
class AgentPresentationTest {

    @Test
    fun `user stopped failed run is presented as Stopped`() {
        assertEquals("Stopped", AgentPresentation.runStatusLabel(AgentRunStatus.FAILED, stoppedByUser = true))
        assertEquals("Failed", AgentPresentation.runStatusLabel(AgentRunStatus.FAILED, stoppedByUser = false))
    }

    @Test
    fun `stoppedByUser does not relabel other statuses`() {
        assertEquals("Done", AgentPresentation.runStatusLabel(AgentRunStatus.DONE, stoppedByUser = true))
        assertEquals("Cancelled", AgentPresentation.runStatusLabel(AgentRunStatus.CANCELLED, stoppedByUser = true))
    }

    @Test
    fun `step status labels include distinct STOPPED`() {
        assertEquals("Stopped", AgentPresentation.stepStatusLabel(StepStatus.STOPPED))
        assertEquals("Failed", AgentPresentation.stepStatusLabel(StepStatus.FAILED))
        assertEquals("Cancelled", AgentPresentation.stepStatusLabel(StepStatus.CANCELLED))
        assertEquals("Done", AgentPresentation.stepStatusLabel(StepStatus.DONE))
    }

    @Test
    fun `terminal statuses include done failed cancelled and waiting`() {
        assertTrue(AgentPresentation.isTerminal(AgentRunStatus.DONE))
        assertTrue(AgentPresentation.isTerminal(AgentRunStatus.FAILED))
        assertTrue(AgentPresentation.isTerminal(AgentRunStatus.CANCELLED))
        assertTrue(AgentPresentation.isTerminal(AgentRunStatus.WAITING_FOR_USER))
        assertFalse(AgentPresentation.isTerminal(AgentRunStatus.RUNNING))
        assertFalse(AgentPresentation.isTerminal(AgentRunStatus.IDLE))
    }

    @Test
    fun `transcript line uses the same label as the card`() {
        val step = AgentStepUi(
            index = 1,
            label = "Click: Pay",
            status = StepStatus.STOPPED,
            detail = AgentConfirmationGate.DENIED_MESSAGE
        )
        assertEquals(
            "1. Click: Pay [Stopped] ${AgentConfirmationGate.DENIED_MESSAGE}",
            AgentPresentation.transcriptLine(step)
        )
    }
}
