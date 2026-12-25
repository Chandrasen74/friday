package com.friday.assistant.accessibility

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccessibilityConnectionStateTest {

    @Test
    fun startsDisconnectedByDefault() {
        val state = AccessibilityConnectionState()
        assertFalse(state.connected.value)
    }

    @Test
    fun updatePublishesCurrentValue() {
        val state = AccessibilityConnectionState()
        state.update(true)
        assertTrue(state.connected.value)
        state.update(false)
        assertFalse(state.connected.value)
    }

    @Test
    fun collectorsSeeConnectAndDisconnectChanges() = runTest {
        val state = AccessibilityConnectionState()
        val seen = mutableListOf<Boolean>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            state.connected.collect { seen.add(it) }
        }
        runCurrent()
        assertEquals(listOf(false), seen)

        state.update(true)
        runCurrent()
        // A duplicate value must not produce a second emission.
        state.update(true)
        runCurrent()
        state.update(false)
        runCurrent()

        assertEquals(listOf(false, true, false), seen)
    }
}
