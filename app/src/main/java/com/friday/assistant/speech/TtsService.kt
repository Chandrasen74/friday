package com.friday.assistant.speech

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Thin wrapper around Android's on-device TextToSpeech engine.
 *
 * - speak() is safe to call before the engine finishes initializing; early
 *   requests are queued and flushed once the engine is ready.
 * - Each speak() call uses QUEUE_FLUSH so a new reply replaces the previous
 *   spoken text instead of stacking up.
 * - Speech rate, pitch, and preferred language come from [TtsPreferences] and
 *   can be updated at any time with [applyPreferences].
 */
class TtsService(
    context: Context,
    initialPreferences: TtsPreferences = TtsPreferences()
) {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private val ready = AtomicBoolean(false)
    private val initFailed = AtomicBoolean(false)
    private val pendingQueue = ArrayDeque<String>()
    @Volatile private var preferences: TtsPreferences = initialPreferences.sanitized()
    @Volatile private var currentUtteranceId: String? = null

    /** Called with true when speech starts and false when it finishes, errors, or is stopped. */
    var onSpeakingChanged: ((Boolean) -> Unit)? = null

    init {
        tts = TextToSpeech(appContext) { status ->
            if (status != TextToSpeech.SUCCESS) {
                Log.w("FRIDAY", "TTS: init failed (status=$status)")
                initFailed.set(true)
                return@TextToSpeech
            }
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    if (utteranceId != currentUtteranceId) return
                    Log.i("FRIDAY", "TTS: utterance started")
                    onSpeakingChanged?.invoke(true)
                }

                override fun onDone(utteranceId: String?) {
                    if (utteranceId != currentUtteranceId) return
                    Log.i("FRIDAY", "TTS: utterance done")
                    onSpeakingChanged?.invoke(false)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (utteranceId != currentUtteranceId) return
                    Log.w("FRIDAY", "TTS: utterance error")
                    onSpeakingChanged?.invoke(false)
                }

                override fun onStop(utteranceId: String?, interrupted: Boolean) {
                    if (utteranceId != currentUtteranceId) return
                    Log.i("FRIDAY", "TTS: utterance stopped (interrupted=$interrupted)")
                    onSpeakingChanged?.invoke(false)
                    currentUtteranceId = null
                }
            })
            if (applyVoiceSettings()) {
                ready.set(true)
                Log.i("FRIDAY", "TTS: ready (${describeVoiceSettings()})")
                drainPending()
            } else {
                Log.w("FRIDAY", "TTS: no usable voice data installed, staying silent")
                initFailed.set(true)
            }
        }
    }

    fun isReady(): Boolean = ready.get()

    /** True when initialization failed and no utterance can ever be spoken. */
    fun isUnavailable(): Boolean = initFailed.get()

    fun isSpeaking(): Boolean = ready.get() && runCatching { tts?.isSpeaking() }.getOrNull() == true

    /**
     * Updates speech rate, pitch, and language. Values are clamped first.
     * When the engine is ready the change applies to the next utterance;
     * before then it is applied when initialization completes.
     */
    fun applyPreferences(newPreferences: TtsPreferences) {
        val safe = newPreferences.sanitized()
        val previous = preferences
        preferences = safe
        if (!ready.get()) return
        val engine = tts ?: return
        if (safe.speechRate != previous.speechRate) {
            runCatching { engine.setSpeechRate(safe.speechRate) }
        }
        if (safe.pitch != previous.pitch) {
            runCatching { engine.setPitch(safe.pitch) }
        }
        if (safe.languageTag != previous.languageTag) {
            applyLanguage(engine)
        }
        Log.i("FRIDAY", "TTS: prefs updated (${describeVoiceSettings()})")
    }

    fun speak(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        if (initFailed.get()) {
            Log.w("FRIDAY", "TTS: speak ignored, engine unavailable")
            return
        }
        if (!ready.get()) {
            synchronized(pendingQueue) {
                if (pendingQueue.size < 4) pendingQueue.addLast(clean.take(500))
            }
            Log.i("FRIDAY", "TTS: queued ${clean.length} chars while engine initializes")
            return
        }
        speakNow(clean)
    }

    fun stop() {
        synchronized(pendingQueue) { pendingQueue.clear() }
        val hadUtterance = currentUtteranceId != null
        currentUtteranceId = null
        if (!ready.get()) return
        runCatching { tts?.stop() }
        if (hadUtterance) {
            onSpeakingChanged?.invoke(false)
        }
    }

    fun shutdown() {
        synchronized(pendingQueue) { pendingQueue.clear() }
        val hadUtterance = currentUtteranceId != null
        currentUtteranceId = null
        runCatching { tts?.shutdown() }
        tts = null
        ready.set(false)
        if (hadUtterance) {
            onSpeakingChanged?.invoke(false)
        }
        Log.i("FRIDAY", "TTS: shutdown")
    }

    private fun drainPending() {
        val queued = synchronized(pendingQueue) {
            val copy = pendingQueue.toList()
            pendingQueue.clear()
            copy
        }
        queued.forEach { speakNow(it) }
    }

    private fun speakNow(text: String) {
        val engine = tts ?: return
        val utteranceId = "friday-${System.currentTimeMillis()}"
        currentUtteranceId = utteranceId
        val result = runCatching {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        }
        Log.i("FRIDAY", "TTS: speak ${text.length} chars queued=${result.isSuccess}")
    }

    private fun applyVoiceSettings(): Boolean {
        val engine = tts ?: return false
        val prefs = preferences
        runCatching { engine.setSpeechRate(prefs.speechRate) }
        runCatching { engine.setPitch(prefs.pitch) }
        return applyLanguage(engine)
    }

    /**
     * Requests the preferred language, then the device default, then US
     * English. Returns false only when the engine rejects all of them.
     */
    private fun applyLanguage(engine: TextToSpeech): Boolean {
        val preferred = preferences.preferredLocale()
        if (preferred != null) {
            val result = runCatching { engine.setLanguage(preferred) }
                .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (isLanguageUsable(result)) return true
            Log.w(
                "FRIDAY",
                "TTS: preferred language unavailable (tag=${preferences.languageTag}, code=$result)"
            )
        }
        val defaultResult = runCatching { engine.setLanguage(Locale.getDefault()) }
            .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        if (isLanguageUsable(defaultResult)) return true
        Log.w("FRIDAY", "TTS: device language unavailable (code=$defaultResult), trying US fallback")
        val fallback = runCatching { engine.setLanguage(Locale.US) }
            .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        return isLanguageUsable(fallback)
    }

    private fun describeVoiceSettings(): String {
        val prefs = preferences
        val language = prefs.languageTag.ifBlank { "device-default" }
        return "lang=$language, rate=${prefs.speechRate}, pitch=${prefs.pitch}"
    }

    companion object {
        /** True when TextToSpeech.setLanguage accepted the locale. */
        internal fun isLanguageUsable(result: Int): Boolean =
            result == TextToSpeech.LANG_AVAILABLE ||
                result == TextToSpeech.LANG_COUNTRY_AVAILABLE ||
                result == TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE
    }
}
