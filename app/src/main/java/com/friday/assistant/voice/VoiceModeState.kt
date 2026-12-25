package com.friday.assistant.voice

/** The four states shown by the dedicated voice mode screen. */
enum class VoiceModeState { IDLE, LISTENING, THINKING, SPEAKING }

/**
 * Pure state and text rules for the voice mode screen. Kept free of Android
 * imports so they are unit-testable without a device.
 */
object VoiceModePolicy {
    /** Precedence: listening, then generating (thinking), then speaking, else idle. */
    fun derive(listening: Boolean, generating: Boolean, speaking: Boolean): VoiceModeState = when {
        listening -> VoiceModeState.LISTENING
        generating -> VoiceModeState.THINKING
        speaking -> VoiceModeState.SPEAKING
        else -> VoiceModeState.IDLE
    }

    fun label(state: VoiceModeState): String = when (state) {
        VoiceModeState.IDLE -> "Ready"
        VoiceModeState.LISTENING -> "Listening..."
        VoiceModeState.THINKING -> "Thinking..."
        VoiceModeState.SPEAKING -> "Speaking..."
    }

    fun hint(state: VoiceModeState): String = when (state) {
        VoiceModeState.IDLE -> "Tap the orb or \"Tap to speak\" and talk to FRIDAY."
        VoiceModeState.LISTENING -> "Speak now. Your words go into the chat composer."
        VoiceModeState.THINKING -> "FRIDAY is generating a reply."
        VoiceModeState.SPEAKING -> "FRIDAY is reading the reply aloud."
    }
}