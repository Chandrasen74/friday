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
}
