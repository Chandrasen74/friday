package com.friday.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GenerationInterruptionPolicyTest {
    @Test
    fun streamingProgressIsPersistedImmediatelyThenAtTheRequestedInterval() {
        assertTrue(GenerationInterruptionPolicy.shouldPersistStreamingProgress(0L, 1_000L, 250L))
        assertFalse(GenerationInterruptionPolicy.shouldPersistStreamingProgress(1_000L, 1_249L, 250L))
        assertTrue(GenerationInterruptionPolicy.shouldPersistStreamingProgress(1_000L, 1_250L, 250L))
    }

    @Test
    fun streamingProgressIsPersistedAfterClockRegression() {
        assertTrue(GenerationInterruptionPolicy.shouldPersistStreamingProgress(2_000L, 1_000L, 250L))
    }

    @Test
    fun streamingPersistenceGateKeepsTrailingWorkPendingDuringAnActiveSave() {
        val gate = StreamingProgressPersistenceGate(minimumIntervalMs = 250L)

        gate.request()
        assertTrue(gate.consumeIfDue(1_000L))

        gate.request()
        assertTrue(gate.hasPending())
        assertFalse(gate.consumeIfDue(1_001L))
        assertTrue(gate.hasPending())

        assertEquals(249L, gate.millisUntilReady(1_001L))
        assertTrue(gate.consumeIfDue(1_250L))
        assertFalse(gate.hasPending())
    }

    @Test
    fun streamingPersistenceGateResetsForANewGeneration() {
        val gate = StreamingProgressPersistenceGate(minimumIntervalMs = 250L)

        gate.request()
        assertTrue(gate.consumeIfDue(1_000L))
        gate.request()

        gate.reset()

        assertFalse(gate.hasPending())
        assertEquals(0L, gate.millisUntilReady(1_001L))

        gate.request()
        assertTrue(gate.consumeIfDue(1_001L))
    }

    @Test
    fun interruptSessionsPreservesPartialTextAndMarksItInterrupted() {
        val sessions = listOf(
            ChatSession(
                id = "session-1",
                messages = listOf(
                    ChatMessage(role = ChatRole.USER, content = "Synthetic prompt"),
                    ChatMessage(
                        id = "assistant-1",
                        role = ChatRole.ASSISTANT,
                        content = "Partial synthetic response",
                        isStreaming = true
                    )
                )
            )
        )

        val interrupted = GenerationInterruptionPolicy.interruptSessions(sessions)
        val message = interrupted.single().messages.last()

        assertEquals(
            "Partial synthetic response\n\n[Generation interrupted when the app closed.]",
            message.content
        )
        assertFalse(message.isStreaming)
        assertTrue(message.isError)
    }

    @Test
    fun interruptSessionsPreservesRawWhitespaceAroundPartialText() {
        val sessions = listOf(
            ChatSession(
                id = "session-1",
                messages = listOf(
                    ChatMessage(
                        id = "assistant-1",
                        role = ChatRole.ASSISTANT,
                        content = "  Partial synthetic response  ",
                        isStreaming = true
                    ),
                    ChatMessage(
                        id = "assistant-2",
                        role = ChatRole.ASSISTANT,
                        content = "   ",
                        isStreaming = true
                    )
                )
            )
        )

        val messages = GenerationInterruptionPolicy.interruptSessions(sessions)
            .single()
            .messages

        assertEquals(
            "  Partial synthetic response  \n\n${GenerationInterruptionPolicy.INTERRUPTED_NOTICE}",
            messages[0].content
        )
        assertEquals(
            "   \n\n${GenerationInterruptionPolicy.INTERRUPTED_NOTICE}",
            messages[1].content
        )
    }

    @Test
    fun interruptSessionsUsesClearMarkerWhenNoPartialTextExists() {
        val sessions = listOf(
            ChatSession(
                id = "session-1",
                messages = listOf(
                    ChatMessage(
                        id = "assistant-1",
                        role = ChatRole.ASSISTANT,
                        content = "",
                        isStreaming = true
                    )
                )
            )
        )

        val message = GenerationInterruptionPolicy.interruptSessions(sessions)
            .single()
            .messages
            .single()

        assertEquals("(interrupted)", message.content)
        assertFalse(message.isStreaming)
        assertTrue(message.isError)
    }

    @Test
    fun interruptSessionsDoesNotDuplicateAnExistingInterruptionNotice() {
        val sessions = listOf(
            ChatSession(
                id = "session-1",
                messages = listOf(
                    ChatMessage(
                        id = "assistant-1",
                        role = ChatRole.ASSISTANT,
                        content = "Partial synthetic response\n\n[Generation interrupted when the app closed.]",
                        isStreaming = true
                    )
                )
            )
        )

        val message = GenerationInterruptionPolicy.interruptSessions(sessions)
            .single()
            .messages
            .single()

        assertEquals(
            "Partial synthetic response\n\n[Generation interrupted when the app closed.]",
            message.content
        )
        assertFalse(message.isStreaming)
        assertTrue(message.isError)
    }

    @Test
    fun interruptSessionsLeavesCompletedMessagesUnchanged() {
        val completed = ChatMessage(
            id = "assistant-1",
            role = ChatRole.ASSISTANT,
            content = "Completed synthetic response"
        )
        val sessions = listOf(ChatSession(id = "session-1", messages = listOf(completed)))

        val message = GenerationInterruptionPolicy.interruptSessions(sessions)
            .single()
            .messages
            .single()

        assertEquals(completed, message)
    }
}
