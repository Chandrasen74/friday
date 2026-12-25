package com.friday.assistant.speech

import java.util.Locale
import kotlin.math.roundToInt

/**
 * User-selected text-to-speech settings: speech rate, pitch, and preferred
 * voice language. Pure Kotlin so clamping, snapping, and language lookup are
 * unit-testable without the Android framework.
 */
data class TtsPreferences(
    val speechRate: Float = DEFAULT_SPEECH_RATE,
    val pitch: Float = DEFAULT_PITCH,
    val languageTag: String = LANGUAGE_AUTO
) {

    /** Returns a copy with values snapped to 0.1 steps and a known language tag. */
    fun sanitized(): TtsPreferences {
        val safeRate = snapSpeechRate(speechRate)
        val safePitch = snapPitch(pitch)
        val safeTag = normalizeLanguageTag(languageTag)
        return if (safeRate == speechRate && safePitch == pitch && safeTag == languageTag) {
            this
        } else {
            copy(speechRate = safeRate, pitch = safePitch, languageTag = safeTag)
        }
    }

    /** Locale to request from the engine; null means the system default locale. */
    fun preferredLocale(): Locale? = TtsLanguages.localeFor(languageTag)

    companion object {
        const val DEFAULT_SPEECH_RATE = 1.0f
        const val DEFAULT_PITCH = 1.0f
        const val MIN_SPEECH_RATE = 0.5f
        const val MAX_SPEECH_RATE = 2.0f
        const val MIN_PITCH = 0.5f
        const val MAX_PITCH = 2.0f
        const val LANGUAGE_AUTO = ""

        /** Slider values are stored as tenths: 0.5 is 5, 2.0 is 20. */
        private const val TENTHS_PER_UNIT = 10f

        fun clampSpeechRate(rate: Float): Float {
            if (rate.isNaN()) return DEFAULT_SPEECH_RATE
            return rate.coerceIn(MIN_SPEECH_RATE, MAX_SPEECH_RATE)
        }

        fun clampPitch(pitch: Float): Float {
            if (pitch.isNaN()) return DEFAULT_PITCH
            return pitch.coerceIn(MIN_PITCH, MAX_PITCH)
        }

        /** Clamps and rounds a slider value to the nearest 0.1 rate step. */
        fun snapSpeechRate(rate: Float): Float {
            val tenths = (clampSpeechRate(rate) * TENTHS_PER_UNIT).roundToInt()
            return (tenths / TENTHS_PER_UNIT).coerceIn(MIN_SPEECH_RATE, MAX_SPEECH_RATE)
        }

        /** Clamps and rounds a slider value to the nearest 0.1 pitch step. */
        fun snapPitch(pitch: Float): Float {
            val tenths = (clampPitch(pitch) * TENTHS_PER_UNIT).roundToInt()
            return (tenths / TENTHS_PER_UNIT).coerceIn(MIN_PITCH, MAX_PITCH)
        }

        /** Maps a saved or picked tag to a known option, else automatic. */
        fun normalizeLanguageTag(tag: String): String =
            TtsLanguages.optionFor(tag)?.tag ?: LANGUAGE_AUTO

        fun formatSpeechRate(rate: Float): String =
            String.format(Locale.US, "%.1fx", snapSpeechRate(rate))

        fun formatPitch(pitch: Float): String =
            String.format(Locale.US, "%.1f", snapPitch(pitch))
    }
}

/** One selectable TTS voice language. An empty tag means the device default. */
data class TtsLanguageOption(val tag: String, val displayName: String)

object TtsLanguages {
    val options: List<TtsLanguageOption> = listOf(
        TtsLanguageOption(TtsPreferences.LANGUAGE_AUTO, "Device default"),
        TtsLanguageOption("en-IN", "English (India)"),
        TtsLanguageOption("en-US", "English (US)"),
        TtsLanguageOption("en-GB", "English (UK)"),
        TtsLanguageOption("hi-IN", "Hindi (India)"),
        TtsLanguageOption("es-ES", "Spanish (Spain)"),
        TtsLanguageOption("fr-FR", "French (France)"),
        TtsLanguageOption("de-DE", "German (Germany)")
    )

    fun optionFor(tag: String): TtsLanguageOption? {
        val trimmed = tag.trim()
        if (trimmed.isEmpty()) return options.firstOrNull { it.tag.isEmpty() }
        return options.firstOrNull { it.tag.equals(trimmed, ignoreCase = true) }
    }

    /** Resolves a tag to a [Locale]; null means use the system default locale. */
    fun localeFor(tag: String): Locale? {
        val option = optionFor(tag) ?: return null
        if (option.tag.isEmpty()) return null
        return Locale.forLanguageTag(option.tag)
    }
}
