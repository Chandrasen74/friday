package com.friday.assistant.ai

import com.friday.assistant.ai.LiteRtLmService.BundledCopyProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class LiteRtLmServiceTest {

    @JvmField
    @Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun needsBundledCopy_missingFile_returnsTrue() {
        val outFile = File(tempFolder.root, "missing.litertlm")
        assertTrue(LiteRtLmService.needsBundledCopy(outFile, 100L))
        assertTrue(LiteRtLmService.needsBundledCopy(outFile, null))
    }

    @Test
    fun needsBundledCopy_emptyFile_returnsTrue() {
        val outFile = tempFolder.newFile("empty.litertlm")
        assertEquals(0L, outFile.length())
        assertTrue(LiteRtLmService.needsBundledCopy(outFile, 100L))
    }

    @Test
    fun needsBundledCopy_sizeMismatch_returnsTrue() {
        val outFile = tempFolder.newFile("model-size-mismatch.litertlm")
        outFile.writeBytes(ByteArray(50))
        assertTrue(LiteRtLmService.needsBundledCopy(outFile, 100L))
    }

    @Test
    fun needsBundledCopy_sizeMatch_returnsFalse() {
        val outFile = tempFolder.newFile("model-size-match.litertlm")
        outFile.writeBytes(ByteArray(100))
        assertFalse(LiteRtLmService.needsBundledCopy(outFile, 100L))
    }

    @Test
    fun needsBundledCopy_unknownExpectedStillRequiresExistingNonEmptyFile() {
        val outFile = tempFolder.newFile("model.litertlm")
        outFile.writeBytes(ByteArray(100))
        assertFalse(LiteRtLmService.needsBundledCopy(outFile, null))
    }

    @Test
    fun shouldReportCopyProgress_initialAndThresholdAndEnd() {
        val bufferSize = 8192
        assertFalse(LiteRtLmService.shouldReportCopyProgress(0L, 0L, 100, bufferSize))
        assertTrue(LiteRtLmService.shouldReportCopyProgress(4L * 1024L * 1024L, 0L, 8192, bufferSize))
        assertFalse(LiteRtLmService.shouldReportCopyProgress(1024L, 0L, 8192, bufferSize))
        assertTrue(LiteRtLmService.shouldReportCopyProgress(1024L, 0L, 100, bufferSize))
    }

    @Test
    fun copyProgressFraction_handlesZeroUnknownAndBounds() {
        assertNull(LiteRtLmService.copyProgressFraction(100L, null))
        assertNull(LiteRtLmService.copyProgressFraction(100L, 0L))
        assertEquals(0.5f, LiteRtLmService.copyProgressFraction(50L, 100L) ?: -1f, 0.0001f)
        assertEquals(1f, LiteRtLmService.copyProgressFraction(200L, 100L) ?: -1f, 0.0001f)
        assertEquals(0f, LiteRtLmService.copyProgressFraction(0L, 100L) ?: -1f, 0.0001f)
    }

    @Test
    fun formatCopiedBytes_showsTotalWhenKnown() {
        val formatted = LiteRtLmService.formatCopiedBytes(50L * 1024L * 1024L, 100L * 1024L * 1024L)
        assertTrue(formatted.contains("50"))
        assertTrue(formatted.contains("100"))
        assertTrue(formatted.contains("MB"))
    }

    @Test
    fun formatCopiedBytes_showsOnlyCopiedWhenUnknown() {
        val formatted = LiteRtLmService.formatCopiedBytes(10L * 1024L * 1024L, null)
        assertTrue(formatted.contains("10"))
        assertTrue(formatted.contains("copied"))
    }

    @Test
    fun nativeGenerationLifecycle_cancelBeforeTerminal_defersConversationClose() {
        var cancellationRequested = false
        var conversationClosed = false
        val lifecycle = NativeGenerationLifecycle(
            cancelNativeGeneration = { cancellationRequested = true },
            closeNativeConversation = { conversationClosed = true }
        )

        lifecycle.cancel()
        assertTrue(cancellationRequested)
        assertFalse(conversationClosed)

        lifecycle.terminate()
        assertTrue(conversationClosed)
    }

    @Test
    fun nativeGenerationLifecycle_terminalBeforeCancel_closesWithoutCancellation() {
        var cancellationRequested = false
        var conversationClosed = false
        val lifecycle = NativeGenerationLifecycle(
            cancelNativeGeneration = { cancellationRequested = true },
            closeNativeConversation = { conversationClosed = true }
        )

        lifecycle.terminate()
        lifecycle.cancel()

        assertFalse(cancellationRequested)
        assertTrue(conversationClosed)
    }

    @Test
    fun isCurrentLoadIntent_onlyLatestClaimedIntentIsCurrent() {
        // Load A claims intent 1 and starts blocking initialize. A newer
        // intent (load B, unload, or a ViewModel supersession) claims 2.
        // When A finally finishes initializing, intent 1 is stale and its
        // engine must be discarded instead of assigned.
        assertFalse(LiteRtLmService.isCurrentLoadIntent(2L, 1L))
        assertTrue(LiteRtLmService.isCurrentLoadIntent(2L, 2L))
        assertFalse(LiteRtLmService.isCurrentLoadIntent(3L, 2L))
    }

    @Test
    fun isCurrentLoadIntent_zeroRequestIsNeverCurrent() {
        assertFalse(LiteRtLmService.isCurrentLoadIntent(0L, 0L))
        assertFalse(LiteRtLmService.isCurrentLoadIntent(1L, 0L))
    }

    @Test
    fun loadIntentGate_claimAndInvalidate_supersedeEarlierIntents() {
        val gate = LoadIntentGate()
        val first = gate.claim()
        val second = gate.claim()
        assertEquals(first + 1, second)

        // Invalidating after the claim makes that intent stale: the
        // assignment must not run.
        gate.invalidate()
        var assigned = false
        assertFalse(gate.assignIfCurrent(second) { assigned = true })
        assertFalse(assigned)

        val third = gate.claim()
        assertTrue(gate.assignIfCurrent(third) { assigned = true })
        assertTrue(assigned)
    }

    @Test
    fun loadIntentGate_zeroIntent_neverAssigns() {
        val gate = LoadIntentGate()
        var assigned = false
        assertFalse(gate.assignIfCurrent(0L) { assigned = true })
        assertFalse(assigned)
        assertFalse(gate.isCurrent(0L))
    }

    @Test
    fun loadIntentGate_isCurrent_staleLoadAfterMutexOvertakingSkipsClose() {
        // Load A claims intent 1 and is delayed before acquiring the
        // service mutex. Load B claims intent 2, acquires the mutex first,
        // and assigns its engine. When A finally acquires the mutex, its
        // post-mutex recheck (the gate predicate loadModel runs before
        // closeInternal) must fail, so A neither closes B nor creates an
        // engine. The sequential order stands in for mutex acquisition
        // order; a direct service test needs a Context and the native
        // Engine, which this plain JUnit harness lacks.
        val gate = LoadIntentGate()
        val staleLoad = gate.claim()
        val newerLoad = gate.claim()

        var assignedEngine: String? = null
        val closedEngines = mutableListOf<String>()

        assertTrue(gate.isCurrent(newerLoad))
        assertTrue(gate.assignIfCurrent(newerLoad) { assignedEngine = "B" })

        if (gate.isCurrent(staleLoad)) {
            closedEngines.add(assignedEngine.orEmpty())
            assignedEngine = null
        }
        assertEquals("B", assignedEngine)
        assertTrue(closedEngines.isEmpty())
    }

    @Test
    fun loadIntentGate_isCurrent_staleUnloadAfterMutexOvertakingSkipsClose() {
        // Same overtaking shape for unload: an unload claims intent 1 and
        // waits, a newer load claims intent 2, loads, and releases the
        // mutex. The unload post-mutex recheck (the predicate unload runs
        // before closeInternal) must fail, so it is a no-op and the newer
        // engine stays assigned. A still-current unload does close it.
        val gate = LoadIntentGate()
        val staleUnload = gate.claim()
        val newerLoad = gate.claim()

        var assignedEngine: String? = null
        val closedEngines = mutableListOf<String>()

        assertTrue(gate.assignIfCurrent(newerLoad) { assignedEngine = "B" })

        if (gate.isCurrent(staleUnload)) {
            closedEngines.add(assignedEngine.orEmpty())
            assignedEngine = null
        }
        assertEquals("B", assignedEngine)
        assertTrue(closedEngines.isEmpty())

        val currentUnload = gate.claim()
        assertTrue(gate.isCurrent(currentUnload))
        if (gate.isCurrent(currentUnload)) {
            closedEngines.add(assignedEngine.orEmpty())
            assignedEngine = null
        }
        assertNull(assignedEngine)
        assertEquals(listOf("B"), closedEngines)
    }

    @Test
    fun loadIntentGate_invalidateWaitsForInProgressAssign() {
        // The currency check and the assignment run inside the gate lock,
        // so an invalidate issued mid-assignment cannot slip between them:
        // it linearizes after the assignment instead of being lost or
        // racing the engine assignment.
        val gate = LoadIntentGate()
        val intent = gate.claim()
        val assignEntered = CountDownLatch(1)
        val releaseAssign = CountDownLatch(1)
        val invalidateCompleted = CountDownLatch(1)
        var assignRan = false
        var assignResult = false

        val assignThread = Thread {
            assignResult = gate.assignIfCurrent(intent) {
                assignEntered.countDown()
                releaseAssign.await(10, TimeUnit.SECONDS)
                assignRan = true
            }
        }.apply {
            isDaemon = true
            start()
        }
        assertTrue(assignEntered.await(5, TimeUnit.SECONDS))

        val invalidateThread = Thread {
            gate.invalidate()
            invalidateCompleted.countDown()
        }.apply {
            isDaemon = true
            start()
        }
        assertFalse(invalidateCompleted.await(300, TimeUnit.MILLISECONDS))

        releaseAssign.countDown()
        assignThread.join(5000)
        invalidateThread.join(5000)
        assertFalse(assignThread.isAlive)
        assertFalse(invalidateThread.isAlive)
        assertTrue(assignRan)
        assertTrue(assignResult)
        // The invalidation landed after the assignment, so the intent is
        // stale from here on.
        assertFalse(LiteRtLmService.isCurrentLoadIntent(gate.current(), intent))
    }

    @Test
    fun loadBlockedByActiveGeneration_reservedGenerationBlocksLoad() {
        // generateReply reserves its slot under the service mutex before
        // releasing it, so a load that then acquires the mutex observes
        // the reservation and must fail without closing the engine.
        assertFalse(LiteRtLmService.loadBlockedByActiveGeneration(0))
        assertTrue(LiteRtLmService.loadBlockedByActiveGeneration(1))
        assertTrue(LiteRtLmService.loadBlockedByActiveGeneration(2))
    }

    @Test
    fun sanitizedInferenceFailureDoesNotExposeInjectedThrowableMessage() {
        val sentinel = "FRIDAY_LOCAL_FAILURE_SENTINEL"
        val failure = LiteRtLmService.sanitizedInferenceFailure(
            IllegalStateException(sentinel)
        )

        assertEquals("Local model inference failed.", failure.message)
        assertFalse(failure.message.orEmpty().contains(sentinel))
        assertNull(failure.cause)
    }

    @Test
    fun staleTmpCleanup_simulatedOnFailure() {
        val outDir = tempFolder.newFolder("models")
        val tmp = File(outDir, "model.litertlm.tmp")
        tmp.writeBytes(ByteArray(10))
        assertTrue(tmp.exists())
        runCatching { tmp.delete() }
        assertFalse(tmp.exists())
    }

    @Test
    fun atomicMoveFallback_writesFileCorrectly() {
        val outDir = tempFolder.newFolder("out")
        val tmp = File(outDir, "tmpfile.bin")
        val target = File(outDir, "target.bin")
        tmp.writeBytes(byteArrayOf(1, 2, 3, 4))
        if (target.exists()) target.delete()
        assertTrue(!target.exists())
        val moved = tmp.renameTo(target)
        assertTrue(moved)
        assertFalse(tmp.exists())
        assertTrue(target.exists())
        assertEquals(4, target.length())
    }
}
