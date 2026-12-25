package com.friday.assistant.intents

import java.net.URLEncoder
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure reply text for deterministic quick intents. Kept separate from the
 * ViewModel so wording is unit-testable without Android.
 */
object QuickIntentReplies {
    const val MEMORY_DISABLED_IN_INCOGNITO = "Memory commands are off in incognito chats."

    fun time(now: ZonedDateTime, locale: Locale = Locale.getDefault()): String =
        "It's ${DateTimeFormatter.ofPattern("h:mm a", locale).format(now)}."

    fun date(now: ZonedDateTime, locale: Locale = Locale.getDefault()): String =
        "Today is ${DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", locale).format(now)}."

    fun math(expression: String, value: Double): String =
        "$expression = ${MathEvaluator.format(value)}"

    fun memorySaved(content: String): String {
        val trimmed = content.trim()
        val preview = if (trimmed.length > 160) trimmed.take(160) + "..." else trimmed
        return "Saved to memory: $preview"
    }

    fun opening(intent: QuickIntent): String = when (intent) {
        QuickIntent.OpenSettings -> "Opening Settings."
        QuickIntent.OpenYouTube -> "Opening YouTube."
        is QuickIntent.OpenUrl -> "Opening ${displayUrl(intent.url)}."
        is QuickIntent.WebSearch -> "Searching the web for \"${intent.query}\"."
        else -> ""
    }

    fun openFailed(intent: QuickIntent): String = when (intent) {
        QuickIntent.OpenSettings -> "Could not open Settings."
        QuickIntent.OpenYouTube -> "YouTube is not installed on this device."
        is QuickIntent.OpenUrl -> "Could not open that link. Check that a browser is installed."
        is QuickIntent.WebSearch -> "Could not open a browser for the search."
        else -> "Could not open that."
    }

    fun searchUrl(query: String): String {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")
        return "https://www.google.com/search?q=$encoded"
    }

    private fun displayUrl(url: String): String =
        if (url.length > 120) url.take(120) + "..." else url
}
