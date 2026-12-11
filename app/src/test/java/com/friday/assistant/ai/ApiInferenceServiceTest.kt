package com.friday.assistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class ApiInferenceServiceTest {
    @Test
    fun parseSuccessfulResponseRejectsTwoHundredErrorBodyWithoutExposingIt() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val responseBody = "{\"error\":{\"message\":\"$sentinel\"}}"

        val error = assertThrows(IllegalStateException::class.java) {
            ApiInferenceService.parseSuccessfulResponse(responseBody)
        }

        assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
        assertFalse(error.message.orEmpty().contains(sentinel))
    }

    @Test
    fun parseSuccessfulResponseRejectsMalformedJsonWithoutExposingIt() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val responseBody = "{\"malformed\":\"$sentinel\""

        val error = assertThrows(IllegalStateException::class.java) {
            ApiInferenceService.parseSuccessfulResponse(responseBody)
        }

        assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
        assertFalse(error.message.orEmpty().contains(sentinel))
    }

    @Test
    fun parseSuccessfulResponseSupportsPlainTextRecognizedJsonAndSse() {
        assertEquals(
            "plain response",
            ApiInferenceService.parseSuccessfulResponse("plain response")
        )
        assertEquals(
            "recognized response",
            ApiInferenceService.parseSuccessfulResponse(
                "{\"choices\":[{\"message\":{\"content\":\"recognized response\"}}]}"
            )
        )
        assertEquals(
            "sse response",
            ApiInferenceService.parseSuccessfulResponse(
                "data: {\"choices\":[{\"message\":{\"content\":\"sse response\"}}]}"
            )
        )
    }

    @Test
    fun parseSuccessfulResponseRejectsCodeAndMessageErrorBodiesWithoutExposingThem() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val responseBodies = listOf(
            "{\"code\":500,\"msg\":\"$sentinel\"}",
            "{\"error_code\":500,\"error_message\":\"$sentinel\"}"
        )

        responseBodies.forEach { responseBody ->
            val error = assertThrows(IllegalStateException::class.java) {
                ApiInferenceService.parseSuccessfulResponse(responseBody)
            }

            assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
            assertFalse(error.message.orEmpty().contains(sentinel))
        }
    }

    @Test
    fun parseSuccessfulResponseRejectsEquivalentSseErrorBodiesWithoutExposingThem() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val responseBodies = listOf(
            "data: {\"code\":500,\"msg\":\"$sentinel\"}",
            "data: {\"error_code\":500,\"error_message\":\"$sentinel\"}"
        )

        responseBodies.forEach { responseBody ->
            val error = assertThrows(IllegalStateException::class.java) {
                ApiInferenceService.parseSuccessfulResponse(responseBody)
            }

            assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
            assertFalse(error.message.orEmpty().contains(sentinel))
        }
    }

    @Test
    fun parseSuccessfulResponseAcceptsNullErrorAndSuccessfulCode() {
        assertEquals(
            "ok",
            ApiInferenceService.parseSuccessfulResponse(
                "{\"error\":null,\"code\":0,\"msg\":\"ok\",\"response\":\"ok\"}"
            )
        )
    }

    @Test
    fun parseSuccessfulResponseUsesOnlyRecognizedSseSuccessEvent() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val responseBody = listOf(
            "data: {\"foo\":\"bar\"}",
            "data: {\"code\":500,\"msg\":\"$sentinel\"}",
            "data: {\"choices\":[{\"message\":{\"content\":\"valid only\"}}]}"
        ).joinToString("\n")

        val parsed = ApiInferenceService.parseSuccessfulResponse(responseBody)

        assertEquals("valid only", parsed)
        assertFalse(parsed.contains(sentinel))
    }
}
