package com.friday.assistant.wake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakePhraseMatcherTest {

    @Test
    fun exactPhraseMatches() {
        assertTrue(WakePhraseMatcher.matches("hey friday"))
        assertTrue(WakePhraseMatcher.matches("Hey FRIDAY"))
    }

    @Test
    fun punctuationAndSpacingAreIgnored() {
        assertTrue(WakePhraseMatcher.matches("Hey, FRIDAY!"))
        assertTrue(WakePhraseMatcher.matches("  hey   friday? "))
        assertTrue(WakePhraseMatcher.matches("hey-friday"))
    }

    @Test
    fun phraseInsideLongerSentenceMatches() {
        assertTrue(WakePhraseMatcher.matches("hey friday are you there"))
        assertTrue(WakePhraseMatcher.matches("okay hey friday what time is it"))
    }

    @Test
    fun similarPhrasesDoNotMatch() {
        assertFalse(WakePhraseMatcher.matches("they friday"))
        assertFalse(WakePhraseMatcher.matches("hey fred"))
        assertFalse(WakePhraseMatcher.matches("friday"))
        assertFalse(WakePhraseMatcher.matches("hey"))
        assertFalse(WakePhraseMatcher.matches(""))
        assertFalse(WakePhraseMatcher.matches("   "))
    }

    @Test
    fun normalizeLowercasesAndCollapsesSeparators() {
        assertEquals("hey friday", WakePhraseMatcher.normalize("  Hey,  FRIDAY! "))
        assertEquals("what time is it", WakePhraseMatcher.normalize("What-time/is-it?"))
    }
}
