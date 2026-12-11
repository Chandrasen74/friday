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
