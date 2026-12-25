package com.friday.assistant.intents

/**
 * A deterministic, local shortcut handled before any model call.
 *
 * Quick intents need no API key, no loaded local model, and no network. The
 * parser returns null for every other message so the normal model path
 * handles it.
 */
sealed interface QuickIntent {
    /** "what time is it" and similar phrases. */
    data object TimeNow : QuickIntent

    /** "what's today's date" and similar phrases. */
    data object DateToday : QuickIntent

    /** "open settings" and similar phrases. */
    data object OpenSettings : QuickIntent

    /** "open youtube" and similar phrases. */
    data object OpenYouTube : QuickIntent

    /** "open example.com" / "open https://example.com/path". */
    data class OpenUrl(val url: String) : QuickIntent

    /** "search for cats", "google cats", "look up cats". */
    data class WebSearch(val query: String) : QuickIntent

    /** Simple arithmetic evaluated safely; [value] is the computed result. */
    data class Calculate(val expression: String, val value: Double) : QuickIntent

    /** "remember that ..." writes [content] to the manual memory store. */
    data class Remember(val content: String) : QuickIntent
}
