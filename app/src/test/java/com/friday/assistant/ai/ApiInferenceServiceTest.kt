package com.friday.assistant.ai

import com.friday.assistant.data.ApiEndpointConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ApiInferenceServiceTest {
    private class BlockingHttpURLConnection : HttpURLConnection(URL("https://example.com")) {
        val disconnected = CountDownLatch(1)

        override fun connect() = Unit

        override fun disconnect() {
            disconnected.countDown()
        }

        override fun usingProxy(): Boolean = false

        fun awaitDisconnect() {
            disconnected.await(10, TimeUnit.SECONDS)
        }
    }

    @Test
    fun nvidiaEndpointResolutionUsesOpenAiCompatibleChatCompletionsPath() {
        assertEquals(
            "https://integrate.api.nvidia.com/v1/chat/completions",
            ApiInferenceService.resolveEndpoint("https://integrate.api.nvidia.com")
        )
        assertEquals(
            "https://integrate.api.nvidia.com/v1/chat/completions",
            ApiInferenceService.resolveEndpoint("https://integrate.api.nvidia.com/v1")
        )
        assertEquals(
            "https://integrate.api.nvidia.com/v1/chat/completions",
            ApiInferenceService.resolveEndpoint("https://integrate.api.nvidia.com/v1/chat/completions")
        )
    }

    @Test
    fun endpointResolutionPreservesQueryAndStripsFragmentBeforeBuildingTheRequestPath() {
        assertEquals(
            "https://integrate.api.nvidia.com/v1/chat/completions?api-version=2026-01-01",
            ApiInferenceService.resolveEndpoint(
                "https://integrate.api.nvidia.com?api-version=2026-01-01"
            )
        )
        assertEquals(
            "https://integrate.api.nvidia.com/v1/chat/completions",
            ApiInferenceService.resolveEndpoint("https://integrate.api.nvidia.com/v1#fragment")
        )
        assertEquals(
            "https://example.com/custom/endpoint?api-version=2026-01-01",
            ApiInferenceService.resolveEndpoint(
                "https://example.com/custom/endpoint?api-version=2026-01-01#fragment"
            )
        )
    }

    @Test
    fun requestBodySelectionUsesEndpointPathWhenQueryIsPresent() {
        val body = ApiInferenceService.buildRequestBody(
            endpoint = "https://example.com/api/generate?api-version=2026-01-01",
            prompt = "Synthetic prompt",
            history = emptyList(),
            config = ApiEndpointConfig(baseUrl = "https://example.com/api/generate"),
            systemPrompt = "You are a helpful assistant.",
            memories = emptyList()
        )

        assertTrue(body.has("prompt"))
        assertFalse(body.has("messages"))
    }

    @Test
    fun endpointResolutionRejectsUserInfoWithoutEchoingIt() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            ApiInferenceService.resolveEndpoint("https://user:secret@example.com/v1")
        }

        assertFalse(error.message.orEmpty().contains("secret"))
    }

    @Test
    fun endpointResolutionRejectsEmptyUserInfo() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            ApiInferenceService.resolveEndpoint("https://@example.com/v1")
        }

        assertFalse(error.message.orEmpty().contains("example.com"))
        assertFalse(error.message.orEmpty().contains("@"))
    }

    @Test
    fun endpointResolutionRejectsCleartextAndMissingHost() {
        val cleartextError = assertThrows(IllegalArgumentException::class.java) {
            ApiInferenceService.resolveEndpoint("http://example.com/v1")
        }
        val missingHostError = assertThrows(IllegalArgumentException::class.java) {
            ApiInferenceService.resolveEndpoint("https:///v1")
        }

        assertFalse(cleartextError.message.orEmpty().contains("example.com"))
        assertFalse(missingHostError.message.orEmpty().contains("/v1"))
    }

    @Test
    fun nvidiaRequestBodyUsesModelAndDoesNotApplyACompletionTokenCap() {
        val config = ApiEndpointConfig(
            baseUrl = "https://integrate.api.nvidia.com/v1",
            model = "thinkingmachines/inkling-2-mini"
        )

        val body = ApiInferenceService.buildRequestBody(
            endpoint = "https://integrate.api.nvidia.com/v1/chat/completions",
            prompt = "Reply with exactly one short word: PING",
            history = emptyList(),
            config = config,
            systemPrompt = "You are a helpful assistant.",
            memories = emptyList()
        )

        assertEquals("thinkingmachines/inkling-2-mini", body.getString("model"))
        assertFalse(body.getBoolean("stream"))
        assertFalse(body.has("max_tokens"))
        assertEquals("user", body.getJSONArray("messages").getJSONObject(1).getString("role"))
    }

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
    fun parseSuccessfulResponseSupportsPlainTextSseBlocks() {
        val responseBody = listOf(
            "data: First line",
            "",
            "data: Second line"
        ).joinToString("\n")

        assertEquals(
            "First line\nSecond line",
            ApiInferenceService.parseSuccessfulResponse(responseBody)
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
    fun parseSuccessfulResponseRejectsNvidiaReasoningOnlyBodyWithoutExposingIt() {
        val sentinel = "FRIDAY_REASONING_SENTINEL"
        val responseBody = """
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

        val error = assertThrows(IllegalStateException::class.java) {
            ApiInferenceService.parseSuccessfulResponse(responseBody)
        }

        assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
        assertFalse(error.message.orEmpty().contains(sentinel))
    }

    @Test
    fun parseSuccessfulResponseRejectsStructuredDetailErrorAlongsidePartialSseContent() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val responseBody = "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}],\"detail\":{\"type\":\"value_error\",\"msg\":\"$sentinel\"}}"

        val error = assertThrows(IllegalStateException::class.java) {
            ApiInferenceService.parseSuccessfulResponse(responseBody)
        }

        assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
        assertFalse(error.message.orEmpty().contains(sentinel))
    }

    @Test
    fun parseSuccessfulResponseRejectsFatalSseEventBeforeRecognizedSuccessEvent() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val responseBody = listOf(
            "data: {\"foo\":\"bar\"}",
            "data: {\"code\":500,\"msg\":\"$sentinel\"}",
            "data: {\"choices\":[{\"message\":{\"content\":\"valid only\"}}]}"
        ).joinToString("\n")

        val error = assertThrows(IllegalStateException::class.java) {
            ApiInferenceService.parseSuccessfulResponse(responseBody)
        }

        assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
        assertFalse(error.message.orEmpty().contains(sentinel))
    }

    @Test
    fun parseSuccessfulResponseRejectsPartialSseContentFollowedByFatalEvent() {
        val sentinel = "FRIDAY_REMOTE_ERROR_SENTINEL"
        val responseBody = listOf(
            "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer\"}}]}",
            "data: {\"type\":\"server_error\",\"message\":\"$sentinel\"}",
            "data: [DONE]"
        ).joinToString("\n")

        val error = assertThrows(IllegalStateException::class.java) {
            ApiInferenceService.parseSuccessfulResponse(responseBody)
        }

        assertEquals(RemoteErrorPolicy.RESPONSE_PARSE_FAILED, error.message)
        assertFalse(error.message.orEmpty().contains(sentinel))
    }

    @Test
    fun cancellingRemoteConnectionDisconnectsBlockedNetworkWork() = runBlocking {
        val connection = BlockingHttpURLConnection()
        val started = CountDownLatch(1)
        val request = launch(Dispatchers.Default) {
            ApiInferenceService.runCancellableConnection(connection) {
                started.countDown()
                connection.awaitDisconnect()
            }
        }

        assertTrue(started.await(5, TimeUnit.SECONDS))
        request.cancel()
        withTimeout(5_000) { request.join() }

        assertTrue(request.isCancelled)
        assertTrue(connection.disconnected.await(5, TimeUnit.SECONDS))
    }
}
