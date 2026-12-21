package com.friday.assistant.agent

import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Integrated pure-JVM test wiring the real [AgentConfirmationFlow] into the
 * real [AgentConfirmationGate] as its `requestConfirmation`, mirroring how
 * ChatViewModel wires them for a live run, and gating the real
 * [AgentBridge.execute] behind it through a recording wrapper.
 *
 * The assertions are about the gate contract end to end: the gated action
 * (and therefore [AgentBridge.execute]) must never run on deny, on virtual
 * time timeout, or when superseded, and must run exactly once on allow.
 *
 * No accessibility service is bound in a JVM unit test, so the real
 * [AgentBridge.execute] degrades gracefully to its "not connected" failure
 * result. That is the proof it actually ran on the allow path: the bridge's
 * own result is what the gate returns. No real keys or user data anywhere.
 */
class AgentConfirmationFlowGateIntegrationTest {

    private val payClick = AgentAction.Click(UiSelector(text = "Pay"))
    private val deleteClick = AgentAction.Click(UiSelector(text = "Delete account"))

    private val registry = AgentConfirmationRegistry()
    private val flow = AgentConfirmationFlow(registry, timeoutMs = 30_000)

    /** Actions the gated execute lambda handed to the bridge, in order. */
    private val bridgeCalls = mutableListOf<AgentAction>()
    private var published: AgentConfirmationRequest? = null
    private var clearedCount = 0

    private val gate = AgentConfirmationGate(
        confirmEnabled = { true },
        requestConfirmation = { action ->
            flow.request(
                action = action,
                onRequest = { published = it },
                onCleared = { clearedCount++ }
            )
        }
    )

    /** Mirrors the production wiring: gate first, real bridge behind it. */
    private suspend fun runGatedStep(action: AgentAction): AgentActionResult =
        gate.execute(action) { agentAction ->
            bridgeCalls += agentAction
            AgentBridge.execute(agentAction)
        }

    @Test
    fun `deny never reaches the bridge and fails the step`() = runTest {
        var result: AgentActionResult? = null
        val job = launch { result = runGatedStep(payClick) }
        runCurrent()
        assertTrue(registry.isPending(published!!.id))
        assertTrue(registry.resolve(published!!.id, false))
        job.join()
        assertFalse(result!!.ok)
        assertEquals(AgentConfirmationGate.DENIED_MESSAGE, result!!.message)
        assertTrue(bridgeCalls.isEmpty())
        assertFalse(registry.isPending(published!!.id))
        // The resolve path already cleared the slot, so the flow's cleanup
        // does not fire onCleared a second time.
        assertEquals(0, clearedCount)
    }

    @Test
    fun `virtual-time timeout never reaches the bridge and fails the step`() = runTest {
        var result: AgentActionResult? = null
        val job = launch { result = runGatedStep(payClick) }
        runCurrent()
        assertTrue(registry.isPending(published!!.id))
        // Virtual time only: advance up to (but not including) the deadline,
        // then let the scheduled timeout fire. No real waiting anywhere.
        advanceTimeBy(30_000)
        advanceUntilIdle()
        job.join()
        assertFalse(result!!.ok)
        // The user must not be blamed for a timeout: its own message.
        assertEquals(AgentConfirmationGate.TIMED_OUT_MESSAGE, result!!.message)
        assertTrue(bridgeCalls.isEmpty())
        assertFalse(registry.isPending(published!!.id))
        assertEquals(1, clearedCount)
    }

    @Test
    fun `superseded confirmation never reaches the bridge, the newer one may`() = runTest {
        var firstResult: AgentActionResult? = null
        val firstJob = launch { firstResult = runGatedStep(payClick) }
        runCurrent()
        val firstId = published!!.id
        var secondResult: AgentActionResult? = null
        val secondJob = launch { secondResult = runGatedStep(deleteClick) }
        runCurrent()
        // The superseded step denies itself without any answer and must not
        // execute the bridge or clear the newer request's slot.
        firstJob.join()
        assertFalse(firstResult!!.ok)
        assertEquals(AgentConfirmationGate.DENIED_MESSAGE, firstResult!!.message)
        assertTrue(bridgeCalls.isEmpty())
        assertFalse(registry.isPending(firstId))
        assertTrue(registry.isPending(published!!.id))
        // The newer request is untouched and still resolvable; allowing it
        // runs exactly that action through the bridge.
        assertTrue(registry.resolve(published!!.id, true))
        secondJob.join()
        assertFalse(secondResult!!.ok)
        assertTrue(secondResult!!.message.contains("not connected"))
        assertEquals(listOf(deleteClick), bridgeCalls)
    }

    @Test
    fun `broken publish fails the step cleanly without reaching the bridge`() = runTest {
        // The flow's onRequest throws (broken UI wiring). The flow releases
        // its own slot and completes its deferred, the gate catches the
        // rethrow and fails the step with
        // AgentConfirmationGate.CONFIRMATION_FAILED_MESSAGE ("Could not ask for
        // confirmation, so the task stopped.") instead of letting a raw
        // exception escape, and the bridge is never reached.
        val brokenFlow = AgentConfirmationFlow(registry, timeoutMs = 30_000)
        val brokenGate = AgentConfirmationGate(
            confirmEnabled = { true },
            requestConfirmation = { action ->
                brokenFlow.request(
                    action = action,
                    onRequest = { throw IllegalStateException("publish failed") },
                    onCleared = { }
                )
            }
        )
        val result = brokenGate.execute(payClick) { agentAction ->
            bridgeCalls += agentAction
            AgentBridge.execute(agentAction)
        }
        assertFalse(result.ok)
        assertEquals(AgentConfirmationGate.CONFIRMATION_FAILED_MESSAGE, result.message)
        assertTrue(bridgeCalls.isEmpty())
        // The failed request left no pending slot behind.
        assertNull(registry.denyPending())
    }

    @Test
    fun `allow runs the action through the bridge exactly once`() = runTest {
        var result: AgentActionResult? = null
        val job = launch { result = runGatedStep(payClick) }
        runCurrent()
        assertTrue(registry.isPending(published!!.id))
        assertTrue(registry.resolve(published!!.id, true))
        job.join()
        // The bridge ran (its graceful "not connected" failure is the proof:
        // no accessibility service is bound in a JVM unit test), and it ran
        // with exactly the gated action.
        assertEquals(listOf(payClick), bridgeCalls)
        assertFalse(result!!.ok)
        assertTrue(result!!.message.contains("not connected"))
        assertFalse(registry.isPending(published!!.id))
        // The allow path resolved the request itself, so the flow's cleanup
        // did not fire onCleared a second time.
        assertEquals(0, clearedCount)
    }
}