package com.friday.assistant.wake

/**
 * Pure decisions shared by the setup screen, Settings, and the wake service
 * controller so the rules stay testable without Android.
 */
object WakeWordPolicy {
    /** The service may run only when the user enabled it and mic access is granted. */
    fun canStart(enabled: Boolean, micGranted: Boolean): Boolean = enabled && micGranted

    /** Wake word can be switched on only after mic and notification permissions. */
    fun canEnableWakeWord(micGranted: Boolean, notificationsGranted: Boolean): Boolean =
        micGranted && notificationsGranted

    fun statusLabel(enabled: Boolean, micGranted: Boolean): String = when {
        !enabled -> "Off"
        !micGranted -> "Waiting for microphone permission"
        else -> "Listening for \"Hey FRIDAY\""
    }

    /**
     * Restart delay after a speech recognizer error: 0.9s, 1.8s, 3.6s and so
     * on, capped at 28.8s for repeated failures, so a device without a usable
     * recognizer does not loop tightly and drain the battery.
     */
    fun retryDelayMs(consecutiveErrors: Int): Long =
        (BASE_RESTART_DELAY_MS shl consecutiveErrors.coerceIn(0, MAX_BACKOFF_SHIFT))
            .coerceAtMost(MAX_RESTART_DELAY_MS)

    const val BASE_RESTART_DELAY_MS = 900L
    private const val MAX_BACKOFF_SHIFT = 5
    private const val MAX_RESTART_DELAY_MS = 28_800L
}
