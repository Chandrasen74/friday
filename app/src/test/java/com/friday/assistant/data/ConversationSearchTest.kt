package com.friday.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationSearchTest {
    @Test
    fun blankQuery_returnsNormalSessionsInExistingOrder() {
        val sessions = listOf(
            ChatSession(id = "normal-a", title = "Alpha"),
            ChatSession(id = "incognito", title = "Hidden", incognito = true),
            ChatSession(id = "normal-b", title = "Beta")
        )

        val results = ConversationSearch.searchConversations(sessions, "   ")

        assertEquals(listOf("normal-a", "normal-b"), results.map { it.sessionId })
        assertTrue(results.all { it.matchCount == 0 })
    }

    @Test
    fun titleAndMessageMatchesAreCaseInsensitive() {
        val sessions = listOf(
            ChatSession(id = "title", title = "Project Sentinel"),
            ChatSession(
                id = "message",
                title = "Other",
                messages = listOf(
                    ChatMessage(role = ChatRole.USER, content = "A synthetic SENTINEL value")
                )
            )
        )

        val titleResult = ConversationSearch.searchConversations(sessions, "sentinel").single { it.sessionId == "title" }
        val messageResult = ConversationSearch.searchConversations(sessions, "sentinel").single { it.sessionId == "message" }

        assertEquals(ConversationMatchField.TITLE, titleResult.matchedField)
        assertEquals(ConversationMatchField.MESSAGE, messageResult.matchedField)
        assertTrue(messageResult.snippet.contains("SENTINEL", ignoreCase = true))
    }

    @Test
    fun matchCountIncludesRepeatedTitleAndMessageMatches() {
        val session = ChatSession(
            id = "counted",
            title = "Sentinel Sentinel",
            messages = listOf(
                ChatMessage(role = ChatRole.USER, content = "sentinel and SENTINEL"),
                ChatMessage(role = ChatRole.ASSISTANT, content = "sentinel")
            )
        )

        val result = ConversationSearch.searchConversations(listOf(session), "sentinel").single()

        assertEquals(5, result.matchCount)
    }

    @Test
    fun matchCountCombinesTitleAndMessageMatches() {
        val session = ChatSession(
            id = "combined",
            title = "Sentinel title",
            messages = listOf(
                ChatMessage(role = ChatRole.USER, content = "Sentinel message and sentinel again")
            )
        )

        val result = ConversationSearch.searchConversations(listOf(session), "sentinel").single()

        assertEquals(3, result.matchCount)
        assertEquals(ConversationMatchField.TITLE, result.matchedField)
    }

    @Test
    fun contentSearchSkipsStreamingErrorBlankSystemAndPlaceholderMessages() {
        val session = ChatSession(
            id = "filtered",
            title = "Safe title",
            messages = listOf(
                ChatMessage(role = ChatRole.USER, content = "sentinel user"),
                ChatMessage(role = ChatRole.ASSISTANT, content = "sentinel assistant"),
                ChatMessage(role = ChatRole.ASSISTANT, content = "sentinel streaming", isStreaming = true),
                ChatMessage(role = ChatRole.ASSISTANT, content = "sentinel error", isError = true),
                ChatMessage(role = ChatRole.USER, content = "   "),
                ChatMessage(role = ChatRole.SYSTEM, content = "sentinel system"),
                ChatMessage(role = ChatRole.ASSISTANT, content = "Thinking...")
            )
        )

        val result = ConversationSearch.searchConversations(listOf(session), "sentinel").single()

        assertEquals(2, result.matchCount)
    }

    @Test
    fun snippetIsCenteredOnFirstMatchAndBounded() {
        val content = "prefix ".repeat(20) + "SENTINEL " + "suffix ".repeat(40)
        val session = ChatSession(
            id = "snippet",
            title = "Snippet",
            messages = listOf(ChatMessage(role = ChatRole.USER, content = content))
        )

        val result = ConversationSearch.searchConversations(listOf(session), "sentinel").single()

        assertTrue(result.snippet.contains("SENTINEL"))
        assertTrue(result.snippet.length <= ConversationSearch.MAX_SNIPPET_LENGTH)
    }

    @Test
    fun queryIsTrimmedAndBounded() {
        val boundedNeedle = "A".repeat(ConversationSearch.MAX_QUERY_LENGTH)
        val session = ChatSession(
            id = "bounded",
            title = boundedNeedle,
            messages = emptyList()
        )

        val result = ConversationSearch.searchConversations(listOf(session), "  $boundedNeedle extra  ")

        assertEquals("bounded", result.single().sessionId)
    }

    @Test
    fun messageSearchExcludesIncognitoSessions() {
        val sessions = listOf(
            ChatSession(
                id = "private",
                title = "Private",
                messages = listOf(ChatMessage(role = ChatRole.USER, content = "SENTINEL private content")),
                incognito = true
            )
        )

        assertTrue(ConversationSearch.searchConversations(sessions, "sentinel").isEmpty())
    }

    @Test
    fun noMatchReturnsEmptyList() {
        val session = ChatSession(
            id = "no-match",
            title = "Different",
            messages = listOf(ChatMessage(role = ChatRole.USER, content = "Other content"))
        )

        assertTrue(ConversationSearch.searchConversations(listOf(session), "absent").isEmpty())
    }
}
