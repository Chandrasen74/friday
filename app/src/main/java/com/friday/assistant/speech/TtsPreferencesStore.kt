package com.friday.assistant.speech

import android.content.Context
import android.content.SharedPreferences

/** Persists user TTS controls (speech rate, pitch, preferred voice language). */
class TtsPreferencesStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): TtsPreferences = TtsPreferences(
        speechRate = prefs.getFloat(KEY_SPEECH_RATE, TtsPreferences.DEFAULT_SPEECH_RATE),
        pitch = prefs.getFloat(KEY_PITCH, TtsPreferences.DEFAULT_PITCH),
        languageTag = prefs.getString(KEY_LANGUAGE_TAG, TtsPreferences.LANGUAGE_AUTO) ?: TtsPreferences.LANGUAGE_AUTO
    ).sanitized()

    fun save(preferences: TtsPreferences) {
        val safe = preferences.sanitized()
        prefs.edit()
            .putFloat(KEY_SPEECH_RATE, safe.speechRate)
            .putFloat(KEY_PITCH, safe.pitch)
            .putString(KEY_LANGUAGE_TAG, safe.languageTag)
            .apply()
    }

    companion object {
        const val PREFS_NAME = "friday_tts_prefs"
        const val KEY_SPEECH_RATE = "tts_speech_rate"
        const val KEY_PITCH = "tts_pitch"
        const val KEY_LANGUAGE_TAG = "tts_language_tag"
    }
}
