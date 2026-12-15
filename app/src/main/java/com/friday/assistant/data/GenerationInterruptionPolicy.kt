package com.friday.assistant.data

object GenerationInterruptionPolicy {
    const val EMPTY_INTERRUPTED_MESSAGE = "(interrupted)"
    const val INTERRUPTED_NOTICE = "[Generation interrupted when the app closed.]"

    fun shouldPersistStreamingProgress(
        lastPersistedAtMs: Long,
        nowMs: Long,
        minimumIntervalMs: Long
    ): Boolean {
        if (minimumIntervalMs <= 0L) return true
        if (lastPersistedAtMs <= 0L || nowMs < lastPersistedAtMs) return true
        return nowMs - lastPersistedAtMs >= minimumIntervalMs
    }

    fun millisUntilStreamingProgressMayPersist(
        lastPersistedAtMs: Long,
        nowMs: Long,
        minimumIntervalMs: Long
    ): Long {
        if (minimumIntervalMs <= 0L) return 0L
        if (lastPersistedAtMs <= 0L || nowMs < lastPersistedAtMs) return 0L
        val elapsedMs = nowMs - lastPersistedAtMs
        return (minimumIntervalMs - elapsedMs).coerceAtLeast(0L)
    }

    fun interruptSessions(sessions: List<ChatSession>): List<ChatSession> =
        sessions.map { session ->
            val interrupted = session.messages.map { message ->
                if (!message.isStreaming) {
                    message
                } else {
                    val rawContent = message.content
                    val content = when {
                        rawContent.isEmpty() -> EMPTY_INTERRUPTED_MESSAGE
                        rawContent.trim().endsWith(INTERRUPTED_NOTICE) -> rawContent
                        else -> "$rawContent\n\n$INTERRUPTED_NOTICE"
                    }
                    message.copy(
                        content = content,
                        isStreaming = false,
                        isError = true
                    )
                }
            }
            session.copy(messages = interrupted)
        }
}

internal class StreamingProgressPersistenceGate(
    private val minimumIntervalMs: Long
) {
    private var pending = false
    private var lastPersistedAtMs = 0L

    @Synchronized
    fun request() {
        pending = true
    }

    @Synchronized
    fun millisUntilReady(nowMs: Long): Long {
        if (!pending) return 0L
        return GenerationInterruptionPolicy.millisUntilStreamingProgressMayPersist(
            lastPersistedAtMs = lastPersistedAtMs,
            nowMs = nowMs,
            minimumIntervalMs = minimumIntervalMs
        )
    }

    @Synchronized
    fun consumeIfDue(nowMs: Long): Boolean {
        if (!pending) return false
        if (!GenerationInterruptionPolicy.shouldPersistStreamingProgress(
                lastPersistedAtMs = lastPersistedAtMs,
                nowMs = nowMs,
                minimumIntervalMs = minimumIntervalMs
            )
        ) {
            return false
        }
        pending = false
        lastPersistedAtMs = nowMs
        return true
    }

    @Synchronized
    fun hasPending(): Boolean = pending

    @Synchronized
    fun reset() {
        pending = false
        lastPersistedAtMs = 0L
    }
}
