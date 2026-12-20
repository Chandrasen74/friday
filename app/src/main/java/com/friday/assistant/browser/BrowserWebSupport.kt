package com.friday.assistant.browser

/**
 * Pure-JVM utilities for WebView-backed browser execution.
 * No Android framework dependencies; suitable for unit testing on JVM.
 */
object BrowserJs {

    /**
     * Returns a safely escaped JSON/JS string literal INCLUDING surrounding quotes.
     * Escapes: " -> \", \ -> \\, newline -> \n, CR -> \r, tab -> \t, backspace -> \b, formfeed -> \f.
     * Other chars < 0x20 -> \u00XX (4 hex digits). Everything else passes through unchanged
     * (including Unicode and emoji surrogates).
     */
    fun quote(value: String): String {
        val sb = StringBuilder(value.length + 16)
        sb.append('"')
        for (i in 0 until value.length) {
            val c = value[i]
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\u0008' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> {
                    val code = c.toInt()
                    if (code < 0x20) {
                        sb.append(String.format("\\u%04x", code))
                    } else {
                        sb.append(c)
                    }
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }
}

object BrowserUrlGuard {

    /**
     * Validates that [url] is an http or https URL with a non-empty host.
     * Trims input; returns false if empty, contains whitespace, control chars, or backslash.
     * Returns true iff starts with http:// or https:// (case-insensitive) AND has a non-empty
     * host character after the scheme (the character after :// exists and is not /, ?, #).
     */
    fun isHttpUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false

        // Reject any whitespace (space), control char, or backslash in trimmed string
        for (i in 0 until trimmed.length) {
            val c = trimmed[i]
            if (c <= ' ' || c == '\\') return false
        }

        val lower = trimmed.lowercase()
        val schemeEnd: Int
        if (lower.startsWith("http://")) {
            schemeEnd = 7
        } else if (lower.startsWith("https://")) {
            schemeEnd = 8
        } else {
            return false
        }

        // Must have at least one host character after :// that is not /, ?, #
        if (schemeEnd >= trimmed.length) return false
        val firstHostChar = trimmed[schemeEnd]
        return firstHostChar != '/' && firstHostChar != '?' && firstHostChar != '#'
    }

    /**
     * Returns true if [url] is a WebView error page (chrome-error:// scheme).
     * Trims input and matches case-insensitively.
     */
    fun isErrorPageUrl(url: String?): Boolean {
        return url?.trim()?.startsWith("chrome-error://", ignoreCase = true) == true
    }
}