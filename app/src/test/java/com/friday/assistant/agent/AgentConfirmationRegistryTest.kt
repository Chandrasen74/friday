package com.friday.assistant.agent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [AgentConfirmationRegistry]: the identity guard on pending
 * sensitive-action confirmations. Stale ids, double resolves and superseded
 * requests must all be safe no-ops. Pure JVM via kotlinx.coroutines.test.
 */
class AgentConfirmationRegistryTest {

    @Test
    fun `resolve with the current id completes the deferred`() = runTest {
        val registry = AgentConfirmationRegistry()
        val deferred = registry.begin("id-1")
        assertTrue(registry.isPending("id-1"))
        assertTrue(registry.resolve("id-1", true))
        assertTrue(deferred.await())
        assertFalse(registry.isPending("id-1"))
    }

    @Test
    fun `stale id is ignored and the pending request survives`() = runTest {
        val registry = AgentConfirmationRegistry()
        val deferred = registry.begin("id-1")
        assertFalse(registry.resolve("stale-id", true))
        assertFalse(registry.resolve("", false))
        // The pending request is untouched and still resolvable.
        assertTrue(registry.isPending("id-1"))
        assertTrue(registry.resolve("id-1", false))
        assertFalse(deferred.await())
    }

    @Test
    fun `double resolve is a safe no-op`() = runTest {
        val registry = AgentConfirmationRegistry()
        val deferred = registry.begin("id-1")
        assertTrue(registry.resolve("id-1", true))
        // A second resolve (Allow tapped twice, or a stale dialog) cannot
        // flip the answer or crash.
        assertFalse(registry.resolve("id-1", false))
        assertFalse(registry.resolve("id-1", true))
        assertTrue(deferred.await())
    }

    @Test
    fun `denyPending denies whatever is pending and reports its id`() = runTest {
        val registry = AgentConfirmationRegistry()
        val deferred = registry.begin("id-1")
        assertEquals("id-1", registry.denyPending())
        assertFalse(deferred.await())
        // Nothing left to deny.
        assertNull(registry.denyPending())
    }

    @Test
    fun `begin supersedes and cancels the previous request`() = runTest {
        val registry = AgentConfirmationRegistry()
        val first = registry.begin("id-1")
        val second = registry.begin("id-2")
        assertTrue(first.isCancelled)
        assertTrue(second.isActive)
        assertTrue(registry.isPending("id-2"))
        assertFalse(registry.isPending("id-1"))
        assertTrue(registry.resolve("id-2", true))
        assertTrue(second.await())
    }

    @Test
    fun `awaiting a superseded request throws cancellation`() = runTest {
        val registry = AgentConfirmationRegistry()
        val first = registry.begin("id-1")
        registry.begin("id-2")
        var threwCancellation = false
        try {
            first.await()
        } catch (e: CancellationException) {
            threwCancellation = true
        }
        assertTrue(threwCancellation)
    }

    @Test
    fun `clearIf only clears the matching request and leaves the deferred alone`() = runTest {
        val registry = AgentConfirmationRegistry()
        val deferred = registry.begin("id-1")
        assertFalse(registry.clearIf("other"))
        assertTrue(registry.isPending("id-1"))
        assertTrue(registry.clearIf("id-1"))
        assertFalse(registry.isPending("id-1"))
        // clearIf does not complete the deferred; the requester still owns it.
        assertFalse(deferred.isCompleted)
        assertTrue(deferred.complete(true))
        assertTrue(deferred.await())
    }

    @Test
    fun `resolve after clearIf is a no-op`() = runTest {
        val registry = AgentConfirmationRegistry()
        val deferred = registry.begin("id-1")
        assertTrue(registry.clearIf("id-1"))
        assertFalse(registry.resolve("id-1", true))
        // The slot is free, so a newer request can take it.
        val next = registry.begin("id-2")
        assertTrue(registry.resolve("id-2", true))
        assertTrue(next.await())
        assertFalse(deferred.isCompleted)
    }
}