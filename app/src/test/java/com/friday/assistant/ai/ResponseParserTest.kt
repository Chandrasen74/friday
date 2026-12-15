package com.friday.assistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

class ResponseParserTest {
    private class CountingInputStream(
        private val totalBytes: Int,
        private val chunkSize: Int
    ) : InputStream() {
        var bytesHandedOut = 0
            private set
        private var remaining = totalBytes

        override fun read(): Int {
            if (remaining <= 0) return -1
            remaining -= 1
            bytesHandedOut += 1
            return 0
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (remaining <= 0) return -1
            val count = minOf(length, chunkSize, remaining)
            remaining -= count
            bytesHandedOut += count
            return count
        }
    }

    private fun truncationMarker(limit: Int): String =
        "\n[response truncated at $limit characters]"

    private fun assertRecognizedBranch(body: String, limit: Int, expectedPrefix: String = "A") {
        val parsed = ResponseParser.parse(body, limit)
        val marker = truncationMarker(limit)
        assertTrue("Expected prefix '$expectedPrefix' in '$parsed'", parsed.startsWith(expectedPrefix))
        assertTrue("Unexpected length ${parsed.length}", parsed.length <= limit + marker.length)
        assertTrue("Expected truncation marker in '$parsed'", parsed.endsWith(marker))
    }

    @Test
    fun readBounded_readsSmallPayloadAndRejectsOversizedPayload() {
        val sentinel = "FRIDAY_CLIP_SENTINEL_7F3A"
        assertEquals(
            sentinel,
            ResponseParser.readBounded(ByteArrayInputStream(sentinel.toByteArray(Charsets.UTF_8)))
        )

        val error = assertThrows(ResponseParser.ResponseTooLargeException::class.java) {
            ResponseParser.readBounded(
                ByteArrayInputStream("A".repeat(100).toByteArray(Charsets.UTF_8)),
                maxBytes = 16
            )
        }
        assertEquals(16, error.limit)
        assertTrue(error.message.orEmpty().contains("16"))
        assertEquals(2 * 1024 * 1024, ResponseParser.MAX_RESPONSE_BYTES)
    }

    @Test
    fun parse_capsEveryRecognizedJsonBranch() {
        val payload = "A".repeat(500)
        val bodies = listOf(
            "{\"choices\":[{\"message\":{\"content\":\"$payload\"}}]}",
            "{\"choices\":[{\"text\":\"$payload\"}]}",
            "{\"message\":{\"content\":\"$payload\"}}",
            "{\"response\":\"$payload\"}",
            "{\"output_text\":\"$payload\"}",
            "{\"text\":\"$payload\"}",
            "{\"result\":\"$payload\"}",
            "{\"answer\":\"$payload\"}",
            "{\"generated_text\":\"$payload\"}",
            "{\"content\":[{\"type\":\"text\",\"text\":\"$payload\"}]}",
            "{\"output\":[{\"text\":\"$payload\"}]}",
            "{\"data\":{\"text\":\"$payload\"}}",
            "{\"data\":{\"content\":\"$payload\"}}",
            "{\"data\":[{\"text\":\"$payload\"}]}"
        )

        bodies.forEach { body ->
            assertRecognizedBranch(body, limit = 100)
        }
    }

    @Test
    fun parse_capsRecognizedJsonAtDefaultLimit() {
        val payload = "A".repeat(ResponseParser.MAX_RECOGNIZED_CHARS + 500)
        val body = "{\"choices\":[{\"message\":{\"content\":\"$payload\"}}]}"
        assertRecognizedBranch(body, limit = ResponseParser.MAX_RECOGNIZED_CHARS)
    }

    @Test
    fun parse_capsJoinedAndCumulativeSseResponses() {
        val joined = listOf(
            "data: {\"response\":\"${"A".repeat(80)}\"}",
            "data: {\"response\":\"${"B".repeat(80)}\"}",
            "data: {\"response\":\"${"C".repeat(80)}\"}"
        ).joinToString("\n")
        assertRecognizedBranch(joined, limit = 100)

        val cumulative = listOf(
            "data: {\"choices\":[{\"message\":{\"content\":\"${"A".repeat(60)}\"}}]}",
            "data: {\"choices\":[{\"message\":{\"content\":\"${"A".repeat(120)}\"}}]}"
        ).joinToString("\n")
        assertRecognizedBranch(cumulative, limit = 100)
    }

    @Test
    fun parseStrictKeepsLastNonPrefixCumulativeMessageSnapshot() {
        val body = listOf(
            "data: {\"choices\":[{\"message\":{\"content\":\"draft\"}}]}",
            "data: {\"choices\":[{\"message\":{\"content\":\"final\"}}]}",
            "data: [DONE]"
        ).joinToString("\n")

        assertEquals("final", ResponseParser.parseStrict(body))
        assertEquals("final", ResponseParser.parse(body))
    }

    @Test
    fun parseConcatenatesIncrementalGenericTextEvents() {
        val body = listOf(
            "data: {\"text\":\"Hel\"}",
            "data: {\"text\":\"lo\"}",
            "data: [DONE]"
        ).joinToString("\n")

        assertEquals("Hello", ResponseParser.parseStrict(body))
        assertEquals("Hello", ResponseParser.parse(body))
    }

    @Test
    fun parseDoesNotOverrideExactDeltaConcatenationWithGenericText() {
        val body = listOf(
            "data: {\"choices\":[{\"delta\":{\"content\":\"Hel\"}}]}",
            "data: {\"choices\":[{\"delta\":{\"content\":\"lo\"}}]}",
            "data: {\"text\":\"Generic text snapshot\"}",
            "data: [DONE]"
        ).joinToString("\n")

        assertEquals("Hello", ResponseParser.parseStrict(body))
        assertEquals("Hello", ResponseParser.parse(body))
    }

    @Test
    fun parsePrefersFinalCumulativeSseContentOverDeltaPrefix() {
        val body = listOf(
            "data: {\"choices\":[{\"delta\":{\"content\":\"Hel\"}}]}",
            "data: {\"choices\":[{\"message\":{\"content\":\"Hello world\"}}]}",
            "data: [DONE]"
        ).joinToString("\n")

        assertEquals("Hello world", ResponseParser.parseStrict(body))
        assertEquals("Hello world", ResponseParser.parse(body))
    }

    @Test
    fun parseKeepsDeltaAfterAuthoritativeMessageSnapshot() {
        val body = listOf(
            "data: {\"choices\":[{\"message\":{\"content\":\"Hello\"}}]}",
            "data: {\"choices\":[{\"delta\":{\"content\":\" world\"}}]}",
            "data: [DONE]"
        ).joinToString("\n")

        assertEquals("Hello world", ResponseParser.parseStrict(body))
        assertEquals("Hello world", ResponseParser.parse(body))
    }

    @Test
    fun parseStrictPrefersFinalCumulativeSseContentWhenBothAppearInOneEvent() {
        val body = listOf(
            "data: {\"choices\":[{\"delta\":{\"content\":\"Hel\"},\"message\":{\"content\":\"Hello world\"}}]}",
            "data: [DONE]"
        ).joinToString("\n")

        assertEquals("Hello world", ResponseParser.parseStrict(body))
        assertEquals("Hello world", ResponseParser.parse(body))
    }

    @Test
    fun parse_capsUnknownJsonAndPlainTextFallbacks() {
        val unknownJson = "{\"unknown\":\"${"A".repeat(2000)}\"}"
        val plainText = "A".repeat(2000)
        val marker = truncationMarker(ResponseParser.FALLBACK_CHARS)

        val unknownParsed = ResponseParser.parse(unknownJson)
        assertTrue(unknownParsed.startsWith("{"))
        assertTrue(unknownParsed.length <= ResponseParser.FALLBACK_CHARS + marker.length)
        assertTrue(unknownParsed.endsWith(marker))

        val plainParsed = ResponseParser.parse(plainText)
        assertTrue(plainParsed.startsWith("A"))
        assertTrue(plainParsed.length <= ResponseParser.FALLBACK_CHARS + marker.length)
        assertTrue(plainParsed.endsWith(marker))
        assertEquals(1200, ResponseParser.FALLBACK_CHARS)
    }

    @Test
    fun extractError_capsOversizedErrorPayload() {
        val body = "{\"error\":{\"message\":\"${"E".repeat(1000)}\"}}"
        val parsed = ResponseParser.extractError(body)
        val marker = truncationMarker(ResponseParser.MAX_ERROR_CHARS)

        assertTrue(parsed.startsWith("E"))
        assertTrue(parsed.length <= ResponseParser.MAX_ERROR_CHARS + marker.length)
        assertTrue(parsed.endsWith(marker))
        assertEquals(300, ResponseParser.MAX_ERROR_CHARS)
    }

    @Test
    fun readBounded_throwsBeforeConsumingTheWholeStreamWhenLimitIsExceeded() {
        val totalBytes = 64
        val stream = CountingInputStream(totalBytes = totalBytes, chunkSize = 24)

        val error = assertThrows(ResponseParser.ResponseTooLargeException::class.java) {
            ResponseParser.readBounded(stream, maxBytes = 16)
        }

        assertEquals(16, error.limit)
        assertEquals(24, stream.bytesHandedOut)
        assertTrue(stream.bytesHandedOut < totalBytes)
    }

    @Test
    fun parseExcludesReasoningOnlyJsonAndSseFallbacks() {
        val sentinel = "FRIDAY_REASONING_SENTINEL"
        val json = """
            {
              "choices": [
                {
                  "message": {
                    "content": null,
                    "reasoning_content": "$sentinel"
                  },
                  "finish_reason": "length"
                }
              ]
            }
        """.trimIndent()
        val sse = listOf(
            "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"$sentinel\"}}]}",
            "data: [DONE]"
        ).joinToString("\n")

        val parsedJson = ResponseParser.parse(json)
        val parsedSse = ResponseParser.parse(sse)

        assertEquals("", parsedJson)
        assertEquals("", parsedSse)
        assertFalse(parsedJson.contains(sentinel))
        assertFalse(parsedSse.contains(sentinel))
    }

    @Test
    fun parsePrefersVisibleContentAlongsideReasoning() {
        val sentinel = "FRIDAY_REASONING_SENTINEL"
        val json = """
            {
              "choices": [
                {
                  "message": {
                    "content": "Visible answer",
                    "reasoning_content": "$sentinel"
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = ResponseParser.parse(json)

        assertEquals("Visible answer", parsed)
        assertFalse(parsed.contains(sentinel))
    }

    @Test
    fun parseJoinsPlainTextSseBlocksWithNewline() {
        val body = listOf(
            "data: First line",
            "",
            "data: Second line"
        ).joinToString("\n")

        assertEquals("First line\nSecond line", ResponseParser.parse(body))
    }

    @Test
    fun parsePreservesWhitespaceOnlyPlainTextSseDataLine() {
        val body = listOf(
            "data: First line",
            "data:   ",
            "data: Second line"
        ).joinToString("\n")

        val expected = "First line\n  \nSecond line"
        assertEquals(expected, ResponseParser.parse(body))
        assertEquals(expected, ResponseParser.parseStrict(body))
    }

    @Test
    fun parseStrictAcceptsPlainTextSseBlocks() {
        val body = listOf(
            "data: First line",
            "",
            "data: Second line"
        ).joinToString("\n")

        assertEquals("First line\nSecond line", ResponseParser.parseStrict(body))
    }

    @Test
    fun parseStrictAcceptsPlainTextAndEveryRecognizedJsonBranch() {
        assertEquals("plain response", ResponseParser.parseStrict("  plain response  "))

        val payload = "recognized response"
        val bodies = listOf(
            "{\"choices\":[{\"message\":{\"content\":\"$payload\"}}]}",
            "{\"choices\":[{\"text\":\"$payload\"}]}",
            "{\"message\":{\"content\":\"$payload\"}}",
            "{\"response\":\"$payload\"}",
            "{\"output_text\":\"$payload\"}",
            "{\"text\":\"$payload\"}",
            "{\"result\":\"$payload\"}",
            "{\"answer\":\"$payload\"}",
            "{\"generated_text\":\"$payload\"}",
            "{\"content\":[{\"type\":\"text\",\"text\":\"$payload\"}]}",
            "{\"output\":[{\"text\":\"$payload\"}]}",
            "{\"data\":{\"text\":\"$payload\"}}",
            "{\"data\":{\"content\":\"$payload\"}}",
            "{\"data\":[{\"text\":\"$payload\"}]}"
        )

        bodies.forEach { body ->
            assertEquals(payload, ResponseParser.parseStrict(body))
        }
    }

    @Test
    fun parseStrictExtractsNvidiaSseDeltaContentAndPrefersItOverReasoning() {
        val body = listOf(
            "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\",\"reasoning_content\":\"synthetic reasoning\"}}]}",
            "data: {\"choices\":[{\"delta\":{\"content\":\"PING\",\"reasoning_content\":\"synthetic final reasoning\"},\"finish_reason\":\"stop\"}]}",
            "data: [DONE]"
        ).joinToString("\n")

        val parsed = ResponseParser.parseStrict(body)

        assertEquals("PING", parsed)
        assertFalse(parsed.contains("synthetic reasoning"))
        assertFalse(parsed.contains("synthetic final reasoning"))
    }

    @Test
    fun parseStrictExtractsNvidiaNonStreamingContentAndIgnoresReasoning() {
        val body = """
            {
              "choices": [
                {
                  "message": {
                    "role": "assistant",
                    "content": "PING",
                    "reasoning_content": "synthetic reasoning"
                  },
                  "finish_reason": "stop"
                }
              ]
            }
        """.trimIndent()

        val parsed = ResponseParser.parseStrict(body)

        assertEquals("PING", parsed)
        assertFalse(parsed.contains("synthetic reasoning"))
    }

    @Test
    fun parseStrictJoinsNvidiaSseDeltaContentChunks() {
        val body = listOf(
            "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\"}}]}",
            "data: {\"choices\":[{\"delta\":{\"content\":\"PI\"}}]}",
            "data: {\"choices\":[{\"delta\":{\"content\":\"NG\"},\"finish_reason\":\"stop\"}]}",
            "data: [DONE]"
        ).joinToString("\n")

        assertEquals("PING", ResponseParser.parseStrict(body))
    }

    @Test
    fun parseStrictPreservesWhitespaceInSseDeltaChunks() {
        val body = listOf(
            "data: {\"choices\":[{\"delta\":{\"content\":\"Hello\"}}]}",
            "data: {\"choices\":[{\"delta\":{\"content\":\" world\"}}]}",
            "data: {\"choices\":[{\"delta\":{\"content\":\"!\"}}]}",
            "data: [DONE]"
        ).joinToString("\n")

        assertEquals("Hello world!", ResponseParser.parseStrict(body))
    }

    @Test
    fun parseStrictJoinsPrefixRelatedDeltaChunksWithoutTreatingThemAsCumulative() {
        val body = listOf(
            "data: {\"choices\":[{\"delta\":{\"content\":\"a\"}}]}",
            "data: {\"choices\":[{\"delta\":{\"content\":\"ab\"}}]}",
            "data: [DONE]"
        ).joinToString("\n")

        assertEquals("aab", ResponseParser.parseStrict(body))
        assertEquals("aab", ResponseParser.parse(body))
    }

    @Test
    fun parseConcatenatesPrefixRelatedLegacyTextEvents() {
        val body = listOf(
            "data: {\"text\":\"a\"}",
            "data: {\"text\":\"ab\"}",
            "data: [DONE]"
        ).joinToString("\n")

        assertEquals("aab", ResponseParser.parseStrict(body))
        assertEquals("aab", ResponseParser.parse(body))
    }

    @Test
    fun sseBlocksJoinMultipleDataLinesIntoOnePayloadAndKeepEventName() {
        val body = listOf(
            "event: message",
            "data: {\"choices\":[{\"delta\":",
            "data: {\"content\":\"Hello\"}}]}",
            ""
        ).joinToString("\n")

        val block = ResponseParser.sseBlocks(body).single()

        assertEquals("message", block.eventName)
        assertEquals(
            "{\"choices\":[{\"delta\":\n{\"content\":\"Hello\"}}]}",
            block.payload
        )
    }

    @Test
    fun parseStrictAcceptsJsonSplitAcrossDataLinesInOneSseEvent() {
        val body = listOf(
            "event: message",
            "data: {\"choices\":[{\"delta\":",
            "data: {\"content\":\"Hello world\"}}]}",
            ""
        ).joinToString("\n")

        assertEquals("Hello world", ResponseParser.parseStrict(body))
        assertEquals("Hello world", ResponseParser.parse(body))
    }

    @Test
    fun sseDataLinesRemoveOnlyOneOptionalLeadingSpace() {
        val body = listOf(
            "data: first line  ",
            "data:  second line"
        ).joinToString("\n")

        val block = ResponseParser.sseBlocks(body).single()

        assertEquals("first line  \n second line", block.payload)
    }

    @Test
    fun parsePreservesSseDataWhitespace() {
        val body = listOf(
            "data: first line  ",
            "data:  second line"
        ).joinToString("\n")

        assertEquals("first line  \n second line", ResponseParser.parse(body))
        assertEquals("first line  \n second line", ResponseParser.parseStrict(body))
    }

    @Test
    fun parsePreservesTrailingSseDataWhitespace() {
        val body = "data: answer  "

        assertEquals("answer  ", ResponseParser.parse(body))
        assertEquals("answer  ", ResponseParser.parseStrict(body))
    }

    @Test
    fun sseBlocksKeepSeparateEventsSeparateWhenEachHasOneDataLine() {
        val body = listOf(
            "data: {\"text\":\"Hel\"}",
            "",
            "data: {\"text\":\"lo\"}",
            "",
            "data: [DONE]"
        ).joinToString("\n")

        val blocks = ResponseParser.sseBlocks(body)

        assertEquals(3, blocks.size)
        assertEquals("{\"text\":\"Hel\"}", blocks[0].payload)
        assertEquals("{\"text\":\"lo\"}", blocks[1].payload)
        assertEquals("[DONE]", blocks[2].payload)
    }

    @Test
    fun parseRejectsWhitespacePrefixedFatalErrorAfterPartialSseContent() {
        val body = listOf(
            "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}]}",
            "data:    {\"error\":{\"message\":\"fatal\"}}",
            "data: [DONE]"
        ).joinToString("\n")

        assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parse(body)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parseStrict(body)
        }
    }

    @Test
    fun parseStrictRejectsPartialContentFollowedByFatalSseEvent() {
        val body = listOf(
            "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}]}",
            "data: {\"type\":\"server_error\",\"message\":\"synthetic fatal event\"}",
            "data: [DONE]"
        ).joinToString("\n")

        assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parseStrict(body)
        }
    }

    @Test
    fun parseRejectsFatalSseEventNameAlongsidePartialContent() {
        val bodies = listOf(
            listOf(
                "event: error",
                "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}]}"
            ).joinToString("\n"),
            listOf(
                "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}]}",
                "event: error"
            ).joinToString("\n"),
            "event: error"
        )

        bodies.forEach { body ->
            assertThrows(IllegalArgumentException::class.java) {
                ResponseParser.parseStrict(body)
            }
            assertThrows(IllegalArgumentException::class.java) {
                ResponseParser.parse(body)
            }
        }
    }

    @Test
    fun parseKeepsBenignSseEventContent() {
        listOf("message", "warning").forEach { eventName ->
            val body = listOf(
                "event: $eventName",
                "data: {\"choices\":[{\"delta\":{\"content\":\"Visible answer\"}}]}"
            ).joinToString("\n")

            assertEquals("Visible answer", ResponseParser.parseStrict(body))
            assertEquals("Visible answer", ResponseParser.parse(body))
        }
    }

    @Test
    fun parseStrictRejectsFatalFailureSeveritiesAlongsidePartialContent() {
        listOf("failed", "failure", "exception").forEach { severity ->
            val body = "data: {\"severity\":\"$severity\",\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}]}"

            assertThrows(IllegalArgumentException::class.java) {
                ResponseParser.parseStrict(body)
            }
        }
    }

    @Test
    fun parseStrictKeepsBenignSeveritiesAlongsidePartialContent() {
        listOf("warning", "warn", "info", "notice").forEach { severity ->
            val body = "data: {\"severity\":\"$severity\",\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}]}"

            assertEquals("Partial answer", ResponseParser.parseStrict(body))
        }
    }

    @Test
    fun parseStrictRejectsTopLevelServerErrorAlongsidePartialContent() {
        val body = "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}],\"type\":\"server_error\",\"message\":\"synthetic fatal event\"}"

        assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parseStrict(body)
        }
    }

    @Test
    fun parseStrictRejectsDetailSeverityErrorAlongsidePartialContent() {
        val body = "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}],\"detail\":{\"severity\":\"error\",\"message\":\"info\"}}"

        assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parseStrict(body)
        }
    }

    @Test
    fun parseStrictKeepsLastCumulativeMessageEvent() {
        val body = listOf(
            "data: {\"choices\":[{\"message\":{\"content\":\"Hello\"}}]}",
            "data: {\"choices\":[{\"message\":{\"content\":\"Hello world\"}}]}",
            "data: [DONE]"
        ).joinToString("\n")

        assertEquals("Hello world", ResponseParser.parseStrict(body))
    }

    @Test
    fun parseStrictRejectsStructuredReasoningContentPartWithoutLeakingIt() {
        val sentinel = "FRIDAY_REASONING_SENTINEL"
        val body = """
            {
              "choices": [
                {
                  "message": {
                    "content": [
                      {"type": "reasoning", "text": "$sentinel"}
                    ]
                  },
                  "finish_reason": "length"
                }
              ]
            }
        """.trimIndent()

        val error = assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parseStrict(body)
        }

        assertFalse(error.message.orEmpty().contains(sentinel))
    }

    @Test
    fun parseStrictUsesTextContentPartAndExcludesStructuredReasoningPart() {
        val sentinel = "FRIDAY_REASONING_SENTINEL"
        val body = """
            {
              "choices": [
                {
                  "message": {
                    "content": [
                      {"type": "reasoning", "text": "$sentinel"},
                      {"type": "text", "text": "Visible answer"}
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = ResponseParser.parseStrict(body)

        assertEquals("Visible answer", parsed)
        assertFalse(parsed.contains(sentinel))
    }

    @Test
    fun parseStrictRejectsNvidiaReasoningOnlyJsonWithoutLeakingReasoning() {
        val sentinel = "FRIDAY_REASONING_SENTINEL"
        val body = """
            {
              "choices": [
                {
                  "message": {
                    "content": null,
                    "reasoning_content": "$sentinel"
                  },
                  "finish_reason": "length"
                }
              ]
            }
        """.trimIndent()

        val error = assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parseStrict(body)
        }

        assertFalse(error.message.orEmpty().contains(sentinel))
    }

    @Test
    fun parseStrictRejectsNvidiaReasoningOnlySseWithoutLeakingReasoning() {
        val sentinel = "FRIDAY_REASONING_SENTINEL"
        val body = listOf(
            "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"$sentinel\"}}]}",
            "data: [DONE]"
        ).joinToString("\n")

        val error = assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parseStrict(body)
        }

        assertFalse(error.message.orEmpty().contains(sentinel))
    }

    @Test
    fun parseStrictRejectsUnknownAndMalformedJson() {
        assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parseStrict("{\"foo\":\"bar\"}")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parseStrict("{\"malformed\":")
        }
    }

    @Test
    fun parseStrictAcceptsNullErrorAndSuccessfulCode() {
        assertEquals(
            "ok",
            ResponseParser.parseStrict(
                "{\"error\":null,\"code\":0,\"msg\":\"ok\",\"response\":\"ok\"}"
            )
        )
    }

    @Test
    fun parseStrictRejectsCodeAndMessageErrorJson() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"

        assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parseStrict("{\"code\":500,\"msg\":\"$sentinel\"}")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parseStrict("{\"error_code\":500,\"error_message\":\"$sentinel\"}")
        }
    }

    @Test
    fun parseStrictRejectsFatalSseEventBeforeRecognizedSuccessEvent() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val body = listOf(
            "data: {\"foo\":\"bar\"}",
            "data: {\"code\":500,\"msg\":\"$sentinel\"}",
            "data: {\"choices\":[{\"message\":{\"content\":\"valid only\"}}]}"
        ).joinToString("\n")

        assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parseStrict(body)
        }
    }

    @Test
    fun parseStrictRejectsSseWithoutRecognizedSuccessEvent() {
        assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parseStrict("data: {\"foo\":\"bar\"}")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parseStrict("data: {\"malformed\":")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parseStrict("data: {\"code\":500,\"msg\":\"FRIDAY_REMOTE_ERROR_SENTINEL\"}")
        }
    }

    @Test
    fun parseStrictRejectsBomPrefixedUnknownJson() {
        assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parseStrict("\uFEFF{\"foo\":\"bar\"}")
        }
    }

    @Test
    fun parseStrictRejectsBomPrefixedUnknownOnlySse() {
        assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parseStrict("\uFEFFdata: {\"foo\":\"bar\"}\ndata: [DONE]")
        }
    }

    @Test
    fun parseStrictExtractsBomPrefixedRecognizedJson() {
        assertEquals(
            "recognized response",
            ResponseParser.parseStrict("\uFEFF{\"response\":\"recognized response\"}")
        )
    }

    @Test
    fun parseStrictExtractsBomPrefixedRecognizedSse() {
        assertEquals(
            "recognized response",
            ResponseParser.parseStrict("\uFEFFdata: {\"response\":\"recognized response\"}\ndata: [DONE]")
        )
    }

    @Test
    fun parseStrictExtractsBomPrefixedSsePayload() {
        assertEquals(
            "recognized response",
            ResponseParser.parseStrict("data: \uFEFF{\"response\":\"recognized response\"}")
        )
    }

    @Test
    fun parseStrictMixedSseWithNestedBomRejectsFatalEvent() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val body = listOf(
            "data: {\"foo\":\"bar\"}",
            "\uFEFFdata: {\"code\":500,\"msg\":\"$sentinel\"}",
            "\uFEFFdata: {\"response\":\"valid only\"}",
            "\uFEFFdata: [DONE]"
        ).joinToString("\n")

        assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parseStrict(body)
        }
    }

    @Test
    fun parseStrictRejectsBomPrefixedSseDoneOnly() {
        assertThrows(IllegalArgumentException::class.java) {
            ResponseParser.parseStrict("\uFEFFdata: [DONE]")
        }
    }
}
