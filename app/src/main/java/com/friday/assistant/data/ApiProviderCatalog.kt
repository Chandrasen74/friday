package com.friday.assistant.data

import java.net.URI

enum class ApiProviderId {
    NVIDIA,
    OPENAI,
    OPENROUTER,
    GROQ,
    GOOGLE_GEMINI,
    CUSTOM
}

enum class ApiProviderLogo {
    NVIDIA,
    OPENAI,
    OPENROUTER,
    GROQ,
    GOOGLE_GEMINI,
    CUSTOM
}

data class ApiProviderPreset(
    val id: ApiProviderId,
    val displayName: String,
    val logo: ApiProviderLogo,
    val baseUrl: String,
    val suggestedModels: List<String>,
    val defaultModel: String,
    val supportsThinking: Boolean,
    val note: String
)

enum class ApiThinkingSupport {
    NONE,
    NVIDIA_REASONING_EFFORT,
    OPENAI_REASONING_EFFORT,
    OPENROUTER_REASONING,
    GROQ_REASONING_EFFORT,
    GEMINI_REASONING_EFFORT,
    OLLAMA_THINK
}

object ApiProviderCatalog {
    val presets: List<ApiProviderPreset> = listOf(
        ApiProviderPreset(
            id = ApiProviderId.NVIDIA,
            displayName = "NVIDIA",
            logo = ApiProviderLogo.NVIDIA,
            baseUrl = "https://integrate.api.nvidia.com/v1",
            suggestedModels = listOf(
                "thinkingmachines/inkling-2-mini",
                "meta/llama-3.3-70b-instruct",
                "nvidia/llama-3.1-nemotron-70b-instruct"
            ),
            defaultModel = "thinkingmachines/inkling-2-mini",
            supportsThinking = true,
            note = "OpenAI-compatible API. Enter an NVIDIA API key. Inkling may still reason when thinking is off."
        ),
        ApiProviderPreset(
            id = ApiProviderId.OPENAI,
            displayName = "OpenAI",
            logo = ApiProviderLogo.OPENAI,
            baseUrl = "https://api.openai.com/v1",
            suggestedModels = listOf(
                "gpt-6.2-sol",
                "gpt-4.1-mini",
                "gpt-4o-mini"
            ),
            defaultModel = "gpt-6.2-sol",
            supportsThinking = true,
            note = "OpenAI-compatible chat completions. Enter an OpenAI API key."
        ),
        ApiProviderPreset(
            id = ApiProviderId.OPENROUTER,
            displayName = "OpenRouter",
            logo = ApiProviderLogo.OPENROUTER,
            baseUrl = "https://openrouter.ai/api/v1",
            suggestedModels = listOf(
                "openrouter/auto",
                "openai/gpt-6.2-sol",
                "deepseek/deepseek-r1"
            ),
            defaultModel = "openrouter/auto",
            supportsThinking = true,
            note = "OpenAI-compatible chat completions. Enter an OpenRouter API key. Auto routing does not send a reasoning setting."
        ),
        ApiProviderPreset(
            id = ApiProviderId.GROQ,
            displayName = "Groq",
            logo = ApiProviderLogo.GROQ,
            baseUrl = "https://api.groq.com/openai/v1",
            suggestedModels = listOf(
                "openai/gpt-oss-20b",
                "llama-3.3-70b-versatile",
                "llama-3.1-8b-instant"
            ),
            defaultModel = "openai/gpt-oss-20b",
            supportsThinking = true,
            note = "OpenAI-compatible chat completions. Enter a Groq API key. GPT-OSS supports low, medium, and high reasoning."
        ),
        ApiProviderPreset(
            id = ApiProviderId.GOOGLE_GEMINI,
            displayName = "Google Gemini",
            logo = ApiProviderLogo.GOOGLE_GEMINI,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
            suggestedModels = listOf(
                "gemini-3.5-flash-lite",
                "gemini-2.5-flash",
                "gemini-2.5-pro"
            ),
            defaultModel = "gemini-3.5-flash-lite",
            supportsThinking = true,
            note = "OpenAI-compatible Gemini endpoint. Enter a Gemini API key. Reasoning levels map to Gemini thinking levels."
        ),
        ApiProviderPreset(
            id = ApiProviderId.CUSTOM,
            displayName = "Custom endpoint",
            logo = ApiProviderLogo.CUSTOM,
            baseUrl = "",
            suggestedModels = emptyList(),
            defaultModel = "",
            supportsThinking = true,
            note = "Bring an OpenAI-compatible or Ollama https endpoint. Thinking is available only for supported Ollama /api/chat models."
        )
    )

    val defaultPreset: ApiProviderPreset = presets.first { it.id == ApiProviderId.NVIDIA }

    fun preset(providerId: ApiProviderId): ApiProviderPreset =
        presets.firstOrNull { it.id == providerId } ?: presets.last { it.id == ApiProviderId.CUSTOM }

    fun presetForStoredId(storedProviderId: String?, baseUrl: String): ApiProviderId {
        if (!storedProviderId.isNullOrBlank()) {
            val parsed = runCatching { ApiProviderId.valueOf(storedProviderId.trim().uppercase()) }.getOrNull()
            if (parsed != null) return parsed
        }
        if (baseUrl.isBlank()) return defaultPreset.id
        return inferProvider(baseUrl)
    }

    fun inferProvider(baseUrl: String): ApiProviderId {
        val host = runCatching { URI(baseUrl.trim()).host?.lowercase() }.getOrNull().orEmpty()
        return when {
            host == "integrate.api.nvidia.com" -> ApiProviderId.NVIDIA
            host == "api.openai.com" -> ApiProviderId.OPENAI
            host == "openrouter.ai" -> ApiProviderId.OPENROUTER
            host == "api.groq.com" -> ApiProviderId.GROQ
            host == "generativelanguage.googleapis.com" -> ApiProviderId.GOOGLE_GEMINI
            else -> ApiProviderId.CUSTOM
        }
    }

    fun thinkingSupport(
        providerId: ApiProviderId,
        baseUrl: String,
        model: String
    ): ApiThinkingSupport {
        val normalizedModel = model.trim().lowercase()
        return when (providerId) {
            ApiProviderId.NVIDIA -> when {
                normalizedModel == "thinkingmachines/inkling-2-mini" -> ApiThinkingSupport.NVIDIA_REASONING_EFFORT
                else -> ApiThinkingSupport.NONE
            }
            ApiProviderId.OPENAI -> when {
                normalizedModel.startsWith("gpt-6") ||
                    normalizedModel.startsWith("gpt-5") ||
                    normalizedModel.startsWith("o1") ||
                    normalizedModel.startsWith("o3") ||
                    normalizedModel.startsWith("o4") -> ApiThinkingSupport.OPENAI_REASONING_EFFORT
                else -> ApiThinkingSupport.NONE
            }
            ApiProviderId.OPENROUTER -> when {
                normalizedModel == "openrouter/auto" -> ApiThinkingSupport.NONE
                normalizedModel.contains("deepseek-r1") ||
                    normalizedModel.contains("gpt-6") ||
                    normalizedModel.contains("gpt-oss") ||
                    normalizedModel.contains("gemini-2.5") -> ApiThinkingSupport.OPENROUTER_REASONING
                else -> ApiThinkingSupport.NONE
            }
            ApiProviderId.GROQ -> when {
                normalizedModel.contains("gpt-oss") -> ApiThinkingSupport.GROQ_REASONING_EFFORT
                else -> ApiThinkingSupport.NONE
            }
            ApiProviderId.GOOGLE_GEMINI -> when {
                normalizedModel.startsWith("gemini-3.5") ||
                    normalizedModel.startsWith("gemini-2.5") -> ApiThinkingSupport.GEMINI_REASONING_EFFORT
                else -> ApiThinkingSupport.NONE
            }
            ApiProviderId.CUSTOM -> {
                if (!isOllamaChatEndpoint(baseUrl)) {
                    ApiThinkingSupport.NONE
                } else {
                    val thinkingModel = ollamaThinkingModelMarkers.any { marker -> normalizedModel.contains(marker) }
                    if (thinkingModel) ApiThinkingSupport.OLLAMA_THINK else ApiThinkingSupport.NONE
                }
            }
        }
    }

    fun isOllamaChatEndpoint(baseUrl: String): Boolean {
        val path = runCatching { URI(baseUrl.trim()).rawPath }.getOrNull().orEmpty()
        return path.trimEnd('/').lowercase().endsWith("/api/chat")
    }

    fun friendlyModelName(providerId: ApiProviderId, model: String): String {
        val trimmed = model.trim()
        if (trimmed.isBlank()) return "Choose a model"
        return when (trimmed) {
            "thinkingmachines/inkling-2-mini" -> "Inkling 2 Mini"
            "gpt-6.2-sol" -> "GPT-6.2 Sol"
            "gpt-4.1-mini" -> "GPT-4.1 mini"
            "gpt-4.1" -> "GPT-4.1"
            "gpt-4o-mini" -> "GPT-4o mini"
            "openrouter/auto" -> "OpenRouter Auto"
            "meta-llama/llama-3.3-70b-instruct" -> "Llama 3.3 70B Instruct"
            "openai/gpt-4.1-mini" -> "GPT-4.1 mini"
            "openai/gpt-6.2-sol" -> "GPT-6.2 Sol"
            "google/gemini-2.5-flash" -> "Gemini 2.5 Flash"
            "openai/gpt-oss-20b" -> "GPT-OSS 20B"
            "llama-3.3-70b-versatile" -> "Llama 3.3 70B Versatile"
            "llama-3.1-8b-instant" -> "Llama 3.1 8B Instant"
            "gemini-3.5-flash-lite" -> "Gemini 3.5 Flash Lite"
            "gemini-2.5-flash" -> "Gemini 2.5 Flash"
            "gemini-2.5-pro" -> "Gemini 2.5 Pro"
            "gemini-2.0-flash" -> "Gemini 2.0 Flash"
            else -> humanizeModelId(trimmed)
        }
    }

    private fun humanizeModelId(model: String): String {
        val withoutProvider = model.substringAfterLast('/').substringBefore(':')
        if (withoutProvider.isBlank()) return model
        return withoutProvider
            .split('-', '_', ' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                when (part.lowercase()) {
                    "gpt" -> "GPT"
                    "ai" -> "AI"
                    "vl" -> "VL"
                    else -> part.replaceFirstChar { character -> character.uppercase() }
                }
            }
            .ifBlank { model }
    }

    private val ollamaThinkingModelMarkers = listOf(
        "deepseek-r1",
        "qwen3",
        "magistral",
        "gpt-oss",
        "granite3.3",
        "phi4-reasoning"
    )
}
