package com.friday.assistant.data

import java.util.Locale

enum class ConversationMatchField {
    TITLE,
    MESSAGE
}

data class ConversationSearchResult(
    val sessionId: String,
    val title: String,
    val matchCount: Int,
    val snippet: String,
    val matchedField: ConversationMatchField
)

object ConversationSearch {
    const val MAX_QUERY_LENGTH = 120
    const val MAX_SNIPPET_LENGTH = 160

    fun searchConversations(
        sessions: List<ChatSession>,
        query: String,
        limit: Int = Int.MAX_VALUE
    ): List<ConversationSearchResult> {
        val boundedLimit = limit.coerceAtLeast(0)
        if (boundedLimit == 0) return emptyList()

        val normalizedQuery = query.trim().take(MAX_QUERY_LENGTH)
        if (normalizedQuery.isBlank()) {
            return sessions.asSequence()
                .filterNot { it.incognito }
                .take(boundedLimit)
                .map { session ->
                    ConversationSearchResult(
                        sessionId = session.id,
                        title = session.title,
                        matchCount = 0,
                        snippet = truncate(session.title, MAX_SNIPPET_LENGTH),
                        matchedField = ConversationMatchField.TITLE
                    )
                }
                .toList()
        }

        val results = mutableListOf<ConversationSearchResult>()
        for (session in sessions) {
            if (session.incognito) continue

            val titleMatches = countMatches(session.title, normalizedQuery)
            var messageMatches = 0
            var firstMatchedMessage: String? = null

            for (message in session.messages) {
                if (!isSearchableMessage(message)) continue
                val matches = countMatches(message.content, normalizedQuery)
                if (matches == 0) continue
                messageMatches += matches
                if (firstMatchedMessage == null) firstMatchedMessage = message.content
            }

            val totalMatches = titleMatches + messageMatches
            if (totalMatches == 0) continue

            val titleMatched = titleMatches > 0
            results += ConversationSearchResult(
                sessionId = session.id,
                title = session.title,
                matchCount = totalMatches,
                snippet = if (titleMatched) {
                    truncate(session.title, MAX_SNIPPET_LENGTH)
                } else {
                    snippetAround(firstMatchedMessage.orEmpty(), normalizedQuery, MAX_SNIPPET_LENGTH)
                },
                matchedField = if (titleMatched) ConversationMatchField.TITLE else ConversationMatchField.MESSAGE
            )
            if (results.size == boundedLimit) break
        }
        return results
    }

    private fun isSearchableMessage(message: ChatMessage): Boolean {
        if (message.role != ChatRole.USER && message.role != ChatRole.ASSISTANT) return false
        if (message.isStreaming || message.isError) return false
        val content = message.content.trim()
        return content.isNotBlank() && !content.equals("Thinking...", ignoreCase = true)
    }

    private fun countMatches(text: String, query: String): Int {
        if (text.isBlank() || query.isBlank()) return 0
        val haystack = text.lowercase(Locale.ROOT)
        val needle = query.lowercase(Locale.ROOT)
        var count = 0
        var index = haystack.indexOf(needle)
        while (index >= 0) {
            count++
            index = haystack.indexOf(needle, index + needle.length)
        }
        return count
    }

    private fun snippetAround(text: String, query: String, maxLength: Int): String {
        if (text.isBlank()) return ""
        val matchIndex = text.indexOf(query, ignoreCase = true)
        if (matchIndex < 0) return truncate(text, maxLength)

        val context = 40
        val start = (matchIndex - context).coerceAtLeast(0)
        val end = (matchIndex + query.length + context).coerceAtMost(text.length)
        val prefix = if (start > 0) "..." else ""
        val suffix = if (end < text.length) "..." else ""
        val core = text.substring(start, end)
            .split(' ', '\n', '\r', '\t')
            .filter { it.isNotBlank() }
            .joinToString(" ")
        return truncate(prefix + core + suffix, maxLength)
    }

    private fun truncate(text: String, maxLength: Int): String {
        if (maxLength <= 0) return ""
        if (text.length <= maxLength) return text
        if (maxLength <= 3) return text.take(maxLength)
        return text.take(maxLength - 3) + "..."
    }
}
