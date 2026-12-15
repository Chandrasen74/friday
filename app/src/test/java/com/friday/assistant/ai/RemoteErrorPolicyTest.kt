package com.friday.assistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteErrorPolicyTest {
    @Test
    fun endpointTestMessagesAreGeneric() {
        assertEquals(
            "Connected. Remote API request succeeded.",
            RemoteErrorPolicy.endpointTestSuccessMessage()
        )
        assertEquals(
            "Test failed: ${RemoteErrorPolicy.REMOTE_REQUEST_FAILED}",
            RemoteErrorPolicy.endpointTestFailureMessage()
        )
    }

    @Test
    fun httpFailureMessageDoesNotExposeRemoteErrorBody() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val responseBody = "{\"error\":{\"message\":\"$sentinel\"}}"

        val message = RemoteErrorPolicy.httpFailureMessage(400, responseBody)

        assertEquals("Remote API request failed (HTTP 400).", message)
        assertFalse(message.contains(sentinel))
    }

    @Test
    fun responseParseFailureMessageDoesNotExposeResponseBody() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val responseBody = "{\"malformed\":\"$sentinel\"}"

        val message = RemoteErrorPolicy.responseParseFailureMessage(responseBody)

        assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, message)
        assertFalse(message.contains(sentinel))
    }

    @Test
    fun successfulResponseRejectsTopLevelErrorWithoutExposingBody() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val responseBody = "{\"error\":{\"message\":\"$sentinel\"}}"

        assertTrue(RemoteErrorPolicy.isErrorShapedResponse(responseBody))
        val error = assertThrows(IllegalStateException::class.java) {
            RemoteErrorPolicy.requireSuccessfulResponse(responseBody)
        }

        assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
        assertFalse(error.message.orEmpty().contains(sentinel))
    }

    @Test
    fun successfulResponseRejectsRecognizedErrorShapes() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val bodies = listOf(
            "{\"error\":\"$sentinel\"}",
            "{\"errors\":[{\"message\":\"$sentinel\"}]}",
            "{\"success\":false,\"message\":\"$sentinel\"}",
            "{\"ok\":false,\"message\":\"$sentinel\"}",
            "{\"status\":\"error\",\"message\":\"$sentinel\"}",
            "{\"type\":\"error\",\"message\":\"$sentinel\"}"
        )

        bodies.forEach { body ->
            assertTrue(body, RemoteErrorPolicy.isErrorShapedResponse(body))
        }
    }

    @Test
    fun successfulResponseRejectsFatalSseEventNameAlongsidePartialContent() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val body = listOf(
            "event: error",
            "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}]}",
            "data: [DONE]"
        ).joinToString("\n")

        assertTrue(RemoteErrorPolicy.isErrorShapedResponse(body))
        val error = assertThrows(IllegalStateException::class.java) {
            RemoteErrorPolicy.requireSuccessfulResponse(body)
        }

        assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
        assertFalse(error.message.orEmpty().contains(sentinel))
        assertFalse(error.message.orEmpty().contains("Partial answer"))
    }

    @Test
    fun compoundFatalSseEventNamesAreRejectedAlongsidePartialContent() {
        listOf("server_error", "request_failed", "fatal_error", "stream_exception").forEach { eventName ->
            val body = listOf(
                "event: $eventName",
                "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}]}"
            ).joinToString("\n")

            assertTrue(eventName, RemoteErrorPolicy.isErrorShapedResponse(body))
            val error = assertThrows(IllegalStateException::class.java) {
                RemoteErrorPolicy.requireSuccessfulResponse(body)
            }
            assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
        }
    }

    @Test
    fun benignSseEventNamesRemainAcceptedAlongsidePartialContent() {
        listOf("message", "warning", "info", "notice", "done", "ping").forEach { eventName ->
            val body = listOf(
                "event: $eventName",
                "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}]}"
            ).joinToString("\n")

            assertFalse(eventName, RemoteErrorPolicy.isErrorShapedResponse(body))
            RemoteErrorPolicy.requireSuccessfulResponse(body)
        }
    }

    @Test
    fun fatalSeverityUsesTheSameMarkersAsStatusAndType() {
        listOf("error", "fatal", "critical", "severe", "failed", "failure", "exception").forEach { severity ->
            val body = "{\"severity\":\"$severity\",\"choices\":[{\"message\":{\"content\":\"Partial answer\"}}]}"

            assertTrue(severity, RemoteErrorPolicy.isErrorShapedResponse(body))
            val error = assertThrows(IllegalStateException::class.java) {
                RemoteErrorPolicy.requireSuccessfulResponse(body)
            }
            assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
        }
    }

    @Test
    fun compoundFatalStatusAndSeverityAreRejectedAlongsidePartialContent() {
        listOf("status", "severity").forEach { field ->
            listOf("server_error", "request_failed", "fatal_error", "stream_exception").forEach { marker ->
                val body = "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}],\"$field\":\"$marker\"}"

                assertTrue("$field=$marker", RemoteErrorPolicy.isErrorShapedResponse(body))
                val error = assertThrows(IllegalStateException::class.java) {
                    RemoteErrorPolicy.requireSuccessfulResponse(body)
                }
                assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
            }
        }
    }

    @Test
    fun topLevelMessageAndMsgStayNonFatalWhenRecognizedContentIsPresent() {
        listOf("message", "msg").forEach { field ->
            val body = "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}],\"$field\":\"server error occurred\"}"

            assertFalse(field, RemoteErrorPolicy.isErrorShapedResponse(body))
            RemoteErrorPolicy.requireSuccessfulResponse(body)
        }
    }

    @Test
    fun topLevelMessageAndMsgAreFatalWithoutRecognizedContent() {
        listOf("message", "msg").forEach { field ->
            val body = "{\"$field\":\"server error occurred\"}"

            assertTrue(field, RemoteErrorPolicy.isErrorShapedResponse(body))
            val error = assertThrows(IllegalStateException::class.java) {
                RemoteErrorPolicy.requireSuccessfulResponse(body)
            }
            assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
        }
    }

    @Test
    fun benignTopLevelMessageAndMsgRemainAcceptedAlongsidePartialContent() {
        listOf("message", "msg").forEach { field ->
            listOf("warning", "info").forEach { benignValue ->
                val body = "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}],\"$field\":\"$benignValue\"}"

                assertFalse("$field=$benignValue", RemoteErrorPolicy.isErrorShapedResponse(body))
                RemoteErrorPolicy.requireSuccessfulResponse(body)
            }
        }
    }

    @Test
    fun benignSeverityRemainsNonFatalAlongsideContent() {
        listOf("warning", "warn", "info", "notice").forEach { severity ->
            val body = "{\"severity\":\"$severity\",\"choices\":[{\"message\":{\"content\":\"Visible answer\"}}]}"

            assertFalse(severity, RemoteErrorPolicy.isErrorShapedResponse(body))
            RemoteErrorPolicy.requireSuccessfulResponse(body)
        }
    }

    @Test
    fun successfulResponseRejectsStructuredDetailErrorBody() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val body = "{\"detail\":[{\"type\":\"value_error\",\"msg\":\"$sentinel\"}]}"

        assertTrue(RemoteErrorPolicy.isErrorShapedResponse(body))
        val error = assertThrows(IllegalStateException::class.java) {
            RemoteErrorPolicy.requireSuccessfulResponse(body)
        }

        assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
        assertFalse(error.message.orEmpty().contains(sentinel))
    }

    @Test
    fun successfulResponseRejectsStructuredDetailVariants() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val bodies = listOf(
            "{\"detail\":\"$sentinel\"}",
            "{\"detail\":{\"type\":\"value_error\",\"msg\":\"$sentinel\"}}",
            "{\"detail\":[{\"type\":\"value_error\",\"msg\":\"$sentinel\"}]}"
        )

        bodies.forEach { body ->
            assertTrue(body, RemoteErrorPolicy.isErrorShapedResponse(body))
            val error = assertThrows(IllegalStateException::class.java) {
                RemoteErrorPolicy.requireSuccessfulResponse(body)
            }
            assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
            assertFalse(error.message.orEmpty().contains(sentinel))
        }
    }

    @Test
    fun successfulResponseAcceptsEmptyOrBenignDetail() {
        val bodies = listOf(
            "{\"detail\":[]}",
            "{\"detail\":{}}",
            "{\"detail\":\"ok\"}",
            "{\"detail\":\"info\"}",
            "{\"detail\":\"notice\"}",
            "{\"detail\":\"warn\"}",
            "{\"detail\":\"warning\"}",
            "{\"detail\":\"\",\"response\":\"ok\"}"
        )

        bodies.forEach { body ->
            assertFalse(body, RemoteErrorPolicy.isErrorShapedResponse(body))
        }
    }

    @Test
    fun successfulResponseAcceptsBenignStructuredDetailWithExtraKeys() {
        val bodies = listOf(
            "{\"detail\":{\"message\":\"warning\",\"notice\":\"synthetic notice\"},\"choices\":[{\"message\":{\"content\":\"ok\"}}]}",
            "{\"detail\":{\"message\":\"info\",\"context\":\"synthetic context\"},\"choices\":[{\"message\":{\"content\":\"ok\"}}]}"
        )

        bodies.forEach { body ->
            assertFalse(body, RemoteErrorPolicy.isErrorShapedResponse(body))
            RemoteErrorPolicy.requireSuccessfulResponse(body)
        }
    }

    @Test
    fun successfulResponseAcceptsWarningStructuredDetailWithBenignCode() {
        val bodies = listOf(
            "{\"detail\":{\"type\":\"warning\",\"code\":\"WARN_001\"}}",
            "{\"detail\":{\"severity\":\"warning\",\"code\":\"WARN_001\",\"context\":\"synthetic context\"}}"
        )

        bodies.forEach { body ->
            assertFalse(body, RemoteErrorPolicy.isErrorShapedResponse(body))
            RemoteErrorPolicy.requireSuccessfulResponse(body)
        }
    }

    @Test
    fun successfulResponseRejectsFatalMarkersAlongsideBenignWarning() {
        val bodies = listOf(
            "{\"detail\":{\"type\":\"warning\",\"status\":500}}",
            "{\"detail\":{\"severity\":\"warning\",\"error\":{\"message\":\"synthetic error\"}}}"
        )

        bodies.forEach { body ->
            assertTrue(body, RemoteErrorPolicy.isErrorShapedResponse(body))
        }
    }

    @Test
    fun successfulResponseRejectsBenignStructuredDetailMessageWithFatalMarker() {
        val bodies = listOf(
            "{\"detail\":{\"message\":\"warning\",\"status\":\"error\"}}",
            "{\"detail\":{\"message\":\"info\",\"type\":\"error\"}}"
        )

        bodies.forEach { body ->
            assertTrue(body, RemoteErrorPolicy.isErrorShapedResponse(body))
            val error = assertThrows(IllegalStateException::class.java) {
                RemoteErrorPolicy.requireSuccessfulResponse(body)
            }
            assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
        }
    }

    @Test
    fun successfulResponseRejectsWhitespacePrefixedFatalErrorAfterPartialSseContent() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val body = listOf(
            "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}]}",
            "data:    {\"error\":{\"message\":\"$sentinel\"}}",
            "data: [DONE]"
        ).joinToString("\n")

        assertTrue(RemoteErrorPolicy.isErrorShapedResponse(body))
        val error = assertThrows(IllegalStateException::class.java) {
            RemoteErrorPolicy.requireSuccessfulResponse(body)
        }

        assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
        assertFalse(error.message.orEmpty().contains("Partial answer"))
    }

    @Test
    fun successfulResponseRejectsStructuredErrorAfterAnSseSuccessEvent() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val body = listOf(
            "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}]}",
            "data: {\"detail\":{\"type\":\"value_error\",\"msg\":\"$sentinel\"}}",
            "data: [DONE]"
        ).joinToString("\n")

        val error = assertThrows(IllegalStateException::class.java) {
            RemoteErrorPolicy.requireSuccessfulResponse(body)
        }

        assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
        assertFalse(error.message.orEmpty().contains(sentinel))
    }

    @Test
    fun successfulResponseRejectsTopLevelFatalEventAfterPartialSseContent() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val body = listOf(
            "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}]}",
            "data: {\"type\":\"server_error\",\"message\":\"$sentinel\"}",
            "data: [DONE]"
        ).joinToString("\n")

        val error = assertThrows(IllegalStateException::class.java) {
            RemoteErrorPolicy.requireSuccessfulResponse(body)
        }

        assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
        assertFalse(error.message.orEmpty().contains(sentinel))
    }

    @Test
    fun successfulResponseRejectsTopLevelServerErrorAlongsidePartialSseContent() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val body = "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}],\"type\":\"server_error\",\"message\":\"$sentinel\"}"

        assertTrue(RemoteErrorPolicy.isErrorShapedResponse(body))
        val error = assertThrows(IllegalStateException::class.java) {
            RemoteErrorPolicy.requireSuccessfulResponse(body)
        }

        assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
        assertFalse(error.message.orEmpty().contains(sentinel))
    }

    @Test
    fun successfulResponseRejectsDetailSeverityErrorAlongsidePartialSseContent() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val body = "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}],\"detail\":{\"severity\":\"error\",\"message\":\"info\",\"context\":\"$sentinel\"}}"

        assertTrue(RemoteErrorPolicy.isErrorShapedResponse(body))
        val error = assertThrows(IllegalStateException::class.java) {
            RemoteErrorPolicy.requireSuccessfulResponse(body)
        }

        assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
        assertFalse(error.message.orEmpty().contains(sentinel))
    }

    @Test
    fun successfulResponseAcceptsRecognizedContentAlongsideStructuredDetail() {
        val body = "{\"detail\":{\"type\":\"warning\"},\"response\":\"ok\"}"

        assertFalse(RemoteErrorPolicy.isErrorShapedResponse(body))
    }

    @Test
    fun successfulResponseAcceptsBenignTopLevelDetailStringsInSse() {
        listOf("info", "notice", "warn", "warning").forEach { detail ->
            val body = listOf(
                "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}]}",
                "data: {\"detail\":\"$detail\"}",
                "data: [DONE]"
            ).joinToString("\n")

            assertFalse(detail, RemoteErrorPolicy.isErrorShapedResponse(body))
            RemoteErrorPolicy.requireSuccessfulResponse(body)
        }
    }

    @Test
    fun successfulResponseRejectsStructuredDetailErrorAlongsidePartialContent() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val body = "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}],\"detail\":{\"type\":\"value_error\",\"msg\":\"$sentinel\"}}"

        assertTrue(RemoteErrorPolicy.isErrorShapedResponse(body))
        val error = assertThrows(IllegalStateException::class.java) {
            RemoteErrorPolicy.requireSuccessfulResponse(body)
        }

        assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
        assertFalse(error.message.orEmpty().contains(sentinel))
    }

    @Test
    fun nvidiaHttpFailureMessagesRemainGeneric() {
        listOf(401, 404).forEach { status ->
            val message = RemoteErrorPolicy.httpFailureMessage(status, "FRIDAY_REMOTE_ERROR_SENTINEL")
            assertEquals("Remote API request failed (HTTP $status).", message)
            assertFalse(message.contains("FRIDAY_REMOTE_ERROR_SENTINEL"))
        }
    }

    @Test
    fun successfulResponseAcceptsPlainTextRecognizedJsonAndSse() {
        assertFalse(RemoteErrorPolicy.isErrorShapedResponse("plain response"))
        assertFalse(
            RemoteErrorPolicy.isErrorShapedResponse(
                "{\"choices\":[{\"message\":{\"content\":\"response\"}}]}"
            )
        )
        assertFalse(
            RemoteErrorPolicy.isErrorShapedResponse(
                "data: {\"choices\":[{\"message\":{\"content\":\"response\"}}]}"
            )
        )
    }

    @Test
    fun successfulResponseRejectsErrorEventInSse() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val body = "data: {\"error\":{\"message\":\"$sentinel\"}}"

        assertTrue(RemoteErrorPolicy.isErrorShapedResponse(body))
    }

    @Test
    fun redactUrlRemovesQueryFragmentAndUserInfo() {
        val sentinel = "FRIDAY_QUERY_SENTINEL"
        val redacted = RemoteErrorPolicy.redactUrl(
            "https://user:password@provider.example:8443/v1?api_key=$sentinel#fragment"
        )

        assertEquals("https://provider.example:8443/v1", redacted)
        assertFalse(redacted.contains(sentinel))
        assertFalse(redacted.contains("user"))
        assertFalse(redacted.contains("password"))
        assertFalse(redacted.contains("fragment"))
    }

    @Test
    fun redactUrlDoesNotFallBackToMalformedRawUrl() {
        val sentinel = "FRIDAY_QUERY_SENTINEL"
        val redacted = RemoteErrorPolicy.redactUrl(
            "https://provider.example/v1?api_key=$sentinel%ZZ"
        )

        assertEquals(RemoteErrorPolicy.INVALID_ENDPOINT, redacted)
        assertFalse(redacted.contains(sentinel))
        assertFalse(redacted.contains("provider.example"))
    }
}
