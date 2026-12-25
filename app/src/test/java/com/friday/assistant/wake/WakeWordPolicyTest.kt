package com.friday.assistant.wake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordPolicyTest {

    @Test
    fun canStartOnlyWhenEnabledAndMicGranted() {
        assertTrue(WakeWordPolicy.canStart(enabled = true, micGranted = true))
        assertFalse(WakeWordPolicy.canStart(enabled = true, micGranted = false))
        assertFalse(WakeWordPolicy.canStart(enabled = false, micGranted = true))
        assertFalse(WakeWordPolicy.canStart(enabled = false, micGranted = false))
    }

    @Test
    fun canEnableRequiresMicAndNotifications() {
        assertTrue(WakeWordPolicy.canEnableWakeWord(micGranted = true, notificationsGranted = true))
        assertFalse(WakeWordPolicy.canEnableWakeWord(micGranted = true, notificationsGranted = false))
        assertFalse(WakeWordPolicy.canEnableWakeWord(micGranted = false, notificationsGranted = true))
        assertFalse(WakeWordPolicy.canEnableWakeWord(micGranted = false, notificationsGranted = false))
    }

    @Test
    fun statusLabelReflectsState() {
        assertEquals("Off", WakeWordPolicy.statusLabel(enabled = false, micGranted = true))
        assertEquals(
            "Waiting for microphone permission",
            WakeWordPolicy.statusLabel(enabled = true, micGranted = false)
        )
        assertEquals(
            "Listening for \"Hey FRIDAY\"",
            WakeWordPolicy.statusLabel(enabled = true, micGranted = true)
        )
    }
}
