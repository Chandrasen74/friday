package com.friday.assistant.intents

import java.util.Locale

/**
 * Parses a chat message into a [QuickIntent] when the message is a
 * deterministic shortcut. Returns null for everything else so the normal
 * model path handles it.
 *
 * Supported forms (case-insensitive, leading, trailing, and repeated spaces
 * ignored, trailing punctuation ignored for phrase matches):
 * - Time: "time", "what time is it", "what's the time", "current time"
 * - Date: "date", "today's date", "what is today's date", "what day is today"
 * - Settings: "open settings", "open the settings app", "launch settings"
 * - YouTube: "open youtube", "open the youtube app", "launch youtube"
 * - URL: "open https://example.com", "open example.com", "go to example.com/path"
 * - Web search: "search for X", "search the web for X", "web search X",
 *   "google X", "look up X", "search online for X"
 * - Math: "2+2", "what is 12 * 7", "calculate (3 + 4) * 5", "15% of 200"
 * - Memory: "remember that X", "remember: X", "please remember that X",
 *   "remember this: X"
 *
 * Pure Kotlin (no Android types) so parsing is unit-testable.
 */
object QuickIntentParser {

    private const val MAX_REMEMBER_CHARS = 1000
    private const val MAX_MATH_CHARS = 60
    private const val MAX_URL_CHARS = 2048
    private const val MAX_SEARCH_QUERY_CHARS = 400

    private val TIME_PHRASES = setOf(
        "time",
        "current time",
        "what time is it",
        "what time is it now",
        "what's the time",
        "whats the time",
        "what is the time",
        "what's the current time",
        "whats the current time",
        "what is the current time",
        "tell me the time"
    )

    private val DATE_PHRASES = setOf(
        "date",
        "today's date",
        "todays date",
        "what's today's date",
        "whats today's date",
        "what is today's date",
        "what's the date",
        "whats the date",
        "what is the date",
        "what's the date today",
        "whats the date today",
        "what is the date today",
        "what day is it",
        "what day is it today",
        "what day is today",
        "what is today's day"
    )

    private val OPEN_SETTINGS_PHRASES = setOf(
        "open settings",
        "open the settings",
        "open settings app",
        "open the settings app",
        "launch settings",
        "launch the settings app",
        "open phone settings",
        "open system settings"
    )

    private val OPEN_YOUTUBE_PHRASES = setOf(
        "open youtube",
        "open youtube app",
        "open the youtube app",
        "launch youtube",
        "launch the youtube app"
    )

    private val REMEMBER_PATTERN = Regex(
        "^(?:please\\s+)?remember\\s*(?::|that\\s+|this\\s*:)\\s*(.+)$",
        RegexOption.IGNORE_CASE
    )

    private val URL_PREFIXES = listOf("open ", "go to ", "visit ")

    private val DOMAIN_PATTERN = Regex(
        "^[a-zA-Z0-9]([a-zA-Z0-9-]*[a-zA-Z0-9])?(\\.[a-zA-Z0-9]([a-zA-Z0-9-]*[a-zA-Z0-9])?)+(:\\d{1,5})?([/?#]\\S*)?$"
    )

    private val SEARCH_PREFIXES = listOf(
        "search the web for ",
        "search online for ",
        "web search for ",
        "web search ",
        "search for ",
        "look up ",
        "google "
    )

    private val MATH_LEAD_INS = listOf(
        "what is ",
        "what's ",
        "whats ",
        "calculate ",
        "compute ",
        "solve ",
        "evaluate ",
        "how much is "
    )

    private val PERCENT_OF_PATTERN = Regex(
        "^(\\d+(?:\\.\\d+)?)\\s*%\\s*of\\s+(\\d+(?:\\.\\d+)?)$",
        RegexOption.IGNORE_CASE
    )

    private val MATH_CHARS_PATTERN = Regex("^[0-9+\\-*/%^().\\s]+$")
    private val BINARY_OP_PATTERN = Regex("[0-9)]\\s*[+\\-*/%^]")
    private val WHITESPACE_PATTERN = Regex("\\s+")

    fun parse(prompt: String): QuickIntent? {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) return null

        REMEMBER_PATTERN.matchEntire(trimmed)?.let { match ->
            val content = match.groupValues[1].trim()
            if (content.isNotEmpty()) {
                return QuickIntent.Remember(content.take(MAX_REMEMBER_CHARS))
            }
        }

        val normalized = normalize(trimmed)
        when (normalized) {
            in TIME_PHRASES -> return QuickIntent.TimeNow
            in DATE_PHRASES -> return QuickIntent.DateToday
            in OPEN_SETTINGS_PHRASES -> return QuickIntent.OpenSettings
            in OPEN_YOUTUBE_PHRASES -> return QuickIntent.OpenYouTube
        }

        parseOpenUrl(trimmed)?.let { return it }
        parseWebSearch(trimmed)?.let { return it }
        parseMath(trimmed)?.let { return it }
        return null
    }

    private fun normalize(text: String): String =
        text.lowercase(Locale.ROOT)
            .replace('\u2019', '\'')
            .trim()
            .trimEnd('?', '!', '.')
            .replace(WHITESPACE_PATTERN, " ")
            .trim()

    private fun parseOpenUrl(text: String): QuickIntent.OpenUrl? {
        val lower = text.lowercase(Locale.ROOT)
        val prefix = URL_PREFIXES.firstOrNull { lower.startsWith(it) } ?: return null
        val target = text.substring(prefix.length).trim().trimEnd('.', '!')
        if (target.isEmpty() || target.any { it.isWhitespace() }) return null
        if (target.length > MAX_URL_CHARS) return null
        val lowerTarget = target.lowercase(Locale.ROOT)
        val url = when {
            lowerTarget.startsWith("https://") || lowerTarget.startsWith("http://") -> target
            lowerTarget.startsWith("www.") -> "https://$target"
            DOMAIN_PATTERN.matches(target) -> "https://$target"
            else -> return null
        }
        val host = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        if (host.isBlank() || (!host.contains('.') && host != "localhost")) return null
        return QuickIntent.OpenUrl(url)
    }

    private fun parseWebSearch(text: String): QuickIntent.WebSearch? {
        val lower = text.lowercase(Locale.ROOT)
        val prefix = SEARCH_PREFIXES.firstOrNull { lower.startsWith(it) } ?: return null
        val query = text.substring(prefix.length).trim().trimEnd('?', '!', '.').trim()
        if (query.isEmpty()) return null
        return QuickIntent.WebSearch(query.take(MAX_SEARCH_QUERY_CHARS))
    }

    private fun parseMath(text: String): QuickIntent.Calculate? {
        val cleaned = stripMathLeadIn(text.trim())
            .trimEnd('?', '!', '.', '=')
            .trim()
        if (cleaned.isEmpty() || cleaned.length > MAX_MATH_CHARS) return null

        PERCENT_OF_PATTERN.matchEntire(cleaned)?.let { match ->
            val percent = match.groupValues[1].toDoubleOrNull() ?: return null
            val base = match.groupValues[2].toDoubleOrNull() ?: return null
            val value = (percent * base) / 100.0
            if (!value.isFinite()) return null
            return QuickIntent.Calculate(cleaned.replace(WHITESPACE_PATTERN, " "), value)
        }

        if (!MATH_CHARS_PATTERN.matches(cleaned)) return null
        if (!cleaned.any { it.isDigit() }) return null
        if (!BINARY_OP_PATTERN.containsMatchIn(cleaned)) return null
        val value = MathEvaluator.evaluate(cleaned) ?: return null
        return QuickIntent.Calculate(cleaned.replace(WHITESPACE_PATTERN, " "), value)
    }

    private fun stripMathLeadIn(text: String): String {
        val lower = text.lowercase(Locale.ROOT).replace('\u2019', '\'')
        val prefix = MATH_LEAD_INS.firstOrNull { lower.startsWith(it) } ?: return text
        return text.substring(prefix.length)
    }
}
