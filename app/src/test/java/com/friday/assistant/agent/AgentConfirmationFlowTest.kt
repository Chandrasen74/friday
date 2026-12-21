package com.friday.assistant.agent

import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [AgentConfirmationFlow]: the timeout, cancel, supersede and
 * resolve lifecycle of a pending sensitive-action confirmation, driven with
 * kotlinx.coroutines.test virtual time. The timeout is injected, so no test
 * ever waits real seconds.
 */
class AgentConfirmationFlowTest {

    private val payClick = AgentAction.Click(UiSelector(text = "Pay"))
    private val deleteClick = AgentAction.Click(UiSelector(text = "Delete account"))

    @Test
    fun `allow resolves the request with ALLOWED`() = runTest {
        val registry = AgentConfirmationRegistry()
        val flow = AgentConfirmationFlow(registry, timeoutMs = 60_000)
        var outcome: AgentConfirmationOutcome? = null
        var publishedId: String? = null
        var clearedCount = 0
        val job = launch {
            outcome = flow.request(
                action = payClick,
                onRequest = { publishedId = it.id },
                onCleared = { clearedCount++ }
            )
        }
        runCurrent()
        assertTrue(registry.isPending(publishedId!!))
        assertTrue(registry.resolve(publishedId!!, true))
        job.join()
        assertEquals(AgentConfirmationOutcome.ALLOWED, outcome)
        // The resolve path already cleared the slot, so the flow's cleanup
        // does not fire onCleared a second time.
        assertEquals(0, clearedCount)
        assertFalse(registry.isPending(publishedId!!))
    }

    @Test
    fun `deny resolves the request with DENIED`() = runTest {
        val registry = AgentConfirmationRegistry()
        val flow = AgentConfirmationFlow(registry, timeoutMs = 60_000)
        var outcome: AgentConfirmationOutcome? = null
        var publishedId: String? = null
        val job = launch {
            outcome = flow.request(payClick, onRequest = { publishedId = it.id })
        }
        runCurrent()
        assertTrue(registry.resolve(publishedId!!, false))
        job.join()
        assertEquals(AgentConfirmationOutcome.DENIED, outcome)
        assertFalse(registry.isPending(publishedId!!))
    }

    @Test
    fun `request carries goal explanation and masked description`() = runTest {
        val registry = AgentConfirmationRegistry()
        val flow = AgentConfirmationFlow(registry, timeoutMs = 60_000)
        var published: AgentConfirmationRequest? = null
        val job = launch {
            flow.request(
                action = AgentAction.TypeText(UiSelector(text = "Card number"), text = "4242424242424242"),
                goal = "buy a ticket",
                onRequest = { published = it }
            )
        }
        runCurrent()
        val request = published!!
        assertEquals("buy a ticket", request.goal)
        assertEquals(SensitiveActionPolicy.PAYMENT_EXPLANATION, request.explanation)
        assertEquals(
            "Type \"${SensitiveActionPolicy.TYPED_TEXT_MASK}\" into \"Card number\"",
            request.description
        )
        assertFalse(request.description.contains("4242"))
        assertTrue(registry.resolve(request.id, false))
        job.join()
    }

    @Test
    fun `timeout times out and clears the pending request`() = runTest {
        val registry = AgentConfirmationRegistry()
        val flow = AgentConfirmationFlow(registry, timeoutMs = 60_000)
        var outcome: AgentConfirmationOutcome? = null
        var publishedId: String? = null
        var clearedCount = 0
        val job = launch {
            outcome = flow.request(
                action = payClick,
                onRequest = { publishedId = it.id },
                onCleared = { clearedCount++ }
            )
        }
        runCurrent()
        assertTrue(registry.isPending(publishedId!!))
        // Virtual time: advance up to (but not including) the deadline, then
        // let the scheduled timeout fire. No real waiting anywhere.
        advanceTimeBy(60_000)
        assertNull(outcome)
        advanceUntilIdle()
        job.join()
        assertEquals(AgentConfirmationOutcome.TIMED_OUT, outcome)
        // The timeout path owns the cleanup: the slot is cleared and the
        // dialog-clear callback fired exactly once.
        assertEquals(1, clearedCount)
        assertFalse(registry.isPending(publishedId!!))
    }

    @Test
    fun `cancelling the caller propagates cancellation and cleans up the slot`() = runTest {
        // Mirrors stopping a run mid-confirmation: the caller's coroutine is
        // cancelled while the request is still pending. Cancellation must
        // propagate untouched (structured concurrency), the pending slot must
        // not be left behind, and the dialog-clear callback must fire once.
        val registry = AgentConfirmationRegistry()
        val flow = AgentConfirmationFlow(registry, timeoutMs = 60_000)
        var outcome: AgentConfirmationOutcome? = null
        var publishedId: String? = null
        var clearedCount = 0
        val job = launch {
            outcome = flow.request(
                action = payClick,
                onRequest = { publishedId = it.id },
                onCleared = { clearedCount++ }
            )
        }
        runCurrent()
        assertTrue(registry.isPending(publishedId!!))
        job.cancel()
        job.join()
        // Cancellation propagated: the request never returned an outcome and
        // the job ends cancelled rather than denied or timed out.
        assertNull(outcome)
        assertTrue(job.isCancelled)
        // The flow's finally cleanup still ran: the slot is released and
        // onCleared fired exactly once.
        assertFalse(registry.isPending(publishedId!!))
        assertEquals(1, clearedCount)
    }

    @Test
    fun `cancel while waiting denies and clears the pending request`() = runTest {
        // Mirrors stopGeneration/cancelActiveGeneration: denyPending() without
        // the id. The waiter observes DENIED and the slot ends up empty.
        val registry = AgentConfirmationRegistry()
        val flow = AgentConfirmationFlow(registry, timeoutMs = 60_000)
        var outcome: AgentConfirmationOutcome? = null
        var publishedId: String? = null
        val job = launch {
            outcome = flow.request(payClick, onRequest = { publishedId = it.id })
        }
        runCurrent()
        assertEquals(publishedId, registry.denyPending())
        job.join()
        assertEquals(AgentConfirmationOutcome.DENIED, outcome)
        assertFalse(registry.isPending(publishedId!!))
    }

    @Test
    fun `superseding request denies the old pending one`() = runTest {
        val registry = AgentConfirmationRegistry()
        val flow = AgentConfirmationFlow(registry, timeoutMs = 60_000)
        var firstOutcome: AgentConfirmationOutcome? = null
        var firstId: String? = null
        var firstCleared = 0
        val firstJob = launch {
            firstOutcome = flow.request(
                action = payClick,
                onRequest = { firstId = it.id },
                onCleared = { firstCleared++ }
            )
        }
        runCurrent()
        var secondOutcome: AgentConfirmationOutcome? = null
        var secondId: String? = null
        val secondJob = launch {
            secondOutcome = flow.request(
                action = deleteClick,
                onRequest = { secondId = it.id }
            )
        }
        runCurrent()
        // The first request was superseded: it denies itself without any
        // answer and must not clear the newer request's slot or dialog.
        firstJob.join()
        assertEquals(AgentConfirmationOutcome.DENIED, firstOutcome)
        assertEquals(0, firstCleared)
        assertTrue(registry.isPending(secondId!!))
        // The newer request is untouched and still resolvable.
        assertTrue(registry.resolve(secondId!!, true))
        secondJob.join()
        assertEquals(AgentConfirmationOutcome.ALLOWED, secondOutcome)
    }

    @Test
    fun `onRequest throwing releases its own slot and rethrows without wiping a newer request`() = runTest {
        // Broken UI wiring: publishing fails after a newer request already
        // took the slot. The failed request must release only its own slot
        // (completing its deferred so nothing dangles) and rethrow, so the
        // gate can fail the step cleanly. The newer request is untouched.
        val registry = AgentConfirmationRegistry()
        val flow = AgentConfirmationFlow(registry, timeoutMs = 60_000)
        var publishedId: String? = null
        var clearedCount = 0
        var thrown: Exception? = null
        val job = launch {
            try {
                flow.request(
                    action = payClick,
                    onRequest = {
                        publishedId = it.id
                        // A newer request supersedes this one, then the
                        // publish itself fails.
                        registry.begin("newer-request")
                        throw IllegalStateException("publish failed")
                    },
                    onCleared = { clearedCount++ }
                )
            } catch (e: IllegalStateException) {
                thrown = e
            }
        }
        runCurrent()
        job.join()
        assertNotNull(thrown)
        assertTrue(job.isCompleted)
        assertFalse(job.isCancelled)
        // The failed request completed its own deferred and released only its
        // own slot: the newer request that superseded it still owns the slot.
        assertTrue(registry.isPending("newer-request"))
        assertFalse(registry.isPending(publishedId!!))
        // No dialog was ever published, so onCleared does not fire.
        assertEquals(0, clearedCount)
    }

    @Test
    fun `stale id resolve is ignored and the pending request survives`() = runTest {
        val registry = AgentConfirmationRegistry()
        val flow = AgentConfirmationFlow(registry, timeoutMs = 60_000)
        var outcome: AgentConfirmationOutcome? = null
        var publishedId: String? = null
        val job = launch {
            outcome = flow.request(payClick, onRequest = { publishedId = it.id })
        }
        runCurrent()
        // A tap on a stale (or empty) dialog cannot answer the live request.
        assertFalse(registry.resolve("stale-id", true))
        assertFalse(registry.resolve("", false))
        assertTrue(registry.isPending(publishedId!!))
        assertTrue(registry.resolve(publishedId!!, false))
        job.join()
        assertEquals(AgentConfirmationOutcome.DENIED, outcome)
    }

    @Test
    fun `double resolve is safe and the first answer wins`() = runTest {
        val registry = AgentConfirmationRegistry()
        val flow = AgentConfirmationFlow(registry, timeoutMs = 60_000)
        var outcome: AgentConfirmationOutcome? = null
        var publishedId: String? = null
        val job = launch {
            outcome = flow.request(payClick, onRequest = { publishedId = it.id })
        }
        runCurrent()
        assertTrue(registry.resolve(publishedId!!, true))
        // Allow tapped twice (or a stale dialog): the second resolve is a
        // safe no-op and cannot flip the answer.
        assertFalse(registry.resolve(publishedId!!, false))
        job.join()
        assertEquals(AgentConfirmationOutcome.ALLOWED, outcome)
    }

    @Test
    fun `answer arriving after timeout is rejected`() = runTest {
        val registry = AgentConfirmationRegistry()
        val flow = AgentConfirmationFlow(registry, timeoutMs = 60_000)
        var outcome: AgentConfirmationOutcome? = null
        var publishedId: String? = null
        val job = launch {
            outcome = flow.request(payClick, onRequest = { publishedId = it.id })
        }
        runCurrent()
        advanceUntilIdle()
        job.join()
        assertEquals(AgentConfirmationOutcome.TIMED_OUT, outcome)
        assertFalse(registry.resolve(publishedId!!, true))
        assertFalse(registry.isPending(publishedId!!))
    }

    @Test
    fun `late answer from superseded dialog cannot resolve the newer request`() = runTest {
        val registry = AgentConfirmationRegistry()
        val flow = AgentConfirmationFlow(registry, timeoutMs = 60_000)
        var firstId: String? = null
        var secondId: String? = null
        var secondOutcome: AgentConfirmationOutcome? = null
        val firstJob = launch {
            flow.request(payClick, onRequest = { firstId = it.id })
        }
        runCurrent()
        val secondJob = launch {
            secondOutcome = flow.request(deleteClick, onRequest = { secondId = it.id })
        }
        runCurrent()
        firstJob.join()
        // The first dialog's Allow tap arrives late: it must be ignored and
        // must not answer the newer request.
        assertFalse(registry.resolve(firstId!!, true))
        assertTrue(registry.isPending(secondId!!))
        assertTrue(registry.resolve(secondId!!, false))
        secondJob.join()
        assertEquals(AgentConfirmationOutcome.DENIED, secondOutcome)
    }
}