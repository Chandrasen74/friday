package com.friday.assistant.ai

import android.content.Context
import android.util.Log
import com.friday.assistant.data.ApiEndpointConfig
import com.friday.assistant.data.ApiProviderCatalog
import com.friday.assistant.data.ApiThinkingSupport
import com.friday.assistant.data.ChatMessage
import com.friday.assistant.data.ChatRole
import com.friday.assistant.data.MemoryContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

class ApiInferenceService(private val appContext: Context) {
    private val configStore = ApiConfigStore(
        appContext.getSharedPreferences("friday_api", Context.MODE_PRIVATE),
        KeystoreSecretCodec()
    )

    fun loadConfig(): ApiEndpointConfig = configStore.loadConfig()

    fun saveConfig(config: ApiEndpointConfig) {
        configStore.saveConfig(config)
    }

    suspend fun testEndpoint(config: ApiEndpointConfig): String = withContext(Dispatchers.IO) {
        if (config.baseUrl.isBlank()) error("Endpoint URL is required")
        EndpointSecurity.requireSecureEndpoint(config.baseUrl)
        val reply = generateReply("Reply with exactly: FRIDAY_OK", emptyList(), config, "You are FRIDAY, a helpful assistant.", emptyList())
        "Connected. Response: ${reply.take(120)}"
    }

    suspend fun generateReply(
        prompt: String,
        history: List<ChatMessage>,
        config: ApiEndpointConfig,
        systemPrompt: String = com.friday.assistant.data.PersonaConfig.DEFAULT_PERSONA_PROMPT,
        memories: List<String> = emptyList()
    ): String = withContext(Dispatchers.IO) {
        val endpoint = resolveEndpoint(config.baseUrl)
        RemoteRequestPolicy.validate(config, endpoint)
        val safeEndpoint = RemoteErrorPolicy.redactUrl(endpoint)
        Log.i("FRIDAY", "API: POST $safeEndpoint model=${config.model.ifBlank { "(default)" }} history=${history.size}")
        val apiStart = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        try {
            val url = URL(endpoint)
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setInstanceFollowRedirects(false)
                connectTimeout = 20000
                readTimeout = 120000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                if (isAnthropicMessagesEndpoint(endpoint)) {
                    setRequestProperty("anthropic-version", "2023-06-01")
                }
                apiKeyHeader(endpoint, config.apiKey)?.let { (name, value) ->
                    setRequestProperty(name, value)
                }
            }
            conn = connection
            val body = buildRequestBody(endpoint, prompt, history, config, systemPrompt, memories)
            val (code, text) = runCancellableConnection(connection) {
                connection.outputStream.use { os ->
                    os.write(body.toString().toByteArray(Charsets.UTF_8))
                }

                val responseCode = connection.responseCode
                val stream = if (responseCode in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream ?: connection.inputStream
                }
                val responseText = if (responseCode in 200..299) {
                    ResponseParser.readBounded(stream)
                } else {
                    runCatching { ResponseParser.readBounded(stream) }.getOrDefault("")
                }
                responseCode to responseText
            }
            RemoteRequestPolicy.rejectRedirects(code, connection.getHeaderField("Location"))
            if (code !in 200..299) {
                val failureMessage = RemoteErrorPolicy.httpFailureMessage(code, text)
                Log.w("FRIDAY", "API: HTTP $code")
                throw SanitizedRemoteException(failureMessage)
            }
            val reply = parseSuccessfulResponse(text)
            Log.i("FRIDAY", "API: HTTP $code reply ${reply.length} chars in ${System.currentTimeMillis() - apiStart} ms")
            reply
        } catch (e: CancellationException) {
            throw e
        } catch (e: SanitizedRemoteException) {
            throw e
        } catch (_: Exception) {
            throw SanitizedRemoteException(RemoteErrorPolicy.requestFailureMessage())
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    companion object {
        internal suspend fun <T> runCancellableConnection(
            connection: HttpURLConnection,
            block: () -> T
        ): T {
            val callerContext = currentCoroutineContext()
            return suspendCancellableCoroutine { continuation ->
                continuation.invokeOnCancellation {
                    runCatching { connection.disconnect() }
                }
                CoroutineScope(callerContext).launch(Dispatchers.IO) {
                    try {
                        val result = runInterruptible { block() }
                        if (continuation.isActive) {
                            continuation.resumeWith(Result.success(result))
                        }
                    } catch (failure: Throwable) {
                        if (continuation.isActive) {
                            continuation.resumeWith(Result.failure(failure))
                        }
                    }
                }
            }
        }

        private fun endpointPath(endpoint: String): String {
            val uri = runCatching { URI(endpoint) }.getOrNull()
            return uri?.rawPath
                ?: endpoint.substringBefore('?').substringBefore('#')
        }

        private fun isAnthropicMessagesEndpoint(endpoint: String): Boolean =
            endpointPath(endpoint).trimEnd('/').lowercase().endsWith("/v1/messages")

        // Anthropic Messages endpoints authenticate with x-api-key; every
        // other endpoint uses Authorization Bearer. Never send both, so the
        // key is not disclosed under a second header to non-Anthropic hosts.
        internal fun apiKeyHeader(endpoint: String, apiKey: String): Pair<String, String>? {
            val trimmed = apiKey.trim()
            if (trimmed.isBlank()) return null
            return if (isAnthropicMessagesEndpoint(endpoint)) {
                "x-api-key" to trimmed
            } else {
                "Authorization" to "Bearer $trimmed"
            }
        }

        internal fun buildRequestBody(
            endpoint: String,
            prompt: String,
            history: List<ChatMessage>,
            config: ApiEndpointConfig,
            systemPrompt: String,
            memories: List<String>
        ): JSONObject {
            val lower = endpointPath(endpoint).lowercase()
            val filteredHistory = history.filter { it.role == ChatRole.USER || it.role == ChatRole.ASSISTANT }.takeLast(12)
            val system = buildSystemText(systemPrompt, memories)
            val body = when {
                lower.endsWith("/api/generate") -> JSONObject().apply {
                    if (config.model.isNotBlank()) put("model", config.model.trim())
                    put("prompt", buildPromptTranscript(prompt, filteredHistory, system))
                    put("stream", false)
                }
                lower.endsWith("/api/chat") -> JSONObject().apply {
                    if (config.model.isNotBlank()) put("model", config.model.trim())
                    put("messages", buildMessagesJson(prompt, filteredHistory, system))
                    put("stream", false)
                }
                lower.endsWith("/v1/messages") -> JSONObject().apply {
                    if (config.model.isNotBlank()) put("model", config.model.trim()) else put("model", "claude")
                    put("max_tokens", 1024)
                    put("system", system)
                    val msgs = JSONArray()
                    filteredHistory.forEach { m ->
                        val role = if (m.role == ChatRole.USER) "user" else "assistant"
                        msgs.put(JSONObject().put("role", role).put("content", m.content))
                    }
                    msgs.put(JSONObject().put("role", "user").put("content", prompt))
                    put("messages", msgs)
                }
                lower.endsWith("/chat/completions") -> buildChatCompletionsBody(config, prompt, filteredHistory, system)
                lower.endsWith("/completions") -> JSONObject().apply {
                    if (config.model.isNotBlank()) put("model", config.model.trim())
                    put("prompt", buildPromptTranscript(prompt, filteredHistory, system))
                    put("stream", false)
                    put("temperature", 0.3)
                }
                lower.endsWith("/responses") -> JSONObject().apply {
                    if (config.model.isNotBlank()) put("model", config.model.trim())
                    put("instructions", system)
                    put("input", buildPromptTranscript(prompt, filteredHistory, system))
                    put("stream", false)
                }
                else -> buildChatCompletionsBody(config, prompt, filteredHistory, system)
            }
            applySupportedThinking(lower, config, body)
            return body
        }

        private fun buildChatCompletionsBody(
            config: ApiEndpointConfig,
            prompt: String,
            filteredHistory: List<ChatMessage>,
            system: String
        ): JSONObject = JSONObject().apply {
            if (config.model.isNotBlank()) put("model", config.model.trim())
            put("messages", buildMessagesJson(prompt = prompt, history = filteredHistory, system = system))
            put("stream", false)
            put("temperature", 0.3)
        }

        private fun applySupportedThinking(
            endpointPathLower: String,
            config: ApiEndpointConfig,
            body: JSONObject
        ) {
            if (!config.thinkingEnabled) return
            val support = ApiProviderCatalog.thinkingSupport(
                providerId = config.providerId,
                baseUrl = config.baseUrl,
                model = config.model
            )
            when (support) {
                ApiThinkingSupport.NONE -> Unit
                ApiThinkingSupport.OLLAMA_THINK -> {
                    if (endpointPathLower.endsWith("/api/chat")) body.put("think", true)
                }
                ApiThinkingSupport.NVIDIA_REASONING_EFFORT,
                ApiThinkingSupport.OPENAI_REASONING_EFFORT,
                ApiThinkingSupport.GROQ_REASONING_EFFORT,
                ApiThinkingSupport.GEMINI_REASONING_EFFORT -> {
                    if (endpointPathLower.endsWith("/chat/completions")) {
                        body.put("reasoning_effort", "medium")
                    }
                }
                ApiThinkingSupport.OPENROUTER_REASONING -> {
                    if (endpointPathLower.endsWith("/chat/completions")) {
                        body.put("reasoning", JSONObject().put("effort", "medium"))
                    }
                }
            }
        }

        private fun buildSystemText(systemPrompt: String, memories: List<String>): String = buildString {
            append(systemPrompt.trim().ifBlank { com.friday.assistant.data.PersonaConfig.DEFAULT_PERSONA_PROMPT })
            append(MemoryContext.render(memories))
        }

        private fun buildMessagesJson(prompt: String, history: List<ChatMessage>, system: String): JSONArray {
            val messages = JSONArray()
            messages.put(JSONObject().put("role", "system").put("content", system))
            history.forEach { m ->
                val role = if (m.role == ChatRole.USER) "user" else "assistant"
                messages.put(JSONObject().put("role", role).put("content", m.content))
            }
            messages.put(JSONObject().put("role", "user").put("content", prompt))
            return messages
        }

        private fun buildPromptTranscript(prompt: String, history: List<ChatMessage>, system: String): String = buildString {
            append(system.trim()).append("\n\n")
            history.forEach { m ->
                val role = if (m.role == ChatRole.USER) "User" else "Assistant"
                append(role).append(": ").append(m.content.trim()).append("\n")
            }
            append("User: ").append(prompt.trim()).append("\nAssistant:")
        }

        internal fun resolveEndpoint(baseUrl: String): String {
            val raw = baseUrl.trim()
            val uri = try {
                URI(raw)
            } catch (_: Exception) {
                throw IllegalArgumentException("Endpoint URL must be an absolute https:// URL with a valid host.")
            }
            val scheme = uri.scheme?.lowercase()?.takeIf { it == "https" }
                ?: throw IllegalArgumentException("Endpoint URL must be an absolute https:// URL with a valid host.")
            if (uri.host.isNullOrBlank()) {
                throw IllegalArgumentException("Endpoint URL must be an absolute https:// URL with a valid host.")
            }
            if (uri.userInfo != null || uri.rawAuthority.orEmpty().contains('@')) {
                throw IllegalArgumentException("Endpoint URL must be an absolute https:// URL with a valid host.")
            }
            val authority = uri.rawAuthority?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("Endpoint URL must be an absolute https:// URL with a valid host.")
            val path = uri.rawPath.orEmpty().trimEnd('/')
            val lowerPath = path.lowercase()
            val resolvedPath = when {
                lowerPath.endsWith("/chat/completions") -> path
                lowerPath.endsWith("/api/chat") -> path
                lowerPath.endsWith("/api/generate") -> path
                lowerPath.endsWith("/v1/messages") -> path
                lowerPath.endsWith("/completions") -> path
                lowerPath.endsWith("/responses") -> path
                lowerPath.endsWith("/v1beta/openai") -> "$path/chat/completions"
                lowerPath.endsWith("/v1") -> "$path/chat/completions"
                path.isNotEmpty() -> path
                else -> "/v1/chat/completions"
            }
            val query = uri.rawQuery?.takeIf { it.isNotEmpty() }
            return buildString {
                append("$scheme://$authority$resolvedPath")
                if (query != null) {
                    append('?')
                    append(query)
                }
            }
        }

        internal fun parseSuccessfulResponse(responseBody: String): String {
            return try {
                RemoteErrorPolicy.requireSuccessfulResponse(responseBody)
                ResponseParser.parseStrict(responseBody)
            } catch (_: Exception) {
                throw SanitizedRemoteException(RemoteErrorPolicy.responseParseFailureMessage(responseBody))
            }
        }
    }
}
