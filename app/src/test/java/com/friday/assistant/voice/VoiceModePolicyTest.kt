package com.friday.assistant.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceModePolicyTest {

    @Test
    fun deriveUsesListeningFirst() {
        assertEquals(VoiceModeState.LISTENING, VoiceModePolicy.derive(listening = true, generating = false, speaking = false))
        assertEquals(VoiceModeState.LISTENING, VoiceModePolicy.derive(listening = true, generating = true, speaking = true))
    }

    @Test
    fun deriveUsesThinkingBeforeSpeakingWhenNotListening() {
        assertEquals(VoiceModeState.THINKING, VoiceModePolicy.derive(listening = false, generating = true, speaking = true))
        assertEquals(VoiceModeState.THINKING, VoiceModePolicy.derive(listening = false, generating = true, speaking = false))
    }

    @Test
    fun deriveUsesSpeakingThenIdle() {
        assertEquals(VoiceModeState.SPEAKING, VoiceModePolicy.derive(listening = false, generating = false, speaking = true))
        assertEquals(VoiceModeState.IDLE, VoiceModePolicy.derive(listening = false, generating = false, speaking = false))
    }

    @Test
    fun labelsCoverAllStates() {
        assertEquals("Ready", VoiceModePolicy.label(VoiceModeState.IDLE))
        assertEquals("Listening...", VoiceModePolicy.label(VoiceModeState.LISTENING))
        assertEquals("Thinking...", VoiceModePolicy.label(VoiceModeState.THINKING))
        assertEquals("Speaking...", VoiceModePolicy.label(VoiceModeState.SPEAKING))
    }

    @Test
    fun hintsAreDistinctAndNonBlank() {
        val hints = VoiceModeState.entries.map { VoiceModePolicy.hint(it) }
        assertTrue(hints.all { it.isNotBlank() })
        assertEquals(hints.size, hints.distinct().size)
        assertNotEquals(VoiceModePolicy.label(VoiceModeState.IDLE), VoiceModePolicy.hint(VoiceModeState.IDLE))
    }
}