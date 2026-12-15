package com.friday.assistant.ai

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream

internal data class SseBlock(
    val eventName: String?,
    val payload: String?,
    val dataLines: List<String>
) {
    /**
     * SSE joins every data line in an event with a newline. Some legacy
     * producers omitted the blank line between complete JSON events, so keep
     * those individual lines as compatibility candidates when the joined
     * payload is not valid JSON.
     */
    val payloads: List<String>
        get() {
            val joined = payload ?: return emptyList()
            if (isCompleteJsonValue(joined)) return listOf(joined)
            return dataLines
        }

    val payloadCandidates: List<String>
        get() = listOfNotNull(payload).plus(payloads).distinct()
}

private fun isCompleteJsonValue(value: String): Boolean =
    runCatching { JSONObject("""{"probe":${value.trimStart()}}""") }.isSuccess

object ResponseParser {
    const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
    const val MAX_RECOGNIZED_CHARS = 32 * 1024
    const val FALLBACK_CHARS = 1200
    const val MAX_ERROR_CHARS = 300

    class ResponseTooLargeException(val limit: Int) :
        IllegalStateException("Remote response exceeded the $limit byte limit.")

    fun readBounded(input: InputStream, maxBytes: Int = MAX_RESPONSE_BYTES): String {
        require(maxBytes >= 0) { "maxBytes must be non-negative." }

        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L

        input.use { stream ->
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) throw ResponseTooLargeException(maxBytes)
                output.write(buffer, 0, read)
            }
        }

        return String(output.toByteArray(), Charsets.UTF_8)
    }

    fun parse(text: String, maxChars: Int = MAX_RECOGNIZED_CHARS): String {
        val trimmed = text.trim()
        if (trimmed.startsWith("{")) {
            val json = JSONObject(trimmed)
            // OpenAI-compatible: choices[0].message.content or choices[0].text
            val choices = json.optJSONArray("choices")
            if (choices != null && choices.length() > 0) {
                val first = choices.optJSONObject(0)
                val msg = first?.optJSONObject("message")
                val content = extractText(msg?.opt("content")).ifBlank { extractText(first?.opt("text")) }
                if (content.isNotBlank()) return cap(content, maxChars)
            }
            // Ollama chat: { message: { content } } or generate: { response }
            json.optJSONObject("message")?.let { m ->
                val c = extractText(m.opt("content"))
                if (c.isNotBlank()) return cap(c, maxChars)
            }
            listOf("response", "output_text", "text", "result", "answer", "generated_text").forEach { key ->
                val v = extractText(json.opt(key))
                if (v.isNotBlank()) return cap(v, maxChars)
            }
            // Anthropic-like: content [{type:text,text:...}]
            val contentArr = json.optJSONArray("content")
            if (contentArr != null) {
                val c = extractText(contentArr)
                if (c.isNotBlank()) return cap(c, maxChars)
            }
            val outputArr = json.optJSONArray("output")
            if (outputArr != null) {
                val c = extractText(outputArr)
                if (c.isNotBlank()) return cap(c, maxChars)
            }
            json.optJSONObject("data")?.let { d ->
                val c = extractText(d.opt("text")).ifBlank { extractText(d.opt("content")) }
                if (c.isNotBlank()) return cap(c, maxChars)
            }
            // Some APIs wrap in data array
            json.optJSONArray("data")?.let { d ->
                val c = extractText(d)
                if (c.isNotBlank()) return cap(c, maxChars)
            }
            if (containsReasoningContent(json)) return ""
            return cap(trimmed, FALLBACK_CHARS)
        }
        // SSE or plain text fallback
        val sseSource = text.trimStart('\uFEFF')
        if (hasSseDataEvent(sseSource) || hasSseEventField(sseSource)) {
            val contentParts = SseContentParts()
            val fallbackParts = mutableListOf<String>()
            val plainTextParts = mutableListOf<String>()
            var sawReasoningOnlyEvent = false
            sseBlocks(sseSource).forEach { block ->
                if (RemoteErrorPolicy.isFatalSseEventName(block.eventName)) {
                    throw strictParseFailure()
                }
                block.payloads
                    .filter { it != "[DONE]" }
                    .forEach { part ->
                        val structuralPart = part.trimStart()
                        val json = runCatching { JSONObject(structuralPart) }.getOrNull()
                        if (json == null) {
                            if (!looksLikeJsonPayload(structuralPart)) {
                                plainTextParts += part
                            }
                        } else {
                            if (RemoteErrorPolicy.isErrorShapedResponse(structuralPart)) {
                                throw strictParseFailure()
                            }
                            val recognized = addSseContent(json, contentParts)
                            if (!recognized) {
                                if (containsReasoningContent(json)) {
                                    sawReasoningOnlyEvent = true
                                } else {
                                    runCatching { parse(structuralPart, maxChars) }
                                        .getOrNull()
                                        ?.takeIf { it.isNotBlank() }
                                        ?.let { fallbackParts += it }
                                }
                            }
                        }
                    }
            }

            contentParts.orderedContent()?.takeIf { it.isNotBlank() }?.let { orderedContent ->
                return cap(orderedContent, maxChars)
            }
            contentParts.legacyContent(::selectLegacyContent)?.let { legacyContent ->
                return cap(legacyContent, maxChars)
            }
            if (plainTextParts.isNotEmpty()) {
                return cap(plainTextParts.joinToString("\n"), maxChars)
            }
            if (fallbackParts.isNotEmpty()) {
                return cap(fallbackParts.joinToString("\n"), maxChars)
            }
            if (sawReasoningOnlyEvent) return ""
        }
        return cap(trimmed, FALLBACK_CHARS)
    }

    fun parseStrict(text: String, maxChars: Int = MAX_RECOGNIZED_CHARS): String {
        val sseSource = text.trimStart('\uFEFF')
        val trimmed = sseSource.trim()
        if (trimmed.startsWith("{")) {
            return parseStrictJson(trimmed, maxChars)
        }
        if (trimmed.startsWith("[")) {
            throw strictParseFailure()
        }
        if (hasSseDataEvent(sseSource) || hasSseEventField(sseSource)) {
            return parseStrictSse(sseSource, maxChars)
        }
        return parse(trimmed, maxChars)
    }

    internal fun hasRecognizedJsonContent(json: JSONObject): Boolean =
        extractRecognizedJsonContent(json)?.isNotBlank() == true

    internal fun hasRecognizedSseSuccessEvent(text: String): Boolean {
        val trimmed = text.trim()
        if (!hasSseDataEvent(trimmed)) return false
        if (RemoteErrorPolicy.hasFatalSseEventName(trimmed)) return false

        return sseBlocks(trimmed).any { block ->
            block.payloads.any(::isRecognizedSsePayload)
        }
    }

    private fun isRecognizedSsePayload(payload: String): Boolean {
        val structuralPayload = payload.trimStart()
        val json = try {
            JSONObject(structuralPayload)
        } catch (_: Exception) {
            null
        } ?: return false

        if (RemoteErrorPolicy.isErrorShapedResponse(structuralPayload)) return false
        return extractRecognizedJsonContent(json)?.isNotBlank() == true
    }

    private fun parseStrictJson(text: String, maxChars: Int): String {
        val json = try {
            JSONObject(text)
        } catch (_: Exception) {
            throw strictParseFailure()
        }
        if (RemoteErrorPolicy.isErrorShapedResponse(text)) {
            throw strictParseFailure()
        }
        val content = extractRecognizedJsonContent(json)?.takeIf { it.isNotBlank() }
            ?: throw strictParseFailure()
        return cap(content, maxChars)
    }

    private fun parseStrictSse(text: String, maxChars: Int): String {
        val contentParts = SseContentParts()
        val plainTextParts = mutableListOf<String>()
        sseBlocks(text).forEach { block ->
            if (RemoteErrorPolicy.isFatalSseEventName(block.eventName)) {
                throw strictParseFailure()
            }
            block.payloads
                .filter { it != "[DONE]" }
                .forEach { payload ->
                    val structuralPayload = payload.trimStart()
                    val json = try {
                        JSONObject(structuralPayload)
                    } catch (_: Exception) {
                        null
                    }
                    if (json != null) {
                        if (RemoteErrorPolicy.hasSseDetailError(structuralPayload)) throw strictParseFailure()
                        if (RemoteErrorPolicy.isErrorShapedResponse(structuralPayload)) throw strictParseFailure()

                        addSseContent(json, contentParts)
                    } else {
                        if (looksLikeJsonPayload(structuralPayload)) throw strictParseFailure()
                        plainTextParts += payload
                    }
                }
        }

        contentParts.orderedContent()
            ?.takeIf { it.isNotBlank() }
            ?.let { orderedContent -> return cap(orderedContent, maxChars) }
        contentParts.legacyContent(::selectLegacyContent)
            ?.takeIf { it.isNotBlank() }
            ?.let { legacyContent -> return cap(legacyContent, maxChars) }
        plainTextParts.joinToString("\n")
            .takeIf { it.isNotBlank() }
            ?.let { plainText -> return cap(plainText, maxChars) }
        throw strictParseFailure()
    }

    private fun looksLikeJsonPayload(payload: String): Boolean {
        val trimmed = payload.trimStart()
        return trimmed.startsWith("{") || trimmed.startsWith("[")
    }

    private class SseContentParts {
        data class OrderedPart(
            val delta: String? = null,
            val messageSnapshot: String? = null
        )

        val orderedParts = mutableListOf<OrderedPart>()
        val legacyParts = mutableListOf<String>()

        fun orderedContent(): String? {
            var snapshotBaseline: String? = null
            val trailingDeltas = StringBuilder()
            orderedParts.forEach { part ->
                val snapshot = part.messageSnapshot
                if (snapshot != null) {
                    snapshotBaseline = snapshot
                    trailingDeltas.setLength(0)
                } else {
                    part.delta?.let { trailingDeltas.append(it) }
                }
            }
            return snapshotBaseline?.let { snapshot -> snapshot + trailingDeltas }
                ?: trailingDeltas.toString().takeIf { it.isNotEmpty() }
        }

        fun legacyContent(selector: (List<String>) -> String?): String? = selector(legacyParts)
    }

    private fun addSseContent(json: JSONObject, parts: SseContentParts): Boolean {
        var recognized = false
        val delta = extractSseDeltaContent(json)
        val snapshot = extractSseMessageSnapshot(json)
        if (snapshot != null) {
            parts.orderedParts += SseContentParts.OrderedPart(messageSnapshot = snapshot)
            recognized = true
        } else if (delta != null) {
            parts.orderedParts += SseContentParts.OrderedPart(delta = delta)
            recognized = true
        }
        extractSseLegacyContent(json)?.let {
            parts.legacyParts += it
            recognized = true
        }
        return recognized
    }

    private fun extractSseDeltaContent(json: JSONObject): String? {
        val choices = json.optJSONArray("choices") ?: return null
        val first = choices.optJSONObject(0) ?: return null
        val delta = first.optJSONObject("delta") ?: return null
        if (!delta.has("content")) return null
        val rawContent = delta.opt("content")
        if (rawContent == null || rawContent == JSONObject.NULL) return null
        return extractText(rawContent, preserveWhitespace = true).takeIf { it.isNotEmpty() }
    }

    private fun extractSseMessageSnapshot(json: JSONObject): String? {
        val choices = json.optJSONArray("choices") ?: return null
        val first = choices.optJSONObject(0) ?: return null
        val message = first.optJSONObject("message") ?: return null
        if (!message.has("content")) return null
        val rawContent = message.opt("content")
        if (rawContent == null || rawContent == JSONObject.NULL) return null
        return extractText(rawContent, preserveWhitespace = true).takeIf { it.isNotEmpty() }
    }

    private fun extractSseLegacyContent(json: JSONObject): String? {
        val choices = json.optJSONArray("choices")
        val first = choices?.optJSONObject(0)
        extractText(first?.opt("text"), preserveWhitespace = true)
            .takeIf { it.isNotEmpty() }
            ?.let { return it }

        json.optJSONObject("message")?.let { message ->
            extractText(message.opt("content"), preserveWhitespace = true)
                .takeIf { it.isNotEmpty() }
                ?.let { return it }
        }

        listOf("response", "output_text", "text", "result", "answer", "generated_text").forEach { key ->
            extractText(json.opt(key), preserveWhitespace = true)
                .takeIf { it.isNotEmpty() }
                ?.let { return it }
        }

        json.optJSONArray("content")?.let { contentArray ->
            extractText(contentArray, preserveWhitespace = true)
                .takeIf { it.isNotEmpty() }
                ?.let { return it }
        }

        json.optJSONArray("output")?.let { outputArray ->
            extractText(outputArray, preserveWhitespace = true)
                .takeIf { it.isNotEmpty() }
                ?.let { return it }
        }

        json.optJSONObject("data")?.let { data ->
            val content = extractText(data.opt("text"), preserveWhitespace = true)
                .ifEmpty { extractText(data.opt("content"), preserveWhitespace = true) }
            if (content.isNotEmpty()) return content
        }

        json.optJSONArray("data")?.let { dataArray ->
            extractText(dataArray, preserveWhitespace = true)
                .takeIf { it.isNotEmpty() }
                ?.let { return it }
        }

        return null
    }

    private fun selectLegacyContent(parts: List<String>): String? {
        if (parts.isEmpty()) return null
        return parts.joinToString("")
    }

    private fun extractRecognizedJsonContent(
        json: JSONObject,
        preserveWhitespace: Boolean = false,
        includeDelta: Boolean = true
    ): String? {
        val choices = json.optJSONArray("choices")
        if (choices != null && choices.length() > 0) {
            val first = choices.optJSONObject(0)
            val message = first?.optJSONObject("message")
            val delta = first?.optJSONObject("delta")
            val candidates = if (preserveWhitespace) {
                listOf(
                    if (includeDelta) {
                        extractText(delta?.opt("content"), preserveWhitespace = true)
                    } else {
                        ""
                    },
                    extractText(message?.opt("content"), preserveWhitespace),
                    extractText(first?.opt("text"), preserveWhitespace)
                )
            } else {
                listOf(
                    extractText(message?.opt("content"), preserveWhitespace),
                    extractText(first?.opt("text"), preserveWhitespace),
                    if (includeDelta) {
                        extractText(delta?.opt("content"), preserveWhitespace = true)
                    } else {
                        ""
                    }
                )
            }
            val content = if (preserveWhitespace) {
                candidates.firstOrNull { it.isNotEmpty() }
            } else {
                candidates.firstOrNull { it.isNotBlank() }
            }
            if (content != null) return content
        }

        json.optJSONObject("message")?.let { message ->
            val content = extractText(message.opt("content"))
            if (content.isNotBlank()) return content
        }

        listOf("response", "output_text", "text", "result", "answer", "generated_text").forEach { key ->
            val content = extractText(json.opt(key))
            if (content.isNotBlank()) return content
        }

        json.optJSONArray("content")?.let { contentArray ->
            val content = extractText(contentArray)
            if (content.isNotBlank()) return content
        }

        json.optJSONArray("output")?.let { outputArray ->
            val content = extractText(outputArray)
            if (content.isNotBlank()) return content
        }

        json.optJSONObject("data")?.let { data ->
            val content = extractText(data.opt("text")).ifBlank { extractText(data.opt("content")) }
            if (content.isNotBlank()) return content
        }

        json.optJSONArray("data")?.let { dataArray ->
            val content = extractText(dataArray)
            if (content.isNotBlank()) return content
        }

        return null
    }

    internal fun hasSseDataEvent(text: String): Boolean =
        sseBlocks(text).any { block -> block.payloads.any { payload -> payload.isNotBlank() } }

    internal fun hasSseEventField(text: String): Boolean =
        sseBlocks(text).any { block -> block.eventName != null }

    internal fun sseBlocks(text: String): List<SseBlock> {
        val blocks = mutableListOf<SseBlock>()
        var eventName: String? = null
        var dataLines = mutableListOf<String>()
        var sawField = false
        var sawData = false

        fun flushBlock() {
            if (!sawField) return
            blocks += SseBlock(
                eventName = eventName?.trim()?.takeIf { it.isNotEmpty() },
                payload = if (sawData) dataLines.joinToString("\n") else null,
                dataLines = dataLines.toList()
            )
            eventName = null
            dataLines = mutableListOf()
            sawField = false
            sawData = false
        }

        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trimBomPrefix()
            if (line.isEmpty()) {
                flushBlock()
                return@forEach
            }
            if (line.startsWith(":")) return@forEach

            val separator = line.indexOf(':')
            if (separator < 0) return@forEach
            val field = line.substring(0, separator)
            val value = line.substring(separator + 1)
                .removePrefix(" ")
                .trimBomPrefix()
            when (field) {
                "event" -> {
                    eventName = value
                    sawField = true
                }
                "data" -> {
                    dataLines += value
                    sawField = true
                    sawData = true
                }
            }
        }
        flushBlock()
        return blocks
    }

    private fun String.trimBomPrefix(): String =
        trimStart('\uFEFF')

    private fun strictParseFailure(): Nothing =
        throw IllegalArgumentException("Remote response does not contain recognized content.")

    fun extractError(text: String, maxChars: Int = MAX_ERROR_CHARS): String {
        val extracted = try {
            val json = JSONObject(text.trim())
            val msg = json.optJSONObject("error")?.optString("message")
                ?: json.optString("error")
                ?: json.optString("message")
            msg?.takeIf { it.isNotBlank() && it != "null" } ?: text.take(MAX_ERROR_CHARS)
        } catch (_: Exception) {
            text.take(MAX_ERROR_CHARS)
        }
        return cap(extracted, maxChars)
    }

    private fun cap(value: String, limit: Int): String =
        if (value.length <= limit) value else value.take(limit) + "\n[response truncated at $limit characters]"

    private fun extractText(value: Any?, preserveWhitespace: Boolean = false): String {
        return when (value) {
            null, JSONObject.NULL -> ""
            is String -> if (preserveWhitespace) value else value.trim()
            is JSONArray -> {
                (0 until value.length()).mapNotNull { i ->
                    val v = value.opt(i)
                    when (v) {
                        is JSONObject -> extractText(v, preserveWhitespace)
                        is String -> if (preserveWhitespace) v else v.trim()
                        else -> extractText(v, preserveWhitespace)
                    }.takeIf { if (preserveWhitespace) it.isNotEmpty() else it.isNotBlank() }
                }.joinToString("\n").let { if (preserveWhitespace) it else it.trim() }
            }
            is JSONObject -> {
                if (isReasoningContentPart(value)) {
                    ""
                } else {
                    extractText(value.opt("text"), preserveWhitespace)
                        .ifEmpty { extractText(value.opt("content"), preserveWhitespace) }
                        .ifEmpty { extractText(value.opt("value"), preserveWhitespace) }
                }
            }
            else -> value.toString()
                .let { if (preserveWhitespace) it else it.trim() }
                .takeIf { it != "null" }
                .orEmpty()
        }
    }

    private fun isReasoningContentPart(value: JSONObject): Boolean {
        val type = value.optString("type").trim().lowercase()
        return type.contains("reasoning") || type.contains("thinking") || type == "thought"
    }

    private fun containsReasoningContent(value: Any?): Boolean = when (value) {
        is JSONObject -> value.keys().asSequence().any { key ->
            val normalizedKey = key.trim().lowercase()
            normalizedKey == "reasoning_content" ||
                normalizedKey == "reasoning" ||
                normalizedKey == "thinking" ||
                (normalizedKey == "type" && isReasoningContentPart(value)) ||
                containsReasoningContent(value.opt(key))
        }
        is JSONArray -> (0 until value.length()).any { index ->
            containsReasoningContent(value.opt(index))
        }
        else -> false
    }
}
