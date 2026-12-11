package com.friday.assistant.ai

/**
 * Coordinates cancellation of a native generation with deletion of its conversation.
 *
 * LiteRT-LM may still deliver a native callback after the Kotlin flow is cancelled. Deleting the
 * conversation at that point leaves the native callback with a stale handle. Cancellation therefore
 * requests native termination, while the conversation is closed only after a terminal callback.
 */
internal class NativeGenerationLifecycle(
    private val cancelNativeGeneration: () -> Unit,
    private val closeNativeConversation: () -> Unit
) {
    private val lock = Any()
    private var terminal = false
    private var cancellationRequested = false
    private var cancellationInProgress = false
    private var conversationClosed = false

    fun cancel() {
        synchronized(lock) {
            if (terminal || cancellationRequested) return
            cancellationRequested = true
            cancellationInProgress = true
        }

        try {
            cancelNativeGeneration()
        } finally {
            val closeNow = synchronized(lock) {
                cancellationInProgress = false
                terminal && !conversationClosed
            }
            if (closeNow) closeConversation()
        }
    }

    fun terminate() {
        val closeNow = synchronized(lock) {
            if (terminal) return
            terminal = true
            !cancellationInProgress
        }
        if (closeNow) closeConversation()
    }

    private fun closeConversation() {
        val shouldClose = synchronized(lock) {
            if (conversationClosed) {
                false
            } else {
                conversationClosed = true
                true
            }
        }
        if (shouldClose) closeNativeConversation()
    }
}
