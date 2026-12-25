package com.friday.assistant.wake

import java.util.Locale

/**
 * Matches spoken transcripts against the fixed wake phrase "hey friday".
 *
 * Matching is case-insensitive and ignores punctuation, so "Hey, FRIDAY!",
 * "hey friday" and "hey friday are you there" all match, while "they friday"
 * and "hey fred" do not. Pure Kotlin for unit tests.
 */
object WakePhraseMatcher {
    const val PHRASE = "hey friday"
    private val SEPARATORS = Regex("[^a-z0-9]+")

    fun normalize(transcript: String): String =
        transcript.lowercase(Locale.ROOT).replace(SEPARATORS, " ").trim()

    fun matches(transcript: String): Boolean {
        val normalized = normalize(transcript)
        if (normalized.isEmpty()) return false
        return normalized == PHRASE ||
            normalized.startsWith("$PHRASE ") ||
            normalized.contains(" $PHRASE ")
    }
}
