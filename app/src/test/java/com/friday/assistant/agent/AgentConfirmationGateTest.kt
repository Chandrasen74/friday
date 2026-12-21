package com.friday.assistant.agent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [AgentConfirmationGate]: when the gate asks, when it stays
 * invisible, what each denial outcome returns, and how it fails safely when
 * the confirmation path throws. Pure JVM via kotlinx.coroutines.test.
 */
@OptIn(ExperimentalCoroutinesApi::class)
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
        assertEquals(AgentConfirmationGate.DENIED_MESSAGE, result.message)
        assertEquals(AgentResultReason.DENIED, result.reason)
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
        assertEquals(AgentConfirmationGate.TIMED_OUT_MESSAGE, result.message)
        assertEquals(AgentResultReason.TIMED_OUT, result.reason)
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
        assertEquals(AgentConfirmationGate.CONFIRMATION_FAILED_MESSAGE, result.message)
        assertEquals(AgentResultReason.CONFIRMATION_FAILED, result.reason)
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

    @Test
    fun `node id only action with resolved sensitive label asks using resolved label`() = runTest {
        var askedAction: AgentAction? = null
        val gate = AgentConfirmationGate(
            confirmEnabled = { true },
            requestConfirmation = { action ->
                askedAction = action
                AgentConfirmationOutcome.ALLOWED
            },
            resolveLabel = { selector -> if (selector.nodeId == 7) "Pay" else null },
            allowedSettleDelayMs = 0L
        )
        val original = AgentAction.Click(UiSelector(nodeId = 7))
        var executedAction: AgentAction? = null
        val result = gate.execute(original) { action ->
            executedAction = action
            AgentActionResult(ok = true)
        }
        assertTrue(result.ok)
        // Classification and description use the resolved live label.
        assertEquals("Click \"Pay\"", SensitiveActionPolicy.describe(askedAction!!))
        // Execution still receives the original selector, so resolution never
        // changes which node is matched.
        assertEquals(original, executedAction)
    }

    @Test
    fun `node id only action with resolved non-sensitive label runs without asking`() = runTest {
        var askCount = 0
        val gate = AgentConfirmationGate(
            confirmEnabled = { true },
            requestConfirmation = { askCount++; AgentConfirmationOutcome.ALLOWED },
            resolveLabel = { "Settings" }
        )
        val result = gate.execute(AgentAction.Click(UiSelector(nodeId = 3))) {
            AgentActionResult(ok = true)
        }
        assertTrue(result.ok)
        assertEquals(0, askCount)
    }

    @Test
    fun `unresolved node id only action fails closed when confirmation is on`() = runTest {
        var askCount = 0
        var executed = false
        val gate = AgentConfirmationGate(
            confirmEnabled = { true },
            requestConfirmation = { askCount++; AgentConfirmationOutcome.ALLOWED },
            resolveLabel = { null }
        )
        val result = gate.execute(AgentAction.Click(UiSelector(nodeId = 7))) {
            executed = true
            AgentActionResult(ok = true)
        }
        assertFalse(result.ok)
        assertEquals(AgentConfirmationGate.UNRESOLVED_TARGET_MESSAGE, result.message)
        assertEquals(0, askCount)
        assertFalse(executed)
    }

    @Test
    fun `resolver exception fails closed instead of running the action`() = runTest {
        var executed = false
        val gate = AgentConfirmationGate(
            confirmEnabled = { true },
            requestConfirmation = { AgentConfirmationOutcome.ALLOWED },
            resolveLabel = { throw IllegalStateException("service died") }
        )
        val result = gate.execute(AgentAction.TypeText(UiSelector(nodeId = 2), text = "secret")) {
            executed = true
            AgentActionResult(ok = true)
        }
        assertFalse(result.ok)
        assertEquals(AgentConfirmationGate.UNRESOLVED_TARGET_MESSAGE, result.message)
        assertFalse(executed)
    }

    @Test
    fun `unresolved node id only action with sensitive reason still asks`() = runTest {
        var askCount = 0
        val gate = AgentConfirmationGate(
            confirmEnabled = { true },
            requestConfirmation = { askCount++; AgentConfirmationOutcome.DENIED },
            resolveLabel = { null }
        )
        val result = gate.execute(
            AgentAction.Click(UiSelector(nodeId = 7), reason = "tap the delete option")
        ) { AgentActionResult(ok = true) }
        assertFalse(result.ok)
        assertEquals(AgentConfirmationGate.DENIED_MESSAGE, result.message)
        assertEquals(1, askCount)
    }

    @Test
    fun `confirmation off runs unresolved node id only action directly`() = runTest {
        var askCount = 0
        var executed = false
        val gate = AgentConfirmationGate(
            confirmEnabled = { false },
            requestConfirmation = { askCount++; AgentConfirmationOutcome.DENIED },
            resolveLabel = { null }
        )
        val result = gate.execute(AgentAction.Click(UiSelector(nodeId = 7))) {
            executed = true
            AgentActionResult(ok = true)
        }
        assertTrue(result.ok)
        assertEquals(0, askCount)
        assertTrue(executed)
    }

    @Test
    fun `allowed sensitive action waits for the settle delay before executing`() = runTest {
        var executed = false
        var result: AgentActionResult? = null
        val gate = AgentConfirmationGate(
            confirmEnabled = { true },
            requestConfirmation = { AgentConfirmationOutcome.ALLOWED },
            allowedSettleDelayMs = 2_000L
        )
        val job = launch {
            result = gate.execute(payClick) {
                executed = true
                AgentActionResult(ok = true)
            }
        }
        // The dialog resolves ALLOWED at once, but execution waits for the
        // settle delay so the dialog can dismiss first (virtual time only).
        runCurrent()
        assertFalse(executed)
        assertNull(result)
        advanceTimeBy(1_999L)
        runCurrent()
        assertFalse(executed)
        assertNull(result)
        advanceTimeBy(1L)
        runCurrent()
        assertTrue(executed)
        assertTrue(result!!.ok)
        job.join()
    }

    @Test
    fun `node id only type text uses resolved label, masks payload, and executes original action`() = runTest {
        val secret = "4242424242424242"
        val original = AgentAction.TypeText(
            selector = UiSelector(nodeId = 11),
            text = secret,
            clearFirst = true
        )
        var lookups = 0
        var askedAction: AgentAction? = null
        var executedAction: AgentAction? = null
        val gate = AgentConfirmationGate(
            confirmEnabled = { true },
            requestConfirmation = { action ->
                askedAction = action
                AgentConfirmationOutcome.ALLOWED
            },
            resolveLabel = { selector ->
                lookups++
                if (selector.nodeId == 11) "Card number" else null
            },
            allowedSettleDelayMs = 0L
        )
        val result = gate.execute(original) { action ->
            executedAction = action
            AgentActionResult(ok = true)
        }
        assertTrue(result.ok)
        // Confirmation copy: resolved sensitive label is the target, typed
        // payload is masked and never rendered.
        val asked = askedAction as AgentAction.TypeText
        assertEquals("Card number", asked.selector.text)
        assertEquals(11, asked.selector.nodeId)
        assertEquals(
            "Type \"${SensitiveActionPolicy.TYPED_TEXT_MASK}\" into \"Card number\"",
            SensitiveActionPolicy.describe(asked)
        )
        assertFalse(SensitiveActionPolicy.describe(asked).contains(secret))
        // Executed action is the untouched original: nodeId-only selector,
        // original typed text and clearFirst intact.
        assertEquals(original, executedAction)
        val executed = executedAction as AgentAction.TypeText
        assertNull(executed.selector.text)
        assertEquals(secret, executed.text)
        assertTrue(executed.clearFirst)
        // Resolved once for the dialog and once more to re-verify after the
        // settle delay; the unchanged label lets the action run.
        assertEquals(2, lookups)
    }

    @Test
    fun `node id only click fails closed when resolved label changes during settle delay`() = runTest {
        // Stateful resolver: the live tree shifts while the dialog settles, so
        // the same nodeId now resolves to a different label than the one the
        // user confirmed.
        val labels = listOf("Pay", "Delete account")
        var lookups = 0
        var askedAction: AgentAction? = null
        var executed = false
        val gate = AgentConfirmationGate(
            confirmEnabled = { true },
            requestConfirmation = { action ->
                askedAction = action
                AgentConfirmationOutcome.ALLOWED
            },
            resolveLabel = { labels.getOrNull(lookups++) },
            allowedSettleDelayMs = 2_000L
        )
        val result = gate.execute(AgentAction.Click(UiSelector(nodeId = 7))) {
            executed = true
            AgentActionResult(ok = true)
        }
        assertEquals("Click \"Pay\"", SensitiveActionPolicy.describe(askedAction!!))
        assertFalse(result.ok)
        assertEquals(AgentConfirmationGate.UNRESOLVED_TARGET_MESSAGE, result.message)
        assertFalse(executed)
        // Both the dialog label and the post-settle re-check consumed a lookup.
        assertEquals(2, lookups)
    }

    @Test
    fun `node id only long click fails closed when label no longer resolves during settle delay`() = runTest {
        val labels = listOf("Delete account", null)
        var lookups = 0
        var executed = false
        val gate = AgentConfirmationGate(
            confirmEnabled = { true },
            requestConfirmation = { AgentConfirmationOutcome.ALLOWED },
            resolveLabel = { labels.getOrNull(lookups++) },
            allowedSettleDelayMs = 0L
        )
        val result = gate.execute(AgentAction.LongClick(UiSelector(nodeId = 9))) {
            executed = true
            AgentActionResult(ok = true)
        }
        assertFalse(result.ok)
        assertEquals(AgentConfirmationGate.UNRESOLVED_TARGET_MESSAGE, result.message)
        assertFalse(executed)
        assertEquals(2, lookups)
    }

    @Test
    fun `node id only click fails closed when resolver fails during settle delay`() = runTest {
        var lookups = 0
        var executed = false
        val gate = AgentConfirmationGate(
            confirmEnabled = { true },
            requestConfirmation = { AgentConfirmationOutcome.ALLOWED },
            resolveLabel = {
                lookups++
                if (lookups == 1) "Pay" else throw IllegalStateException("service died")
            },
            allowedSettleDelayMs = 0L
        )
        val result = gate.execute(AgentAction.Click(UiSelector(nodeId = 7))) {
            executed = true
            AgentActionResult(ok = true)
        }
        assertFalse(result.ok)
        assertEquals(AgentConfirmationGate.UNRESOLVED_TARGET_MESSAGE, result.message)
        assertFalse(executed)
        assertEquals(2, lookups)
    }

    @Test
    fun `reason gated node id only action is not re-verified and still executes when allowed`() = runTest {
        // Residual limitation (documented on AgentConfirmationGate): when no
        // label resolves at dialog time, the action is gated by its sensitive
        // reason alone. There is no confirmed label to compare against, so the
        // ALLOWED path keeps the existing behavior even if a label resolves
        // for the same nodeId after the dialog.
        val labels = listOf(null, "Settings")
        var lookups = 0
        var askedAction: AgentAction? = null
        var executedAction: AgentAction? = null
        val gate = AgentConfirmationGate(
            confirmEnabled = { true },
            requestConfirmation = { action ->
                askedAction = action
                AgentConfirmationOutcome.ALLOWED
            },
            resolveLabel = { labels.getOrNull(lookups++) },
            allowedSettleDelayMs = 0L
        )
        val original = AgentAction.Click(
            UiSelector(nodeId = 7),
            reason = "tap the delete option"
        )
        val result = gate.execute(original) { action ->
            executedAction = action
            AgentActionResult(ok = true)
        }
        assertTrue(result.ok)
        // The dialog was driven by the reason fallback, not a resolved label.
        assertEquals(
            "Click \"tap the delete option\"",
            SensitiveActionPolicy.describe(askedAction!!)
        )
        // No re-verification lookup happened after the dialog.
        assertEquals(1, lookups)
        assertEquals(original, executedAction)
    }
}