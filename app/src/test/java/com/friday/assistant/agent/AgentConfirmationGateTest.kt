package com.friday.assistant.agent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [AgentConfirmationGate]: when the gate asks, when it stays
 * invisible, what each denial outcome returns, and how it fails safely when
 * the confirmation path throws. Pure JVM via kotlinx.coroutines.test.
 */
class AgentConfirmationGateTest {

    private val payClick = AgentAction.Click(UiSelector(text = "Pay"))
    private val settingsClick = AgentAction.Click(UiSelector(text = "Settings"))

    @Test
    fun `non-sensitive action executes without asking`() = runTest {
        var askCount = 0
        val gate = AgentConfirmationGate(
            confirmEnabled = { true },
            requestConfirmation = { askCount++; AgentConfirmationOutcome.ALLOWED }
        )
        val result = gate.execute(settingsClick) { AgentActionResult(ok = true, message = "done") }
        assertTrue(result.ok)
        assertEquals("done", result.message)
        assertEquals(0, askCount)
    }

    @Test
    fun `sensitive action asks and executes when allowed`() = runTest {
        var askCount = 0
        var askedAction: AgentAction? = null
        val gate = AgentConfirmationGate(
            confirmEnabled = { true },
            requestConfirmation = { action ->
                askCount++
                askedAction = action
                AgentConfirmationOutcome.ALLOWED
            }
        )
        val result = gate.execute(payClick) { AgentActionResult(ok = true, message = "done") }
        assertTrue(result.ok)
        assertEquals(1, askCount)
        assertEquals(payClick, askedAction)
    }

    @Test
    fun `sensitive action returns failure when denied`() = runTest {
        val gate = AgentConfirmationGate(
            confirmEnabled = { true },
            requestConfirmation = { AgentConfirmationOutcome.DENIED }
        )
        var executed = false
        val result = gate.execute(payClick) {
            executed = true
            AgentActionResult(ok = true)
        }
        assertFalse(result.ok)
        assertEquals("Action denied by user", result.message)
        assertFalse(executed)
    }

    @Test
    fun `disabled gate executes sensitive action directly`() = runTest {
        var askCount = 0
        val gate = AgentConfirmationGate(
            confirmEnabled = { false },
            requestConfirmation = { askCount++; AgentConfirmationOutcome.ALLOWED }
        )
        val result = gate.execute(payClick) { AgentActionResult(ok = true, message = "done") }
        assertTrue(result.ok)
        assertEquals(0, askCount)
    }

    @Test
    fun `timed out confirmation fails the step with the timeout message`() = runTest {
        val gate = AgentConfirmationGate(
            confirmEnabled = { true },
            requestConfirmation = { AgentConfirmationOutcome.TIMED_OUT }
        )
        var executed = false
        val result = gate.execute(payClick) {
            executed = true
            AgentActionResult(ok = true)
        }
        assertFalse(result.ok)
        // The user must not be blamed for a timeout: its own message.
        assertEquals("Confirmation timed out", result.message)
        assertFalse(executed)
    }

    @Test
    fun `exception from requestConfirmation fails the step cleanly`() = runTest {
        val gate = AgentConfirmationGate(
            confirmEnabled = { true },
            requestConfirmation = { throw IllegalStateException("broken wiring") }
        )
        var executed = false
        val result = gate.execute(payClick) {
            executed = true
            AgentActionResult(ok = true)
        }
        // The gate catches the exception and fails the step safely instead of
        // letting a raw exception escape into the run.
        assertFalse(result.ok)
        assertEquals("Confirmation failed", result.message)
        assertFalse(executed)
    }

    @Test
    fun `cancellation from requestConfirmation propagates and does not execute`() = runTest {
        val gate = AgentConfirmationGate(
            confirmEnabled = { true },
            requestConfirmation = { throw CancellationException("run stopped") }
        )
        var executed = false
        var propagated = false
        try {
            gate.execute(payClick) {
                executed = true
                AgentActionResult(ok = true)
            }
        } catch (e: CancellationException) {
            propagated = true
        }
        // Cancellation is not a gate failure: a stopped run stays stopped.
        assertTrue(propagated)
        assertFalse(executed)
    }

    @Test
    fun `confirmEnabled toggled mid-run gates each step independently`() = runTest {
        var enabled = false
        var askCount = 0
        val gate = AgentConfirmationGate(
            confirmEnabled = { enabled },
            requestConfirmation = { askCount++; AgentConfirmationOutcome.ALLOWED }
        )
        // Step 1 with confirmation off: runs without asking.
        assertTrue(gate.execute(payClick) { AgentActionResult(ok = true) }.ok)
        assertEquals(0, askCount)
        // The user flips the Settings toggle mid-run: the next sensitive step
        // asks.
        enabled = true
        assertTrue(gate.execute(payClick) { AgentActionResult(ok = true) }.ok)
        assertEquals(1, askCount)
        // Flipping it back off mid-run returns the gate to invisible.
        enabled = false
        assertTrue(gate.execute(payClick) { AgentActionResult(ok = true) }.ok)
        assertEquals(1, askCount)
    }
}