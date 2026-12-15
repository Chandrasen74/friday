package com.friday.assistant.ai

import com.friday.assistant.data.ApiEndpointConfig
import com.friday.assistant.data.ApiProviderId
import com.friday.assistant.data.ChatMessage
import com.friday.assistant.data.ChatRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiInferenceRequestBodyTest {
    private fun config(
        providerId: ApiProviderId,
        baseUrl: String,
        model: String,
        thinkingEnabled: Boolean = false
    ) = ApiEndpointConfig(
        baseUrl = baseUrl,
        apiKey = "test-key",
        model = model,
        providerId = providerId,
        thinkingEnabled = thinkingEnabled
    )

    private fun body(
        endpoint: String,
        config: ApiEndpointConfig,
        prompt: String = "Synthetic prompt",
        history: List<ChatMessage> = emptyList()
    ) = ApiInferenceService.buildRequestBody(
        endpoint = endpoint,
        prompt = prompt,
        history = history,
        config = config,
        systemPrompt = "You are a helpful assistant.",
        memories = emptyList()
    )

    @Test
    fun geminiOpenAiCompatibilityBaseResolvesToChatCompletions() {
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
            ApiInferenceService.resolveEndpoint("https://generativelanguage.googleapis.com/v1beta/openai")
        )
    }

    @Test
    fun chatCompletionsBodyCarriesTheLatestUserPrompt() {
        val history = listOf(
            ChatMessage(role = ChatRole.USER, content = "Earlier question"),
            ChatMessage(role = ChatRole.ASSISTANT, content = "Earlier answer")
        )

        val body = body(
            endpoint = "https://api.openai.com/v1/chat/completions",
            config = config(ApiProviderId.OPENAI, "https://api.openai.com/v1", "gpt-6.2-sol"),
            prompt = "Latest question",
            history = history
        )

        val messages = body.getJSONArray("messages")
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertEquals("Earlier question", messages.getJSONObject(1).getString("content"))
        assertEquals("Earlier answer", messages.getJSONObject(2).getString("content"))
        assertEquals("user", messages.getJSONObject(3).getString("role"))
        assertEquals("Latest question", messages.getJSONObject(3).getString("content"))
    }

    @Test
    fun nvidiaThinkingAddsReasoningEffortOnlyWhenEnabled() {
        val endpoint = "https://integrate.api.nvidia.com/v1/chat/completions"

        val thinkingBody = body(
            endpoint = endpoint,
            config = config(
                providerId = ApiProviderId.NVIDIA,
                baseUrl = "https://integrate.api.nvidia.com/v1",
                model = "thinkingmachines/inkling-2-mini",
                thinkingEnabled = true
            )
        )
        assertEquals("medium", thinkingBody.getString("reasoning_effort"))

        val plainBody = body(
            endpoint = endpoint,
            config = config(
                providerId = ApiProviderId.NVIDIA,
                baseUrl = "https://integrate.api.nvidia.com/v1",
                model = "thinkingmachines/inkling-2-mini",
                thinkingEnabled = false
            )
        )
        assertFalse(plainBody.has("reasoning_effort"))
    }

    @Test
    fun thinkingIsNotSentForModelsWithoutSupport() {
        val body = body(
            endpoint = "https://integrate.api.nvidia.com/v1/chat/completions",
            config = config(
                providerId = ApiProviderId.NVIDIA,
                baseUrl = "https://integrate.api.nvidia.com/v1",
                model = "meta/llama-3.3-70b-instruct",
                thinkingEnabled = true
            )
        )

        assertFalse(body.has("reasoning_effort"))
    }

    @Test
    fun openRouterThinkingUsesNestedReasoningObject() {
        val body = body(
            endpoint = "https://openrouter.ai/api/v1/chat/completions",
            config = config(
                providerId = ApiProviderId.OPENROUTER,
                baseUrl = "https://openrouter.ai/api/v1",
                model = "deepseek/deepseek-r1",
                thinkingEnabled = true
            )
        )

        assertEquals("medium", body.getJSONObject("reasoning").getString("effort"))
        assertFalse(body.has("reasoning_effort"))
    }

    @Test
    fun openRouterAutoNeverSendsAReasoningSetting() {
        val body = body(
            endpoint = "https://openrouter.ai/api/v1/chat/completions",
            config = config(
                providerId = ApiProviderId.OPENROUTER,
                baseUrl = "https://openrouter.ai/api/v1",
                model = "openrouter/auto",
                thinkingEnabled = true
            )
        )

        assertFalse(body.has("reasoning"))
        assertFalse(body.has("reasoning_effort"))
    }

    @Test
    fun groqAndGeminiThinkingUseReasoningEffort() {
        val groqBody = body(
            endpoint = "https://api.groq.com/openai/v1/chat/completions",
            config = config(
                providerId = ApiProviderId.GROQ,
                baseUrl = "https://api.groq.com/openai/v1",
                model = "openai/gpt-oss-20b",
                thinkingEnabled = true
            )
        )
        assertEquals("medium", groqBody.getString("reasoning_effort"))

        val geminiBody = body(
            endpoint = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
            config = config(
                providerId = ApiProviderId.GOOGLE_GEMINI,
                baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
                model = "gemini-3.5-flash-lite",
                thinkingEnabled = true
            )
        )
        assertEquals("medium", geminiBody.getString("reasoning_effort"))
    }

    @Test
    fun customOllamaChatThinkingAddsThinkTrueOnlyForReasoningModels() {
        val endpoint = "https://ollama.example.com/api/chat"

        val reasoningBody = body(
            endpoint = endpoint,
            config = config(
                providerId = ApiProviderId.CUSTOM,
                baseUrl = "https://ollama.example.com/api/chat",
                model = "qwen3:8b",
                thinkingEnabled = true
            )
        )
        assertTrue(reasoningBody.getBoolean("think"))

        val plainBody = body(
            endpoint = endpoint,
            config = config(
                providerId = ApiProviderId.CUSTOM,
                baseUrl = "https://ollama.example.com/api/chat",
                model = "llama3.2:3b",
                thinkingEnabled = true
            )
        )
        assertFalse(plainBody.has("think"))
    }

    @Test
    fun customOllamaThinkingIsNotSentToOtherCustomEndpoints() {
        val body = body(
            endpoint = "https://api.example.com/v1/chat/completions",
            config = config(
                providerId = ApiProviderId.CUSTOM,
                baseUrl = "https://api.example.com/v1",
                model = "qwen3:8b",
                thinkingEnabled = true
            )
        )

        assertFalse(body.has("think"))
        assertFalse(body.has("reasoning_effort"))
    }

    @Test
    fun anthropicMessagesBodyUsesSystemAndMessageList() {
        val body = body(
            endpoint = "https://api.example.com/v1/messages",
            config = config(ApiProviderId.CUSTOM, "https://api.example.com/v1/messages", ""),
            prompt = "Anthropic prompt"
        )

        assertEquals("claude", body.getString("model"))
        assertEquals(1024, body.getInt("max_tokens"))
        assertTrue(body.getString("system").contains("helpful assistant"))
        val messages = body.getJSONArray("messages")
        assertEquals("user", messages.getJSONObject(0).getString("role"))
        assertEquals("Anthropic prompt", messages.getJSONObject(0).getString("content"))
    }

    @Test
    fun apiKeyUsesXApiKeyOnlyForAnthropicMessagesAndBearerElsewhere() {
        assertEquals(
            "x-api-key" to "test-key",
            ApiInferenceService.apiKeyHeader("https://api.anthropic.com/v1/messages", "test-key")
        )
        assertEquals(
            "Authorization" to "Bearer test-key",
            ApiInferenceService.apiKeyHeader("https://api.openai.com/v1/chat/completions", "test-key")
        )
        assertEquals(
            "Authorization" to "Bearer test-key",
            ApiInferenceService.apiKeyHeader("https://api.example.com/v1/messages/extra", "test-key")
        )
        assertEquals(null, ApiInferenceService.apiKeyHeader("https://api.openai.com/v1/chat/completions", "  "))
    }

    @Test
    fun responsesAndCompletionsBodiesUseTheirOwnShapes() {
        val responsesBody = body(
            endpoint = "https://api.example.com/v1/responses",
            config = config(ApiProviderId.CUSTOM, "https://api.example.com/v1/responses", "gpt-6.2-sol"),
            prompt = "Responses prompt"
        )
        assertTrue(responsesBody.has("instructions"))
        assertTrue(responsesBody.getString("input").contains("Responses prompt"))
        assertFalse(responsesBody.has("messages"))

        val completionsBody = body(
            endpoint = "https://api.example.com/v1/completions",
            config = config(ApiProviderId.CUSTOM, "https://api.example.com/v1/completions", "legacy-model"),
            prompt = "Completions prompt"
        )
        assertTrue(completionsBody.getString("prompt").contains("Completions prompt"))
        assertFalse(completionsBody.has("messages"))
    }
}
