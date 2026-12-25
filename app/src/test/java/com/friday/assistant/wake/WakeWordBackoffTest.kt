package com.friday.assistant.wake

import org.junit.Assert.assertEquals
import org.junit.Test

class WakeWordBackoffTest {

    @Test
    fun backoffGrowsWithRepeatedErrors() {
        assertEquals(900L, WakeWordPolicy.retryDelayMs(0))
        assertEquals(1800L, WakeWordPolicy.retryDelayMs(1))
        assertEquals(3600L, WakeWordPolicy.retryDelayMs(2))
        assertEquals(7200L, WakeWordPolicy.retryDelayMs(3))
        assertEquals(14400L, WakeWordPolicy.retryDelayMs(4))
    }

    @Test
    fun backoffIsCappedForLongErrorRuns() {
        assertEquals(28800L, WakeWordPolicy.retryDelayMs(5))
        assertEquals(28800L, WakeWordPolicy.retryDelayMs(6))
        assertEquals(28800L, WakeWordPolicy.retryDelayMs(50))
    }

    @Test
    fun negativeErrorCountUsesBaseDelay() {
        assertEquals(900L, WakeWordPolicy.retryDelayMs(-3))
    }
}
