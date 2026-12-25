package com.friday.assistant.intents

import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class QuickIntentRepliesTest {

    private fun utc(year: Int, month: Int, day: Int, hour: Int, minute: Int): ZonedDateTime =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, ZoneOffset.UTC)

    @Test
    fun timeReplyFormatsClock() {
        assertEquals("It's 3:05 PM.", QuickIntentReplies.time(utc(2026, 12, 25, 15, 5), Locale.US))
        assertEquals("It's 12:00 AM.", QuickIntentReplies.time(utc(2026, 12, 25, 0, 0), Locale.US))
        assertEquals("It's 12:00 PM.", QuickIntentReplies.time(utc(2026, 12, 25, 12, 0), Locale.US))
        assertEquals("It's 9:07 AM.", QuickIntentReplies.time(utc(2026, 12, 25, 9, 7), Locale.US))
    }

    @Test
    fun dateReplyFormatsDate() {
        assertEquals(
            "Today is Friday, 25 December 2026.",
            QuickIntentReplies.date(utc(2026, 12, 25, 15, 5), Locale.US)
        )
        assertEquals(
            "Today is Thursday, 1 January 2026.",
            QuickIntentReplies.date(utc(2026, 1, 1, 0, 0), Locale.US)
        )
    }

    @Test
    fun mathReplyUsesFormattedNumber() {
        assertEquals("2 + 2 = 4", QuickIntentReplies.math("2 + 2", 4.0))
        assertEquals("10 / 4 = 2.5", QuickIntentReplies.math("10 / 4", 2.5))
        assertEquals("0.1 + 0.2 = 0.3", QuickIntentReplies.math("0.1 + 0.2", 0.1 + 0.2))
    }

    @Test
    fun memorySavedShowsContent() {
        assertEquals("Saved to memory: I like green tea", QuickIntentReplies.memorySaved("I like green tea"))
    }

    @Test
    fun memorySavedShortensLongContent() {
        val long = "x".repeat(200)
        assertEquals("Saved to memory: " + "x".repeat(160) + "...", QuickIntentReplies.memorySaved(long))
    }

    @Test
    fun openingRepliesForLaunchIntents() {
        assertEquals("Opening Settings.", QuickIntentReplies.opening(QuickIntent.OpenSettings))
        assertEquals("Opening YouTube.", QuickIntentReplies.opening(QuickIntent.OpenYouTube))
        assertEquals(
            "Opening https://example.com.",
            QuickIntentReplies.opening(QuickIntent.OpenUrl("https://example.com"))
        )
        assertEquals(
            "Searching the web for \"cats\".",
            QuickIntentReplies.opening(QuickIntent.WebSearch("cats"))
        )
    }

    @Test
    fun openFailedRepliesForLaunchIntents() {
        assertEquals("Could not open Settings.", QuickIntentReplies.openFailed(QuickIntent.OpenSettings))
        assertEquals(
            "YouTube is not installed on this device.",
            QuickIntentReplies.openFailed(QuickIntent.OpenYouTube)
        )
        assertEquals(
            "Could not open that link. Check that a browser is installed.",
            QuickIntentReplies.openFailed(QuickIntent.OpenUrl("https://example.com"))
        )
        assertEquals(
            "Could not open a browser for the search.",
            QuickIntentReplies.openFailed(QuickIntent.WebSearch("cats"))
        )
    }

    @Test
    fun searchUrlEncodesQuery() {
        assertEquals(
            "https://www.google.com/search?q=a%20b%26c",
            QuickIntentReplies.searchUrl("a b&c")
        )
        assertEquals(
            "https://www.google.com/search?q=c%2B%2B%20tips",
            QuickIntentReplies.searchUrl("c++ tips")
        )
        assertEquals(
            "https://www.google.com/search?q=padded%20query",
            QuickIntentReplies.searchUrl("  padded query  ")
        )
    }

    @Test
    fun memoryDisabledMessageForIncognito() {
        assertEquals(
            "Memory commands are off in incognito chats.",
            QuickIntentReplies.MEMORY_DISABLED_IN_INCOGNITO
        )
    }
}
