package com.friday.assistant.ai

import android.content.Context
import android.util.Log
import com.friday.assistant.data.IncognitoPolicy
import com.friday.assistant.data.MemoryContext
import com.friday.assistant.data.ModelStatus
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicInteger

/**
 * Failure while preparing bundled model assets for first launch. Messages are
 * built from safe values only (sizes, asset names, exception type names) so
 * they can be surfaced to the UI without exposing raw exception internals.
 */
internal open class BundledModelPreparationException(message: String) : IOException(message)

/**
 * Insufficient free space to prepare bundled models. A distinct subtype so the
 * UI can show the short storage status without matching message text.
 */
internal class BundledStoragePreparationException(message: String) :
    BundledModelPreparationException(message)

/**
 * Serializes local-load intent claims, invalidations, and the currency
 * check plus engine assignment at the end of a load behind one lock.
 * [assignIfCurrent] runs its check and [assign] atomically with respect to
 * [claim] and [invalidate], so an invalidation cannot land between the
 * check and the assignment. Callers close a discarded engine outside the
 * lock: once the decision is made the load is stale for good, because the
 * generation only increases.
 */
internal class LoadIntentGate {
    private val lock = Any()
    private var generation = 0L

    fun claim(): Long = synchronized(lock) { ++generation }

    fun invalidate() {
        synchronized(lock) { ++generation }
    }

    fun current(): Long = synchronized(lock) { generation }

    // Brief gate-only recheck for callers that already hold the service
    // mutex: a request superseded while it waited for the mutex fails this
    // check before it can close or replace a newer request's engine.
    fun isCurrent(requestIntent: Long): Boolean =
        synchronized(lock) { LiteRtLmService.isCurrentLoadIntent(generation, requestIntent) }

    fun assignIfCurrent(requestIntent: Long, assign: () -> Unit): Boolean =
        synchronized(lock) {
            if (LiteRtLmService.isCurrentLoadIntent(generation, requestIntent)) {
                assign()
                true
            } else {
                false
            }
        }
}

class LiteRtLmService(private val appContext: Context) {
    private val mutex = Mutex()
    private var engine: Engine? = null
    private var loadedPath: String? = null
    private val activeGenerations = AtomicInteger(0)

    // Latest local-load intent known to the service. Engine.initialize()
    // blocks and cannot be cancelled, so a superseded load may only finish
    // initializing after the UI has already moved on (remote mode, a newer
    // load, or unload). Each load and unload claims a new intent before
    // waiting for the mutex, and the ViewModel bumps the intent when it
    // supersedes a pending load. A load may assign its new engine only
    // while its intent is still the latest one; otherwise the initialized
    // engine is closed and discarded instead of assigned. Claims,
    // invalidations, the currency check, and the assignment all go through
    // loadIntentGate, so the check and assignment are atomic with respect
    // to invalidation (lock order here is mutex, then gate; the gate lock
    // is never held while taking the mutex). A load or unload must also
    // recheck its intent after acquiring the mutex and before closing the
    // assigned engine, because a newer request may have claimed, loaded,
    // and released the mutex while this request was still waiting for it.
    private val loadIntentGate = LoadIntentGate()

    private fun claimLoadIntent(): Long = loadIntentGate.claim()

    internal fun invalidatePendingLoad() {
        loadIntentGate.invalidate()
    }

    suspend fun loadModel(modelPath: String, useGpu: Boolean = false): Result<ModelStatus> {
        val requestIntent = claimLoadIntent()
        return mutex.withLock {
            // Recheck before any destructive step: this request may have
            // been superseded while waiting for the mutex, and the engine
            // now assigned may belong to the newer request. A stale load
            // must neither close that engine nor create its own.
            if (!loadIntentGate.isCurrent(requestIntent)) {
                return@withLock Result.failure<ModelStatus>(
                    IllegalStateException("Local model load superseded.")
                )
            }
            withContext(Dispatchers.IO) {
                if (loadBlockedByActiveGeneration(activeGenerations.get())) {
                    // A generation reserved the engine under the mutex, so
                    // this load must fail without closing the engine in use.
                    return@withContext Result.failure<ModelStatus>(
                        IllegalStateException("Cannot load model while generation is in progress. Stop generation first.")
                    )
                }
                // Tracks the not-yet-assigned engine so a failed
                // initialize() still closes the partially created engine
                // instead of leaking it. Cleared once the engine is
                // assigned to the service or discarded as stale.
                var pendingEngine: Engine? = null
                runCatching {
                    closeInternal()
                    val file = File(modelPath)
                    require(file.exists() && file.isFile) { "Model file not found: $modelPath" }
                    require(file.extension.equals("litertlm", ignoreCase = true)) { "Expected a .litertlm model file." }

                    Log.i("FRIDAY", "MODEL: loading ${file.name} (${file.length() / (1024 * 1024)} MB) gpu=$useGpu")
                    val t0 = System.currentTimeMillis()
                    val config = EngineConfig(
                        modelPath = file.absolutePath,
                        backend = if (useGpu) Backend.GPU() else Backend.CPU(),
                        cacheDir = appContext.cacheDir.absolutePath
                    )
                    val newEngine = Engine(config)
                    pendingEngine = newEngine
                    newEngine.initialize()
                    val assigned = loadIntentGate.assignIfCurrent(requestIntent) {
                        engine = newEngine
                        loadedPath = file.absolutePath
                    }
                    if (!assigned) {
                        pendingEngine = null
                        runCatching { newEngine.close() }
                        throw IllegalStateException("Local model load superseded.")
                    }
                    pendingEngine = null
                    Log.i("FRIDAY", "MODEL: loaded ${file.name} in ${System.currentTimeMillis() - t0} ms")
                    ModelStatus(
                        configuredPath = modelPath,
                        resolvedPath = file.absolutePath,
                        isReady = true,
                        statusText = "Model ready (${file.name})"
                    )
                }.onFailure {
                    Log.w("FRIDAY", "MODEL: load failed: ${safeFailureType(it)}")
                    runCatching { pendingEngine?.close() }
                    pendingEngine = null
                    closeInternal()
                }
            }
        }
    }

    fun generateReply(
        prompt: String,
        history: List<Pair<String, String>> = emptyList(),
        systemPrompt: String = com.friday.assistant.data.PersonaConfig.DEFAULT_PERSONA_PROMPT,
        memories: List<String> = emptyList()
    ): Flow<String> = callbackFlow {
        // Reserve the generation slot inside the same mutex hold that reads
        // the engine. loadModel checks the counter under the mutex, so
        // reserving here closes the gap where a load could pass its check
        // and close the engine before the increment became visible.
        val eng = mutex.withLock {
            val currentEngine = engine
            if (currentEngine != null) {
                activeGenerations.incrementAndGet()
            }
            currentEngine
        } ?: run { close(IllegalStateException("No local model is loaded. Add a .litertlm model in Settings and load it.")); return@callbackFlow }
        var generationCounted = true
        val flowClosed = java.util.concurrent.atomic.AtomicBoolean(false)
        val nativeTerminal = java.util.concurrent.atomic.AtomicBoolean(false)

        fun releaseGenerationSlot() {
            if (generationCounted) {
                generationCounted = false
                activeGenerations.updateAndGet { current -> if (current > 0) current - 1 else 0 }
            }
        }

        fun complete(err: Throwable? = null) {
            if (flowClosed.compareAndSet(false, true)) {
                if (err != null) close(err) else close()
            }
        }

        val systemInstruction = buildString {
            append(systemPrompt.trim().ifBlank { com.friday.assistant.data.PersonaConfig.DEFAULT_PERSONA_PROMPT })
            append(MemoryContext.render(memories))
        }
        val conv = try {
            eng.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(systemInstruction),
                    samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = 0.4)
                )
            )
        } catch (e: Exception) {
            Log.w("FRIDAY", "GEN: conversation failed: ${safeFailureType(e)}")
            releaseGenerationSlot()
            complete(sanitizedInferenceFailure(e))
            return@callbackFlow
        }

        val lifecycle = NativeGenerationLifecycle(
            cancelNativeGeneration = {
                runCatching { conv.cancelProcess() }
                    .onFailure { Log.w("FRIDAY", "GEN: native cancel failed: ${safeFailureType(it)}") }
            },
            closeNativeConversation = {
                runCatching { conv.close() }
                    .onFailure { Log.w("FRIDAY", "GEN: native close failed: ${safeFailureType(it)}") }
            }
        )

        fun finishNativeGeneration() {
            if (nativeTerminal.compareAndSet(false, true)) {
                lifecycle.terminate()
                releaseGenerationSlot()
            }
        }

        val userPrompt = prompt.trim().ifBlank { prompt }

        val buffer = StringBuilder()
        val genStart = System.currentTimeMillis()
        try {
            conv.sendMessageAsync(
                userPrompt,
                object : MessageCallback {
                    override fun onMessage(message: Message) {
                        if (flowClosed.get() || nativeTerminal.get()) return
                        val chunk = message.toString()
                        if (chunk.isNotEmpty()) {
                            buffer.append(chunk)
                            val cleaned = sanitizeLocalOutput(buffer.toString(), streaming = true)
                            if (cleaned.isNotBlank()) trySend(cleaned)
                        }
                    }

                    override fun onDone() {
                        if (nativeTerminal.get()) return
                        val text = sanitizeLocalOutput(buffer.toString(), streaming = false).ifBlank { "(empty response)" }
                        Log.i("FRIDAY", "GEN: model done ${text.length} chars in ${System.currentTimeMillis() - genStart} ms")
                        trySend(text)
                        finishNativeGeneration()
                        complete()
                    }

                    override fun onError(throwable: Throwable) {
                        if (nativeTerminal.get()) return
                        Log.w("FRIDAY", "GEN: model error: ${safeFailureType(throwable)}")
                        finishNativeGeneration()
                        complete(sanitizedInferenceFailure(throwable))
                    }
                }
            )
        } catch (e: Throwable) {
            Log.w("FRIDAY", "GEN: send failed: ${safeFailureType(e)}")
            finishNativeGeneration()
            complete(sanitizedInferenceFailure(e))
        }

        awaitClose {
            flowClosed.set(true)
            if (nativeTerminal.get()) {
                lifecycle.terminate()
            } else {
                lifecycle.cancel()
            }
        }
    }.flowOn(Dispatchers.IO)

    suspend fun unload(): ModelStatus {
        // Claim the latest intent before waiting for the mutex so any load
        // still initializing discards its engine instead of assigning it
        // after this unload has run.
        val requestIntent = claimLoadIntent()
        return mutex.withLock {
            // Recheck before closing anything: this unload may have been
            // superseded while waiting for the mutex, in which case the
            // newer intent owns the assigned engine state. Abort as a
            // no-op and report that state instead of closing its engine.
            if (!loadIntentGate.isCurrent(requestIntent)) {
                return@withLock currentStatus()
            }
            withContext(Dispatchers.IO) {
                if (activeGenerations.get() > 0) error("Cannot unload while generation is in progress. Stop generation first.")
                closeInternal()
                ModelStatus(statusText = "No local model loaded")
            }
        }
    }

    private fun closeInternal() {
        runCatching { engine?.close() }
        engine = null
        loadedPath = null
    }

    fun currentStatus(configuredPath: String = "", loading: Boolean = false, error: String? = null): ModelStatus {
        val path = loadedPath
        val ready = engine != null && path != null
        return ModelStatus(
            configuredPath = configuredPath,
            resolvedPath = path,
            isReady = ready,
            isLoading = loading,
            statusText = when {
                loading -> "Loading model..."
                ready -> "Model ready (${File(path).name})"
                error != null -> "Model error"
                else -> "No local model loaded"
            },
            lastError = error
        )
    }

    private fun sanitizeLocalOutput(raw: String, streaming: Boolean): String {
        if (raw.isEmpty()) return raw
        var text = raw.replace("\uFEFF", "")
        // Drop common leading control tokens/role markers that can appear with some LiteRT/chat templates.
        val leadingPatterns = listOf(
            Regex("""^(?:<\|im_start\|>\s*assistant\s*)+""", RegexOption.IGNORE_CASE),
            Regex("""^(?:<\|assistant\|>\s*)+""", RegexOption.IGNORE_CASE),
            Regex("""^(?:assistant\s*[:：]\s*)+""", RegexOption.IGNORE_CASE),
            Regex("""^(?:model\s*[:：]\s*)+""", RegexOption.IGNORE_CASE)
        )
        var changed = true
        var guard = 0
        while (changed && guard++ < 8) {
            changed = false
            val trimmedStart = text.trimStart('\n', '\r', ' ', '\t')
            if (trimmedStart !== text && trimmedStart != text) {
                // keep intentional leading spaces only after real content appears; during early stream trim aggressively
                text = trimmedStart
                changed = true
            }
            for (p in leadingPatterns) {
                val m = p.find(text)
                if (m != null && m.range.first == 0 && m.value.isNotEmpty()) {
                    text = text.removeRange(m.range)
                    changed = true
                }
            }
        }
        // Remove trailing end tokens if emitted
        text = text.replace(Regex("""<\|im_end\|>\s*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""<\|endoftext\|>\s*$""", RegexOption.IGNORE_CASE), "")
        return if (streaming) text.trimStart('\n', '\r') else text.trim()
    }

    data class BundledCopyProgress(
        val fileName: String,
        val fileIndex: Int,
        val fileCount: Int,
        val bytesCopied: Long,
        val bytesTotal: Long?,
        val overallBytesCopied: Long = 0L,
        val overallBytesTotal: Long? = null
    )

    companion object {
        internal const val LOCAL_INFERENCE_FAILURE_MESSAGE = IncognitoPolicy.LOCAL_INFERENCE_FAILED

        @Suppress("UNUSED_PARAMETER")
        internal fun sanitizedInferenceFailure(throwable: Throwable): IllegalStateException =
            IllegalStateException(LOCAL_INFERENCE_FAILURE_MESSAGE)

        internal fun safeFailureType(throwable: Throwable): String =
            throwable.javaClass.simpleName.ifBlank { throwable.javaClass.name }

        internal const val BUNDLED_PREPARATION_FAILURE_MESSAGE = "Failed to prepare bundled models"
        internal const val BUNDLED_STORAGE_FAILURE_MESSAGE = "Not enough storage for bundled models"

        internal fun bundledCopyErrorMessage(throwable: Throwable): String {
            if (throwable is BundledModelPreparationException) {
                val message = throwable.message
                if (!message.isNullOrBlank()) return message
            }
            return BUNDLED_PREPARATION_FAILURE_MESSAGE
        }

        internal fun bundledCopyStatusMessage(throwable: Throwable): String =
            if (throwable is BundledStoragePreparationException) {
                BUNDLED_STORAGE_FAILURE_MESSAGE
            } else {
                BUNDLED_PREPARATION_FAILURE_MESSAGE
            }

        internal fun isCurrentLoadIntent(currentIntent: Long, requestIntent: Long): Boolean =
            requestIntent != 0L && currentIntent == requestIntent

        internal fun loadBlockedByActiveGeneration(activeGenerations: Int): Boolean =
            activeGenerations > 0

        private const val BUNDLED_ASSET_DIR = "models"
        private const val COPY_PROGRESS_INTERVAL_BYTES = 4L * 1024L * 1024L
        private const val DEFAULT_BUFFER_SIZE = 8192
        private const val FREE_SPACE_MARGIN_BYTES = 64L * 1024L * 1024L
        private val bundledCopyMutex = Mutex()

        suspend fun ensureBundledModel(
            context: Context,
            onProgress: ((BundledCopyProgress) -> Unit)? = null
        ): String? = withContext(Dispatchers.IO) {
            ensureBundledModels(context, onProgress)
            val copied = listAvailableModels(context)
            copied.firstOrNull { it.substringAfterLast('/').startsWith("Qwen3", ignoreCase = true) }
                ?: copied.firstOrNull()
        }

        internal fun bundledAssetLength(context: Context, assetName: String): Long? {
            return runCatching {
                context.assets.openFd("$BUNDLED_ASSET_DIR/$assetName").use { fd ->
                    fd.length.takeIf { it >= 0L }
                }
            }.getOrNull()
        }

        internal fun needsBundledCopy(outFile: File, expectedBytes: Long?): Boolean {
            if (!outFile.exists() || !outFile.isFile) return true
            val actual = outFile.length()
            if (actual <= 0L) return true
            return if (expectedBytes != null && expectedBytes >= 0L) actual != expectedBytes else false
        }

        internal fun shouldReportCopyProgress(
            bytesCopied: Long,
            lastReportedBytes: Long,
            read: Int,
            bufferSize: Int,
            intervalBytes: Long = COPY_PROGRESS_INTERVAL_BYTES
        ): Boolean {
            if (bytesCopied <= 0L) return false
            val reachedInterval = bytesCopied - lastReportedBytes >= intervalBytes
            val endOfStream = read in 1 until bufferSize
            return reachedInterval || endOfStream
        }

        internal fun copyProgressFraction(bytesCopied: Long, bytesTotal: Long?): Float? {
            val total = bytesTotal ?: return null
            if (total <= 0L) return null
            val fraction = bytesCopied.toDouble() / total.toDouble()
            return fraction.coerceIn(0.0, 1.0).toFloat()
        }

        internal fun overallCopyTotal(pendingExpectedBytes: List<Long?>): Long? {
            if (pendingExpectedBytes.isEmpty()) return null
            var total = 0L
            for (expected in pendingExpectedBytes) {
                if (expected == null || expected < 0L) return null
                total += expected
            }
            return total
        }

        internal fun overallCopiedBytes(completedBytes: Long, currentFileBytesCopied: Long): Long =
            completedBytes.coerceAtLeast(0L) + currentFileBytesCopied.coerceAtLeast(0L)

        internal fun bundledStorageRequiredBytes(
            pendingExpectedBytes: List<Long?>,
            marginBytes: Long = FREE_SPACE_MARGIN_BYTES
        ): Long {
            if (pendingExpectedBytes.isEmpty()) return 0L
            var knownRequired = 0L
            for (expected in pendingExpectedBytes) {
                if (expected != null && expected > 0L) knownRequired += expected
            }
            // Unknown asset sizes still require the safety margin so a copy
            // never starts on a nearly full device.
            return knownRequired + marginBytes.coerceAtLeast(0L)
        }

        internal fun formatCopiedBytes(bytesCopied: Long, bytesTotal: Long?): String {
            val copiedMb = bytesCopied.toDouble() / (1024.0 * 1024.0)
            val total = bytesTotal
            return if (total != null && total > 0L) {
                val totalMb = total.toDouble() / (1024.0 * 1024.0)
                String.format(java.util.Locale.US, "%.0f / %.0f MB", copiedMb, totalMb)
            } else {
                String.format(java.util.Locale.US, "%.0f MB copied", copiedMb)
            }
        }

        private fun safeReportProgress(
            onProgress: ((BundledCopyProgress) -> Unit)?,
            progress: BundledCopyProgress
        ) {
            if (onProgress == null) return
            try {
                onProgress(progress)
            } catch (t: Throwable) {
                Log.w("FRIDAY", "MODEL: progress callback failed for ${progress.fileName}: ${safeFailureType(t)}")
            }
        }

        private fun availableBytesFor(path: File): Long {
            val statBytes = runCatching { android.os.StatFs(path.absolutePath).availableBytes }.getOrNull()
            if (statBytes != null && statBytes >= 0L) return statBytes
            // Fall back to the JVM file API when StatFs fails. Only a null
            // reading (the fallback itself failed) means unknown space and
            // skips the pre-check; a real 0 (full disk) is returned as 0 so
            // the storage pre-check still runs.
            val usable = runCatching { path.usableSpace }.getOrNull()
            return usable ?: Long.MAX_VALUE
        }

        private fun moveBundledFile(tmp: File, outFile: File) {
            try {
                if (outFile.exists()) outFile.delete()
                java.nio.file.Files.move(
                    tmp.toPath(),
                    outFile.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: Throwable) {
                if (outFile.exists()) outFile.delete()
                if (!tmp.renameTo(outFile)) {
                    throw java.io.IOException("Failed to move bundled model into place: ${outFile.name}")
                }
            }
            if (tmp.exists()) tmp.delete()
        }

        internal fun staleBundledTmpFile(outDir: File, assetName: String): File =
            File(outDir, "$assetName.tmp")

        internal fun cleanupStaleBundledTmp(outDir: File, assetName: String) {
            val tmp = staleBundledTmpFile(outDir, assetName)
            if (tmp.exists()) runCatching { tmp.delete() }
        }

        /**
         * Prepares a pending bundled asset target for a fresh copy: removes any
         * stale `.tmp` staging file and deletes an incomplete or size-mismatched
         * target so a killed/interrupted copy always restarts cleanly. A
         * complete target is left untouched.
         */
        internal fun prepareBundledTargetForCopy(outDir: File, assetName: String, expectedBytes: Long?): File {
            cleanupStaleBundledTmp(outDir, assetName)
            val outFile = File(outDir, assetName)
            if (outFile.exists() && needsBundledCopy(outFile, expectedBytes)) {
                runCatching { outFile.delete() }
                if (outFile.exists()) {
                    throw BundledModelPreparationException("Failed to clear incomplete bundled model $assetName.")
                }
            }
            return outFile
        }

        /**
         * Cleans stale staging files and incomplete/mismatched targets for
         * every pending asset BEFORE measuring available space, then checks
         * that the known pending bytes plus margin fit. Returns the required
         * bytes (0 when no pending asset has a known size).
         */
        internal fun ensureBundledStorageReady(
            outDir: File,
            pendingExpected: List<Pair<String, Long?>>,
            marginBytes: Long = FREE_SPACE_MARGIN_BYTES,
            availableBytes: (File) -> Long
        ): Long {
            for ((assetName, expectedBytes) in pendingExpected) {
                prepareBundledTargetForCopy(outDir, assetName, expectedBytes)
            }
            val required = bundledStorageRequiredBytes(pendingExpected.map { it.second }, marginBytes)
            if (required > 0L) {
                val available = runCatching { availableBytes(outDir) }.getOrDefault(Long.MAX_VALUE)
                if (available < required) {
                    val needMb = (required / (1024.0 * 1024.0)).toLong()
                    val haveMb = (available / (1024.0 * 1024.0)).toLong()
                    throw BundledStoragePreparationException(
                        "Not enough storage to prepare bundled models. Need about ${needMb} MB free, but only ${haveMb} MB available."
                    )
                }
            }
            return required
        }

        private suspend fun ensureBundledModels(
            context: Context,
            onProgress: ((BundledCopyProgress) -> Unit)? = null
        ) {
            bundledCopyMutex.withLock {
                val assets = runCatching { context.assets.list(BUNDLED_ASSET_DIR)?.toList().orEmpty() }
                    .getOrDefault(emptyList())
                    .filter { it.endsWith(".litertlm", ignoreCase = true) }
                    .sorted()
                if (assets.isEmpty()) return
                val outDir = File(context.filesDir, "models").apply { mkdirs() }

                val pending = assets.mapNotNull { name ->
                    currentCoroutineContext().ensureActive()
                    val expected = bundledAssetLength(context, name)
                    val outFile = File(outDir, name)
                    if (!needsBundledCopy(outFile, expected)) {
                        // Final file is already complete (or non-empty with unknown
                        // expected size): drop any leftover staging file.
                        cleanupStaleBundledTmp(outDir, name)
                        null
                    } else {
                        name to expected
                    }
                }
                if (pending.isEmpty()) return

                ensureBundledStorageReady(
                    outDir = outDir,
                    pendingExpected = pending,
                    availableBytes = { path -> availableBytesFor(path) }
                )

                Log.i("FRIDAY", "MODEL: copying ${pending.size} bundled model(s) into $outDir")
                copyPendingBundledAssets(
                    outDir = outDir,
                    pending = pending,
                    openSource = { context.assets.open("$BUNDLED_ASSET_DIR/$it") },
                    onProgress = onProgress ?: {}
                )
            }
        }

        /**
         * Copies every pending bundled asset into [outDir], reporting progress per
         * file and overall. Extracted from [ensureBundledModels] so it can be unit
         * tested without Android assets: [openSource] supplies the input stream per
         * asset name instead of reading from [Context.assets].
         *
         * Per asset: report start (0 bytes), report at each copy interval, report
         * final bytes, stage to a `.tmp` file then move into place. On
         * [CancellationException] or any other failure the staging `.tmp` file is
         * deleted before rethrowing/wrapping.
         */
        internal fun copyPendingBundledAssets(
            outDir: File,
            pending: List<Pair<String, Long?>>,
            openSource: (String) -> InputStream,
            onProgress: (BundledCopyProgress) -> Unit = {},
            shouldReport: (Long, Long) -> Boolean = { copied, lastReported ->
                copied - lastReported >= COPY_PROGRESS_INTERVAL_BYTES
            }
        ) {
            val overallTotal = overallCopyTotal(pending.map { it.second })
            var completedBytes = 0L
            pending.forEachIndexed { index, (assetName, expectedBytes) ->
                val outFile = prepareBundledTargetForCopy(outDir, assetName, expectedBytes)
                val tmp = staleBundledTmpFile(outDir, assetName)
                fun report(copied: Long, total: Long?) {
                    safeReportProgress(
                        onProgress,
                        BundledCopyProgress(
                            fileName = assetName,
                            fileIndex = index + 1,
                            fileCount = pending.size,
                            bytesCopied = copied,
                            bytesTotal = total,
                            overallBytesCopied = overallCopiedBytes(completedBytes, copied),
                            overallBytesTotal = overallTotal
                        )
                    )
                }
                report(0L, expectedBytes)
                try {
                    var copied = 0L
                    openSource(assetName).use { input ->
                        FileOutputStream(tmp).use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            var lastReported = 0L
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                copied += read.toLong()
                                if (shouldReport(copied, lastReported)) {
                                    lastReported = copied
                                    report(copied, expectedBytes)
                                }
                            }
                            output.flush()
                            runCatching { output.fd.sync() }
                            report(copied, expectedBytes ?: copied)
                        }
                    }
                    if (expectedBytes != null && tmp.length() != expectedBytes) {
                        throw BundledModelPreparationException(
                            "Bundled model copy incomplete for $assetName: expected $expectedBytes bytes but copied ${tmp.length()} bytes"
                        )
                    }
                    moveBundledFile(tmp, outFile)
                    completedBytes += outFile.length().coerceAtLeast(0L)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    runCatching { tmp.delete() }
                    throw e
                } catch (e: BundledModelPreparationException) {
                    runCatching { tmp.delete() }
                    throw e
                } catch (e: Exception) {
                    runCatching { tmp.delete() }
                    throw BundledModelPreparationException(
                        "Failed to prepare bundled model $assetName (${safeFailureType(e)})."
                    )
                }
            }
        }

        fun modelDirs(context: Context): List<File> = listOfNotNull(
            File(context.filesDir, "models"),
            context.getExternalFilesDir(null)?.let { File(it, "models") }
        )

        fun listAvailableModels(context: Context): List<String> = modelDirs(context)
            .flatMap { dir -> dir.listFiles()?.toList().orEmpty() }
            .filter { it.isFile && it.extension.equals("litertlm", ignoreCase = true) }
            .map { it.absolutePath }
            .distinct()
            .sorted()

        suspend fun discoverDefaultModelPath(
            context: Context,
            onProgress: ((BundledCopyProgress) -> Unit)? = null
        ): String? = withContext(Dispatchers.IO) {
            ensureBundledModels(context, onProgress)
            val found = listAvailableModels(context)
            found.firstOrNull { it.substringAfterLast('/').startsWith("Qwen3", ignoreCase = true) }
                ?: found.firstOrNull()
        }
    }
}
