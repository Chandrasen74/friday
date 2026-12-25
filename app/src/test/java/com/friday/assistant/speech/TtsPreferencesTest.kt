package com.friday.assistant.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsPreferencesTest {

    @Test
    fun defaults_areNormalRateAndPitchWithDeviceLanguage() {
        val prefs = TtsPreferences()
        assertEquals(1.0f, prefs.speechRate)
        assertEquals(1.0f, prefs.pitch)
        assertEquals("", prefs.languageTag)
        assertNull(prefs.preferredLocale())
        assertEquals(prefs, prefs.sanitized())
    }

    @Test
    fun clampSpeechRate_boundsAndNaN() {
        assertEquals(0.5f, TtsPreferences.clampSpeechRate(0.1f))
        assertEquals(2.0f, TtsPreferences.clampSpeechRate(5f))
        assertEquals(1.3f, TtsPreferences.clampSpeechRate(1.3f))
        assertEquals(1.0f, TtsPreferences.clampSpeechRate(Float.NaN))
    }

    @Test
    fun clampPitch_boundsAndNaN() {
        assertEquals(0.5f, TtsPreferences.clampPitch(0f))
        assertEquals(2.0f, TtsPreferences.clampPitch(9f))
        assertEquals(0.8f, TtsPreferences.clampPitch(0.8f))
        assertEquals(1.0f, TtsPreferences.clampPitch(Float.NaN))
    }

    @Test
    fun snap_roundsToTenthsAndStaysInRange() {
        assertEquals(1.2f, TtsPreferences.snapSpeechRate(1.234f), 0.0001f)
        assertEquals(1.3f, TtsPreferences.snapSpeechRate(1.26f), 0.0001f)
        assertEquals(0.5f, TtsPreferences.snapSpeechRate(0.0f), 0.0001f)
        assertEquals(2.0f, TtsPreferences.snapSpeechRate(4.0f), 0.0001f)
        assertEquals(0.7f, TtsPreferences.snapPitch(0.68f), 0.0001f)
        assertEquals(2.0f, TtsPreferences.snapPitch(3.3f), 0.0001f)
    }

    @Test
    fun sanitized_clampsValuesAndNormalizesLanguage() {
        val raw = TtsPreferences(speechRate = 9f, pitch = 0.1f, languageTag = "  EN-in  ")
        val safe = raw.sanitized()
        assertEquals(2.0f, safe.speechRate)
        assertEquals(0.5f, safe.pitch)
        assertEquals("en-IN", safe.languageTag)
    }

    @Test
    fun sanitized_snapsValuesToTenths() {
        val raw = TtsPreferences(speechRate = 1.24f, pitch = 0.76f)
        val safe = raw.sanitized()
        assertEquals(1.2f, safe.speechRate)
        assertEquals(0.8f, safe.pitch)
        // Snapping is idempotent, so saving and loading never drifts.
        assertEquals(safe, safe.sanitized())
    }

    @Test
    fun unknownLanguageFallsBackToDeviceDefault() {
        assertEquals("", TtsPreferences.normalizeLanguageTag("xx-YY"))
        assertEquals("", TtsPreferences.normalizeLanguageTag(""))
        assertEquals("en-US", TtsPreferences.normalizeLanguageTag("en-us"))
    }

    @Test
    fun preferredLocale_resolvesSelectedLanguage() {
        assertEquals("en", TtsPreferences(languageTag = "en-IN").preferredLocale()?.language)
        assertEquals("IN", TtsPreferences(languageTag = "en-IN").preferredLocale()?.country)
        assertEquals("US", TtsPreferences(languageTag = "en-US").preferredLocale()?.country)
        assertEquals("IN", TtsPreferences(languageTag = "hi-IN").preferredLocale()?.country)
        assertNull(TtsPreferences(languageTag = "unknown").preferredLocale())
    }

    @Test
    fun languageOptions_includeDeviceDefaultAndUniqueTags() {
        val options = TtsLanguages.options
        assertTrue(options.any { it.tag == "" })
        assertEquals(options.size, options.map { it.tag }.toSet().size)
        assertNotNull(TtsLanguages.optionFor("en-IN"))
        assertNull(TtsLanguages.optionFor("xx-YY"))
        assertEquals("Device default", TtsLanguages.optionFor("")?.displayName)
    }

    @Test
    fun formattedLabels_useSnappedValues() {
        assertEquals("1.0x", TtsPreferences.formatSpeechRate(1.0f))
        assertEquals("1.5x", TtsPreferences.formatSpeechRate(1.46f))
        assertEquals("1.0", TtsPreferences.formatPitch(1.0f))
        assertEquals("0.8", TtsPreferences.formatPitch(0.77f))
    }

    @Test
    fun isLanguageUsable_acceptsAvailableCodesOnly() {
        assertTrue(TtsService.isLanguageUsable(0))
        assertTrue(TtsService.isLanguageUsable(1))
        assertTrue(TtsService.isLanguageUsable(2))
        assertFalse(TtsService.isLanguageUsable(-1))
        assertFalse(TtsService.isLanguageUsable(-2))
    }
}
