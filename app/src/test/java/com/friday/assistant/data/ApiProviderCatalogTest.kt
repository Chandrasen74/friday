package com.friday.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiProviderCatalogTest {
    @Test
    fun presetListContainsOnlyTheSixSupportedProviders() {
        assertEquals(
            listOf(
                ApiProviderId.NVIDIA,
                ApiProviderId.OPENAI,
                ApiProviderId.OPENROUTER,
                ApiProviderId.GROQ,
                ApiProviderId.GOOGLE_GEMINI,
                ApiProviderId.CUSTOM
            ),
            ApiProviderCatalog.presets.map { it.id }
        )
        assertFalse(ApiProviderCatalog.presets.any { it.displayName.contains("Anthropic", ignoreCase = true) })
        assertFalse(ApiProviderCatalog.presets.any { it.displayName.contains("Ollama", ignoreCase = true) })
    }

    @Test
    fun freshInstallDefaultsToNvidiaInklingMini() {
        assertEquals(ApiProviderId.NVIDIA, ApiProviderCatalog.defaultPreset.id)
        assertEquals("thinkingmachines/inkling-2-mini", ApiProviderCatalog.defaultPreset.defaultModel)
        assertEquals("https://integrate.api.nvidia.com/v1", ApiProviderCatalog.defaultPreset.baseUrl)
    }

    @Test
    fun presetDefaultsMatchTheReleasedProviderDefaults() {
        assertEquals("gpt-6.2-sol", ApiProviderCatalog.preset(ApiProviderId.OPENAI).defaultModel)
        assertEquals("openrouter/auto", ApiProviderCatalog.preset(ApiProviderId.OPENROUTER).defaultModel)
        assertEquals("openai/gpt-oss-20b", ApiProviderCatalog.preset(ApiProviderId.GROQ).defaultModel)
        assertEquals("gemini-3.5-flash-lite", ApiProviderCatalog.preset(ApiProviderId.GOOGLE_GEMINI).defaultModel)
    }

    @Test
    fun providerInferenceUsesTheEndpointHost() {
        assertEquals(ApiProviderId.NVIDIA, ApiProviderCatalog.inferProvider("https://integrate.api.nvidia.com/v1"))
        assertEquals(ApiProviderId.OPENAI, ApiProviderCatalog.inferProvider("https://api.openai.com/v1"))
        assertEquals(ApiProviderId.OPENROUTER, ApiProviderCatalog.inferProvider("https://openrouter.ai/api/v1"))
        assertEquals(ApiProviderId.GROQ, ApiProviderCatalog.inferProvider("https://api.groq.com/openai/v1"))
        assertEquals(
            ApiProviderId.GOOGLE_GEMINI,
            ApiProviderCatalog.inferProvider("https://generativelanguage.googleapis.com/v1beta/openai")
        )
        assertEquals(ApiProviderId.CUSTOM, ApiProviderCatalog.inferProvider("https://models.example.com/v1"))
    }

    @Test
    fun storedProviderIdWinsOverHostInference() {
        assertEquals(
            ApiProviderId.OPENAI,
            ApiProviderCatalog.presetForStoredId("OPENAI", "https://integrate.api.nvidia.com/v1")
        )
        assertEquals(
            ApiProviderId.GROQ,
            ApiProviderCatalog.presetForStoredId("groq", "https://integrate.api.nvidia.com/v1")
        )
    }

    @Test
    fun blankOrInvalidStoredProviderIdFallsBackToHostThenDefault() {
        assertEquals(
            ApiProviderId.GROQ,
            ApiProviderCatalog.presetForStoredId(null, "https://api.groq.com/openai/v1")
        )
        assertEquals(
            ApiProviderId.GROQ,
            ApiProviderCatalog.presetForStoredId("NOT_A_PROVIDER", "https://api.groq.com/openai/v1")
        )
        assertEquals(
            ApiProviderId.NVIDIA,
            ApiProviderCatalog.presetForStoredId(null, "")
        )
    }

    @Test
    fun thinkingSupportIsModelSpecificForEachPreset() {
        assertEquals(
            ApiThinkingSupport.NVIDIA_REASONING_EFFORT,
            ApiProviderCatalog.thinkingSupport(
                providerId = ApiProviderId.NVIDIA,
                baseUrl = "https://integrate.api.nvidia.com/v1",
                model = "thinkingmachines/inkling-2-mini"
            )
        )
        assertEquals(
            ApiThinkingSupport.NONE,
            ApiProviderCatalog.thinkingSupport(
                providerId = ApiProviderId.NVIDIA,
                baseUrl = "https://integrate.api.nvidia.com/v1",
                model = "meta/llama-3.3-70b-instruct"
            )
        )
        assertEquals(
            ApiThinkingSupport.OPENAI_REASONING_EFFORT,
            ApiProviderCatalog.thinkingSupport(
                providerId = ApiProviderId.OPENAI,
                baseUrl = "https://api.openai.com/v1",
                model = "gpt-6.2-sol"
            )
        )
        assertEquals(
            ApiThinkingSupport.NONE,
            ApiProviderCatalog.thinkingSupport(
                providerId = ApiProviderId.OPENAI,
                baseUrl = "https://api.openai.com/v1",
                model = "gpt-4o-mini"
            )
        )
        assertEquals(
            ApiThinkingSupport.OPENROUTER_REASONING,
            ApiProviderCatalog.thinkingSupport(
                providerId = ApiProviderId.OPENROUTER,
                baseUrl = "https://openrouter.ai/api/v1",
                model = "deepseek/deepseek-r1"
            )
        )
        assertEquals(
            ApiThinkingSupport.NONE,
            ApiProviderCatalog.thinkingSupport(
                providerId = ApiProviderId.OPENROUTER,
                baseUrl = "https://openrouter.ai/api/v1",
                model = "openrouter/auto"
            )
        )
        assertEquals(
            ApiThinkingSupport.GROQ_REASONING_EFFORT,
            ApiProviderCatalog.thinkingSupport(
                providerId = ApiProviderId.GROQ,
                baseUrl = "https://api.groq.com/openai/v1",
                model = "openai/gpt-oss-20b"
            )
        )
        assertEquals(
            ApiThinkingSupport.GEMINI_REASONING_EFFORT,
            ApiProviderCatalog.thinkingSupport(
                providerId = ApiProviderId.GOOGLE_GEMINI,
                baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
                model = "gemini-3.5-flash-lite"
            )
        )
    }

    @Test
    fun customThinkingIsLimitedToSupportedOllamaChatModels() {
        assertEquals(
            ApiThinkingSupport.OLLAMA_THINK,
            ApiProviderCatalog.thinkingSupport(
                providerId = ApiProviderId.CUSTOM,
                baseUrl = "https://ollama.example.com/api/chat",
                model = "qwen3:8b"
            )
        )
        assertEquals(
            ApiThinkingSupport.NONE,
            ApiProviderCatalog.thinkingSupport(
                providerId = ApiProviderId.CUSTOM,
                baseUrl = "https://ollama.example.com/api/chat",
                model = "llama3.2:3b"
            )
        )
        assertEquals(
            ApiThinkingSupport.NONE,
            ApiProviderCatalog.thinkingSupport(
                providerId = ApiProviderId.CUSTOM,
                baseUrl = "https://api.example.com/v1",
                model = "qwen3:8b"
            )
        )
    }

    @Test
    fun friendlyModelNamesCoverThePresetDefaults() {
        assertEquals("Inkling 2 Mini", ApiProviderCatalog.friendlyModelName(ApiProviderId.NVIDIA, "thinkingmachines/inkling-2-mini"))
        assertEquals("GPT-6.2 Sol", ApiProviderCatalog.friendlyModelName(ApiProviderId.OPENAI, "gpt-6.2-sol"))
        assertEquals("OpenRouter Auto", ApiProviderCatalog.friendlyModelName(ApiProviderId.OPENROUTER, "openrouter/auto"))
        assertEquals("GPT-OSS 20B", ApiProviderCatalog.friendlyModelName(ApiProviderId.GROQ, "openai/gpt-oss-20b"))
        assertEquals("Gemini 3.5 Flash Lite", ApiProviderCatalog.friendlyModelName(ApiProviderId.GOOGLE_GEMINI, "gemini-3.5-flash-lite"))
        assertEquals("Choose a model", ApiProviderCatalog.friendlyModelName(ApiProviderId.CUSTOM, "  "))
    }

    @Test
    fun everyPresetShipsAtLeastOneSelectableModel() {
        assertTrue(ApiProviderCatalog.presets.filter { it.id != ApiProviderId.CUSTOM }.all { it.suggestedModels.isNotEmpty() })
        assertTrue(ApiProviderCatalog.presets.all { it.suggestedModels.contains(it.defaultModel) || it.id == ApiProviderId.CUSTOM })
    }
}
