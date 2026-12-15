package com.friday.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalModelLoadGateTest {

    @Test
    fun beginReturnsMonotonicUniqueIdsAndOnlyLatestIsCurrent() {
        val gate = LocalModelLoadGate()
        val first = gate.begin()
        val second = gate.begin()

        assertTrue(second > first)
        assertFalse(gate.isCurrent(first))
        assertTrue(gate.isCurrent(second))
        assertTrue(gate.hasPending())
        assertEquals(second, gate.pendingId())
    }

    @Test
    fun samePathReselectedAfterInvalidationDoesNotReviveStaleRequest() {
        val gate = LocalModelLoadGate()
        // First load of path A starts, a remote selection supersedes it, then
        // the same path A is selected again as a brand new request.
        val stale = gate.begin()
        gate.invalidate()
        val current = gate.begin()

        assertTrue(current > stale)
        assertFalse(gate.isCurrent(stale))
        assertTrue(gate.isCurrent(current))
    }

    @Test
    fun staleCompletionAfterNewerSamePathSuccessIsIgnored() {
        val gate = LocalModelLoadGate()
        val stale = gate.begin()
        gate.invalidate()
        val newer = gate.begin()

        // Newer request succeeds and stops being pending.
        assertTrue(gate.isCurrent(newer))
        gate.clearIfCurrent(newer)
        assertFalse(gate.hasPending())

        // The stale request must never become current again, so it cannot
        // publish success, failure, or a restore over the newer selection.
        assertFalse(gate.isCurrent(stale))
        gate.clearIfCurrent(stale)
        assertFalse(gate.hasPending())
        assertFalse(gate.isCurrent(newer))
    }

    @Test
    fun clearIfCurrentOnlyClearsTheMatchingRequest() {
        val gate = LocalModelLoadGate()
        val first = gate.begin()
        val second = gate.begin()

        gate.clearIfCurrent(first)
        assertTrue(gate.hasPending())
        assertTrue(gate.isCurrent(second))

        gate.clearIfCurrent(second)
        assertFalse(gate.hasPending())
        assertFalse(gate.isCurrent(second))
    }

    @Test
    fun invalidateSupersedesPendingAndLaterBeginIsNewer() {
        val gate = LocalModelLoadGate()
        val pending = gate.begin()
        val superseding = gate.invalidate()

        assertTrue(superseding > pending)
        assertEquals(superseding, gate.currentGeneration())
        assertFalse(gate.isCurrent(pending))
        assertFalse(gate.hasPending())

        val next = gate.begin()
        assertTrue(next > superseding)
        assertTrue(gate.isCurrent(next))
        assertFalse(gate.isCurrent(pending))
    }

    @Test
    fun zeroIdIsNeverCurrent() {
        val gate = LocalModelLoadGate()
        assertFalse(gate.isCurrent(0L))
        gate.begin()
        assertFalse(gate.isCurrent(0L))
    }

    @Test
    fun startupRequestSupersededByNewerPickerSelectionCannotPublish() {
        val gate = LocalModelLoadGate()
        // Startup bootstrap begins a gated request before preparing bundled
        // models, then a picker selection for model B supersedes it.
        val startup = gate.begin()
        gate.invalidate()
        val picker = gate.begin()

        assertFalse(gate.isCurrent(startup))
        assertTrue(gate.isCurrent(picker))
        // A stale startup completion must not clear or revive over B.
        gate.clearIfCurrent(startup)
        assertTrue(gate.isCurrent(picker))
        assertTrue(gate.hasPending())
    }

    @Test
    fun remoteSupersessionInvalidatesStartupRequest() {
        val gate = LocalModelLoadGate()
        val startup = gate.begin()

        gate.invalidate()

        assertFalse(gate.isCurrent(startup))
        assertFalse(gate.hasPending())
    }

    @Test
    fun unloadPendingBlocksLocalSendLikeALoad() {
        // Unload begins a gate request and publishes a loading status, so
        // both pending signals block a local send while it runs.
        assertTrue(
            shouldBlockLocalSend(
                inferenceMode = InferenceMode.LOCAL,
                hasPendingLoad = true,
                pendingPath = null,
                modelIsLoading = true
            )
        )
    }

    @Test
    fun localLoadRefusalMessageCoversGeneratingAndMemoryBusy() {
        assertEquals(
            LOCAL_LOAD_BLOCKED_GENERATING_MESSAGE,
            localLoadRefusalMessage(isGenerating = true, isMemoryBusy = false)
        )
        assertEquals(
            LOCAL_LOAD_BLOCKED_MEMORY_MESSAGE,
            localLoadRefusalMessage(isGenerating = false, isMemoryBusy = true)
        )
        // Generating takes precedence when both are somehow active.
        assertEquals(
            LOCAL_LOAD_BLOCKED_GENERATING_MESSAGE,
            localLoadRefusalMessage(isGenerating = true, isMemoryBusy = true)
        )
        assertEquals(null, localLoadRefusalMessage(isGenerating = false, isMemoryBusy = false))
    }

    @Test
    fun localSendBlockedWhileLoadPendingByAnySignal() {
        assertTrue(
            shouldBlockLocalSend(
                inferenceMode = InferenceMode.LOCAL,
                hasPendingLoad = true,
                pendingPath = null,
                modelIsLoading = false
            )
        )
        assertTrue(
            shouldBlockLocalSend(
                inferenceMode = InferenceMode.LOCAL,
                hasPendingLoad = false,
                pendingPath = "/models/a.litertlm",
                modelIsLoading = false
            )
        )
        assertTrue(
            shouldBlockLocalSend(
                inferenceMode = InferenceMode.LOCAL,
                hasPendingLoad = false,
                pendingPath = null,
                modelIsLoading = true
            )
        )
    }

    @Test
    fun localSendAllowedWhenReadyAndRemoteSendNeverBlockedByLocalLoad() {
        assertFalse(
            shouldBlockLocalSend(
                inferenceMode = InferenceMode.LOCAL,
                hasPendingLoad = false,
                pendingPath = null,
                modelIsLoading = false
            )
        )
        assertFalse(
            shouldBlockLocalSend(
                inferenceMode = InferenceMode.REMOTE_API,
                hasPendingLoad = true,
                pendingPath = "/models/a.litertlm",
                modelIsLoading = true
            )
        )
    }
}
