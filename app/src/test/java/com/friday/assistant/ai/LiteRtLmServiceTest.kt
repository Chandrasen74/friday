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
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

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
    fun bundledCopyProgress_defaultsOverallFieldsForExistingCallers() {
        val progress = BundledCopyProgress("model.litertlm", 1, 2, 10L, 100L)
        assertEquals(0L, progress.overallBytesCopied)
        assertNull(progress.overallBytesTotal)
        val withOverall = progress.copy(overallBytesCopied = 25L, overallBytesTotal = 300L)
        assertEquals(25L, withOverall.overallBytesCopied)
        assertEquals(300L, withOverall.overallBytesTotal)
    }

    @Test
    fun overallCopyTotal_allKnown_sumsPendingExpectedBytes() {
        assertEquals(300L, LiteRtLmService.overallCopyTotal(listOf(100L, 200L)))
        assertEquals(0L, LiteRtLmService.overallCopyTotal(listOf(0L)))
    }

    @Test
    fun overallCopyTotal_unknownOrEmpty_returnsNull() {
        assertNull(LiteRtLmService.overallCopyTotal(emptyList()))
        assertNull(LiteRtLmService.overallCopyTotal(listOf(100L, null)))
        assertNull(LiteRtLmService.overallCopyTotal(listOf(100L, -1L)))
    }

    @Test
    fun overallCopiedBytes_accumulatesCompletedAndCurrent() {
        assertEquals(150L, LiteRtLmService.overallCopiedBytes(100L, 50L))
        assertEquals(0L, LiteRtLmService.overallCopiedBytes(0L, 0L))
        assertEquals(0L, LiteRtLmService.overallCopiedBytes(-5L, -5L))
    }

    @Test
    fun overallProgressFraction_reusesCopyProgressFraction() {
        val total = LiteRtLmService.overallCopyTotal(listOf(100L, 300L))
        val copied = LiteRtLmService.overallCopiedBytes(100L, 100L)
        assertEquals(0.5f, LiteRtLmService.copyProgressFraction(copied, total) ?: -1f, 0.0001f)
        assertNull(
            LiteRtLmService.copyProgressFraction(
                100L,
                LiteRtLmService.overallCopyTotal(listOf(100L, null))
            )
        )
    }

    @Test
    fun bundledCopyErrorMessage_returnsSafePreparationMessage() {
        val failure = BundledModelPreparationException(
            "Not enough storage to prepare bundled models. Need about 10 MB free, but only 5 MB available."
        )
        assertEquals(failure.message, LiteRtLmService.bundledCopyErrorMessage(failure))
    }

    @Test
    fun bundledCopyErrorMessage_unknownExceptionFallsBackToGeneric() {
        val sentinel = "FRIDAY_RAW_EXCEPTION_SENTINEL"
        val failure = LiteRtLmService.bundledCopyErrorMessage(IllegalStateException(sentinel))
        assertEquals("Failed to prepare bundled models", failure)
        assertFalse(failure.contains(sentinel))
        assertEquals(
            "Failed to prepare bundled models",
            LiteRtLmService.bundledCopyErrorMessage(BundledModelPreparationException(" "))
        )
    }

    @Test
    fun bundledCopyStatusMessage_shortStatusForStorageAndGenericFallback() {
        val storage = BundledStoragePreparationException(
            "Not enough storage to prepare bundled models. Need about 10 MB free, but only 5 MB available."
        )
        assertEquals("Not enough storage for bundled models", LiteRtLmService.bundledCopyStatusMessage(storage))
        val copyFailure = BundledModelPreparationException(
            "Bundled model copy incomplete for model.litertlm: expected 10 bytes but copied 5 bytes"
        )
        assertEquals("Failed to prepare bundled models", LiteRtLmService.bundledCopyStatusMessage(copyFailure))
        // The storage pill must not depend on message text: a non-storage
        // failure whose text starts the same way stays generic.
        val sameTextWrongType = BundledModelPreparationException(
            "Not enough storage to prepare bundled models. Need about 10 MB free, but only 5 MB available."
        )
        assertEquals("Failed to prepare bundled models", LiteRtLmService.bundledCopyStatusMessage(sameTextWrongType))
        assertEquals(
            "Failed to prepare bundled models",
            LiteRtLmService.bundledCopyStatusMessage(RuntimeException("raw secret"))
        )
    }

    @Test
    fun bundledStorageRequiredBytes_usesKnownPendingBytesPlusMargin() {
        assertEquals(0L, LiteRtLmService.bundledStorageRequiredBytes(emptyList(), marginBytes = 100L))
        // Unknown or zero sizes keep only the safety margin.
        assertEquals(100L, LiteRtLmService.bundledStorageRequiredBytes(listOf(null, 0L), marginBytes = 100L))
        assertEquals(600L, LiteRtLmService.bundledStorageRequiredBytes(listOf(200L, null, 300L), marginBytes = 100L))
        assertEquals(
            200L + 64L * 1024L * 1024L,
            LiteRtLmService.bundledStorageRequiredBytes(listOf(100L, 100L))
        )
    }

    @Test
    fun ensureBundledStorageReady_cleansStaleFilesBeforeMeasuringSpace() {
        val outDir = tempFolder.newFolder("models-storage-order")
        val outFile = File(outDir, "model.litertlm").apply { writeBytes(ByteArray(50)) }
        val tmp = LiteRtLmService.staleBundledTmpFile(outDir, "model.litertlm").apply {
            writeBytes(ByteArray(10))
        }
        var measuredDir: File? = null
        var filesSeenAtMeasure: Set<String> = emptySet()
        var availableCalls = 0
        val required = LiteRtLmService.ensureBundledStorageReady(
            outDir = outDir,
            pendingExpected = listOf("model.litertlm" to 100L),
            marginBytes = 100L,
            availableBytes = { dir ->
                availableCalls++
                measuredDir = dir
                filesSeenAtMeasure = dir.list()?.toSet().orEmpty()
                1000L
            }
        )
        assertEquals(200L, required)
        assertEquals(1, availableCalls)
        assertEquals(outDir.absolutePath, measuredDir?.absolutePath)
        assertFalse(filesSeenAtMeasure.contains("model.litertlm.tmp"))
        assertFalse(filesSeenAtMeasure.contains("model.litertlm"))
        assertFalse(tmp.exists())
        assertFalse(outFile.exists())
    }

    @Test
    fun ensureBundledStorageReady_insufficientSpaceThrowsSafeStorageMessage() {
        val outDir = tempFolder.newFolder("models-storage-insufficient")
        var thrown: BundledModelPreparationException? = null
        try {
            LiteRtLmService.ensureBundledStorageReady(
                outDir = outDir,
                pendingExpected = listOf("model.litertlm" to 10L * 1024L * 1024L),
                marginBytes = 2L * 1024L * 1024L,
                availableBytes = { 5L * 1024L * 1024L }
            )
        } catch (e: BundledModelPreparationException) {
            thrown = e
        }
        assertNotNull(thrown)
        assertEquals(
            "Not enough storage to prepare bundled models. Need about 12 MB free, but only 5 MB available.",
            thrown?.message
        )
    }

    @Test
    fun ensureBundledStorageReady_enoughSpaceDoesNotThrow() {
        val outDir = tempFolder.newFolder("models-storage-ok")
        val required = LiteRtLmService.ensureBundledStorageReady(
            outDir = outDir,
            pendingExpected = listOf("model.litertlm" to 100L),
            marginBytes = 100L,
            availableBytes = { 200L }
        )
        assertEquals(200L, required)
    }

    @Test
    fun ensureBundledStorageReady_unknownSizeStillChecksMargin() {
        val outDir = tempFolder.newFolder("models-storage-unknown")
        var spaceChecks = 0
        val required = LiteRtLmService.ensureBundledStorageReady(
            outDir = outDir,
            pendingExpected = listOf("model.litertlm" to null),
            marginBytes = 100L,
            availableBytes = {
                spaceChecks++
                100L
            }
        )
        assertEquals(100L, required)
        assertEquals(1, spaceChecks)
    }

    @Test
    fun ensureBundledStorageReady_unknownSizeBelowMarginThrowsStorageFailure() {
        val outDir = tempFolder.newFolder("models-storage-unknown-low")
        val margin = 10L * 1024L * 1024L
        var thrown: BundledModelPreparationException? = null
        try {
            LiteRtLmService.ensureBundledStorageReady(
                outDir = outDir,
                pendingExpected = listOf("model.litertlm" to null),
                marginBytes = margin,
                availableBytes = { 5L * 1024L * 1024L }
            )
        } catch (e: BundledModelPreparationException) {
            thrown = e
        }
        assertNotNull(thrown)
        assertTrue(thrown is BundledStoragePreparationException)
        assertEquals(
            "Not enough storage to prepare bundled models. Need about 10 MB free, but only 5 MB available.",
            thrown?.message
        )
        assertEquals(
            "Not enough storage for bundled models",
            LiteRtLmService.bundledCopyStatusMessage(thrown ?: RuntimeException())
        )
    }

    @Test
    fun staleTmpCleanup_completeFinalFileDropsTmpAndKeepsModel() {
        val outDir = tempFolder.newFolder("models-complete")
        val outFile = File(outDir, "model.litertlm").apply { writeBytes(ByteArray(100)) }
        val tmp = LiteRtLmService.staleBundledTmpFile(outDir, "model.litertlm").apply {
            writeBytes(ByteArray(10))
        }
        assertFalse(LiteRtLmService.needsBundledCopy(outFile, 100L))
        LiteRtLmService.cleanupStaleBundledTmp(outDir, "model.litertlm")
        assertFalse(tmp.exists())
        assertTrue(outFile.exists())
        assertEquals(100L, outFile.length())
    }

    @Test
    fun staleTmpCleanup_unknownExpectedSizeCompleteFileDropsTmp() {
        val outDir = tempFolder.newFolder("models-unknown-complete")
        val outFile = File(outDir, "model.litertlm").apply { writeBytes(ByteArray(50)) }
        val tmp = LiteRtLmService.staleBundledTmpFile(outDir, "model.litertlm").apply {
            writeBytes(ByteArray(5))
        }
        assertFalse(LiteRtLmService.needsBundledCopy(outFile, null))
        LiteRtLmService.cleanupStaleBundledTmp(outDir, "model.litertlm")
        assertFalse(tmp.exists())
        assertTrue(outFile.exists())
    }

    @Test
    fun prepareBundledTargetForCopy_sizeMismatch_removesStaleTmpAndIncompleteTarget() {
        val outDir = tempFolder.newFolder("models-mismatch")
        val outFile = File(outDir, "model.litertlm").apply { writeBytes(ByteArray(50)) }
        val tmp = LiteRtLmService.staleBundledTmpFile(outDir, "model.litertlm").apply {
            writeBytes(ByteArray(10))
        }
        val prepared = LiteRtLmService.prepareBundledTargetForCopy(outDir, "model.litertlm", 100L)
        assertEquals(outFile.absolutePath, prepared.absolutePath)
        assertFalse(tmp.exists())
        assertFalse(outFile.exists())
        assertTrue(LiteRtLmService.needsBundledCopy(prepared, 100L))
    }

    @Test
    fun prepareBundledTargetForCopy_unknownExpected_removesEmptyTargetAndStaleTmp() {
        val outDir = tempFolder.newFolder("models-empty")
        val outFile = File(outDir, "model.litertlm").apply { writeBytes(ByteArray(0)) }
        val tmp = LiteRtLmService.staleBundledTmpFile(outDir, "model.litertlm").apply {
            writeBytes(ByteArray(10))
        }
        val prepared = LiteRtLmService.prepareBundledTargetForCopy(outDir, "model.litertlm", null)
        assertFalse(tmp.exists())
        assertFalse(outFile.exists())
        assertEquals(outFile.absolutePath, prepared.absolutePath)
    }

    @Test
    fun prepareBundledTargetForCopy_completeTarget_keepsTargetAndOnlyDropsTmp() {
        val outDir = tempFolder.newFolder("models-ready")
        val outFile = File(outDir, "model.litertlm").apply { writeBytes(ByteArray(100)) }
        val tmp = LiteRtLmService.staleBundledTmpFile(outDir, "model.litertlm").apply {
            writeBytes(ByteArray(10))
        }
        val prepared = LiteRtLmService.prepareBundledTargetForCopy(outDir, "model.litertlm", 100L)
        assertFalse(tmp.exists())
        assertTrue(outFile.exists())
        assertEquals(100L, outFile.length())
        assertEquals(outFile.absolutePath, prepared.absolutePath)
    }

    @Test
    fun prepareBundledTargetForCopy_unknownExpected_keepsNonEmptyTargetAndDropsTmp() {
        val outDir = tempFolder.newFolder("models-unknown-kept")
        val outFile = File(outDir, "model.litertlm").apply { writeBytes(ByteArray(50)) }
        val tmp = LiteRtLmService.staleBundledTmpFile(outDir, "model.litertlm").apply {
            writeBytes(ByteArray(10))
        }
        val prepared = LiteRtLmService.prepareBundledTargetForCopy(outDir, "model.litertlm", null)
        assertFalse(tmp.exists())
        assertTrue(outFile.exists())
        assertEquals(50L, outFile.length())
        assertEquals(outFile.absolutePath, prepared.absolutePath)
    }

    @Test
    fun prepareBundledTargetForCopy_missingTarget_removesStaleTmp() {
        val outDir = tempFolder.newFolder("models-missing")
        val tmp = LiteRtLmService.staleBundledTmpFile(outDir, "model.litertlm").apply {
            writeBytes(ByteArray(10))
        }
        val prepared = LiteRtLmService.prepareBundledTargetForCopy(outDir, "model.litertlm", 100L)
        assertFalse(tmp.exists())
        assertFalse(prepared.exists())
        assertTrue(LiteRtLmService.needsBundledCopy(prepared, 100L))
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

    @Test
    fun copyPendingBundledAssets_reportsProgressAcrossFiles() {
        val outDir = tempFolder.newFolder("models-copy-progress")
        val progress = mutableListOf<BundledCopyProgress>()
        LiteRtLmService.copyPendingBundledAssets(
            outDir = outDir,
            pending = listOf("alpha.litertlm" to 4L, "beta.litertlm" to 6L),
            openSource = { name ->
                ByteArrayInputStream(if (name == "alpha.litertlm") byteArrayOf(1, 2, 3, 4) else byteArrayOf(5, 6, 7, 8, 9, 10))
            },
            onProgress = progress::add
        )

        // Both files exist and are complete.
        assertTrue(File(outDir, "alpha.litertlm").exists())
        assertTrue(File(outDir, "beta.litertlm").exists())
        assertEquals(4L, File(outDir, "alpha.litertlm").length())
        assertEquals(6L, File(outDir, "beta.litertlm").length())

        // File indices / counts are right.
        progress.forEach { p ->
            assertEquals(2, p.fileCount)
            assert(p.fileIndex in 1..2)
        }
        assertEquals(1, progress.first { it.fileName == "alpha.litertlm" }.fileIndex)
        assertEquals(2, progress.first { it.fileName == "beta.litertlm" }.fileIndex)

        // Overall bytes copied is monotonic and ends at 100%.
        val overall = progress.map { it.overallBytesCopied }
        assertEquals(overall, overall.sorted())
        val last = progress.last()
        assertEquals(10L, last.overallBytesTotal)
        assertEquals(10L, last.overallBytesCopied)
        assertEquals(2, last.fileIndex)
    }

    @Test
    fun copyPendingBundledAssets_cancellationDeletesTmpAndRethrows() {
        val outDir = tempFolder.newFolder("models-copy-cancel")
        val tmp = LiteRtLmService.staleBundledTmpFile(outDir, "model.litertlm")
        var thrown: CancellationException? = null
        try {
            LiteRtLmService.copyPendingBundledAssets(
                outDir = outDir,
                pending = listOf("model.litertlm" to 100L),
                openSource = { cancellingStream() }
            )
        } catch (e: CancellationException) {
            thrown = e
        }
        assertNotNull(thrown)
        assertFalse(tmp.exists())
        assertFalse(File(outDir, "model.litertlm").exists())
    }

    @Test
    fun copyPendingBundledAssets_ioFailureDeletesTmpAndWraps() {
        val outDir = tempFolder.newFolder("models-copy-iofail")
        val tmp = LiteRtLmService.staleBundledTmpFile(outDir, "model.litertlm")
        var thrown: BundledModelPreparationException? = null
        try {
            LiteRtLmService.copyPendingBundledAssets(
                outDir = outDir,
                pending = listOf("model.litertlm" to 100L),
                openSource = { failingStream() }
            )
        } catch (e: BundledModelPreparationException) {
            thrown = e
        }
        assertNotNull(thrown)
        assertTrue(thrown!!.message.orEmpty().contains("model.litertlm"))
        assertFalse(tmp.exists())
        assertFalse(File(outDir, "model.litertlm").exists())
    }

    @Test
    fun copyPendingBundledAssets_unknownSizeCopiesAndReportsBytesCopied() {
        val outDir = tempFolder.newFolder("models-copy-unknown")
        val content = byteArrayOf(1, 2, 3, 4, 5)
        val progress = mutableListOf<BundledCopyProgress>()
        LiteRtLmService.copyPendingBundledAssets(
            outDir = outDir,
            pending = listOf("model.litertlm" to null),
            openSource = { ByteArrayInputStream(content) },
            onProgress = progress::add
        )

        val outFile = File(outDir, "model.litertlm")
        assertTrue(outFile.exists())
        assertEquals(content.toList(), outFile.readBytes().toList())

        // Last progress event reports the copied bytes as the total (unknown size).
        val reported = progress.lastOrNull()
        assertNotNull(reported)
        assertEquals(5L, reported!!.bytesCopied)
        assertEquals(5L, reported!!.bytesTotal)
        assertEquals(1, reported!!.fileIndex)
        assertEquals(1, reported!!.fileCount)
    }

    private fun cancellingStream(): InputStream = object : InputStream() {
        override fun read(buffer: ByteArray): Int = throw CancellationException("cancelled")
        override fun read(): Int = throw CancellationException("cancelled")
    }

    private fun failingStream(): InputStream = object : InputStream() {
        override fun read(buffer: ByteArray): Int = throw IOException("disk error")
        override fun read(): Int = throw IOException("disk error")
    }
}
