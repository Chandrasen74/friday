package com.friday.assistant.data

import java.util.concurrent.atomic.AtomicLong

/**
 * Generation guard for local model loads.
 *
 * Every local load intent gets a unique, monotonically increasing request id
 * from [begin]. Only the request that is still pending may publish a success,
 * failure, or restore action. [invalidate] supersedes the pending request
 * (remote selection, mode change, unload, or a newer local selection) so a
 * stale completion is ignored entirely, even when it names the same model
 * path as a newer request. Path equality alone is never treated as currency.
 */
internal class LocalModelLoadGate {
    private val sequence = AtomicLong(0L)

    @Volatile
    private var pendingId: Long = 0L

    fun begin(): Long {
        val id = sequence.incrementAndGet()
        pendingId = id
        return id
    }

    fun invalidate(): Long {
        val superseding = sequence.incrementAndGet()
        pendingId = 0L
        return superseding
    }

    fun isCurrent(requestId: Long): Boolean = requestId != 0L && pendingId == requestId

    fun hasPending(): Boolean = pendingId != 0L

    fun pendingId(): Long = pendingId

    fun currentGeneration(): Long = sequence.get()

    fun clearIfCurrent(requestId: Long) {
        if (isCurrent(requestId)) {
            pendingId = 0L
        }
    }
}

/**
 * True when a local send must be rejected because a local model load is
 * pending: a gate-tracked load is in flight, the picker pending path is set,
 * or the model status is still loading. Remote sends are never blocked by a
 * local load.
 */
internal fun shouldBlockLocalSend(
    inferenceMode: InferenceMode,
    hasPendingLoad: Boolean,
    pendingPath: String?,
    modelIsLoading: Boolean
): Boolean =
    inferenceMode == InferenceMode.LOCAL &&
        (hasPendingLoad || pendingPath != null || modelIsLoading)

internal const val LOCAL_LOAD_BLOCKED_GENERATING_MESSAGE =
    "Stop generation before loading a different local model."

internal const val LOCAL_LOAD_BLOCKED_MEMORY_MESSAGE =
    "Memory extraction is in progress. Wait for it to finish before loading a different local model."

/**
 * Visible refusal for a local load entry point (model picker or Settings
 * "Load model") while a generation or a memory extraction is using the
 * currently loaded engine. Loading would close that engine, so the load
 * must not start until the active work finishes. Generating takes
 * precedence because it is the state the user can stop directly.
 */
internal fun localLoadRefusalMessage(isGenerating: Boolean, isMemoryBusy: Boolean): String? = when {
    isGenerating -> LOCAL_LOAD_BLOCKED_GENERATING_MESSAGE
    isMemoryBusy -> LOCAL_LOAD_BLOCKED_MEMORY_MESSAGE
    else -> null
}
