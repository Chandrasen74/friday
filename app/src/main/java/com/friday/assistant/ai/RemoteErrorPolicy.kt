package com.friday.assistant.ai

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

internal class SanitizedRemoteException(message: String) : IllegalStateException(message)

object RemoteErrorPolicy {
    const val REMOTE_REQUEST_FAILED = "Remote API request failed"
    const val RESPONSE_PARSE_FAILED = "Remote API response could not be parsed."
    const val INVALID_ENDPOINT = "[invalid endpoint]"

    private val recognizedErrorStatuses = setOf("error", "failed", "failure")
    private val recognizedSuccessCodeValues = setOf("ok", "success", "succeeded", "completed")

    @Suppress("UNUSED_PARAMETER")
    fun httpFailureMessage(statusCode: Int, responseBody: String): String =
        "$REMOTE_REQUEST_FAILED (HTTP $statusCode)."

    fun requestFailureMessage(): String = REMOTE_REQUEST_FAILED

    fun endpointTestSuccessMessage(): String = "Connected. Remote API request succeeded."

    fun endpointTestFailureMessage(): String = "Test failed: $REMOTE_REQUEST_FAILED"

    @Suppress("UNUSED_PARAMETER")
    fun responseParseFailureMessage(responseBody: String): String = RESPONSE_PARSE_FAILED

    fun requireSuccessfulResponse(responseBody: String) {
        val trimmed = responseBody.trim().trimStart('\uFEFF').trim()
        if (trimmed.startsWith("{")) {
            if (isErrorShapedJson(trimmed)) {
                throw SanitizedRemoteException(RESPONSE_PARSE_FAILED)
            }
            return
        }

        if (trimmed.lineSequence().any { it.trim().startsWith("data:") }) {
            if (ResponseParser.hasRecognizedSseSuccessEvent(trimmed)) return
            if (isErrorShapedResponse(trimmed)) {
                throw SanitizedRemoteException(RESPONSE_PARSE_FAILED)
            }
            return
        }

        if (isErrorShapedResponse(trimmed)) {
            throw SanitizedRemoteException(RESPONSE_PARSE_FAILED)
        }
    }

    fun isErrorShapedResponse(responseBody: String): Boolean {
        val trimmed = responseBody.trim().trimStart('\uFEFF').trim()
        if (trimmed.startsWith("{")) return isErrorShapedJson(trimmed)
        if (!trimmed.contains("data:")) return false

        return trimmed.lineSequence().any { line ->
            val data = line.trim()
            if (!data.startsWith("data:")) return@any false
            val payload = data.removePrefix("data:").trim()
            payload.startsWith("{") && isErrorShapedJson(payload)
        }
    }

    fun redactUrl(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return INVALID_ENDPOINT

        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return INVALID_ENDPOINT
        }

        val scheme = uri.scheme?.takeIf { it.isNotBlank() } ?: return INVALID_ENDPOINT
        val authority = uri.rawAuthority
            ?.substringAfterLast('@')
            ?.takeIf { it.isNotBlank() }
            ?: return INVALID_ENDPOINT
        val path = uri.rawPath.orEmpty()
        return "$scheme://$authority$path"
    }

    private fun isErrorShapedJson(text: String): Boolean {
        val json = try {
            JSONObject(text)
        } catch (_: Exception) {
            return false
        }

        if (nonNullValue(json, "error") != null) return true
        if (isFailureFlag(json, "success")) return true
        if (isFailureFlag(json, "ok")) return true
        if (isFailureCode(json, "code")) return true
        if (isFailureCode(json, "error_code")) return true

        val errors = nonNullValue(json, "errors")
        if (errors != null && !isEmptyContainer(errors)) return true

        if (hasNonBlankString(json, "error_message")) return true

        val statusValue = nonNullValue(json, "status")
        val status = (statusValue as? String)?.trim()?.lowercase()
        if (status in recognizedErrorStatuses) return true
        if (statusValue is Number && statusValue.toInt() >= 400) return true

        val type = (nonNullValue(json, "type") as? String)?.trim()?.lowercase()
        if (type in recognizedErrorStatuses) return true

        val hasTopLevelMessage = hasNonBlankString(json, "message") &&
            !isBenignSuccessText(json.optString("message"))
        val hasTopLevelMsg = hasNonBlankString(json, "msg") &&
            !isBenignSuccessText(json.optString("msg"))
        val hasTopLevelDetail = hasNonBlankString(json, "detail") &&
            !isBenignSuccessText(json.optString("detail"))
        return (hasTopLevelMessage || hasTopLevelMsg || hasTopLevelDetail) &&
            !hasRecognizedSuccessContent(json)
    }

    private fun hasRecognizedSuccessContent(json: JSONObject): Boolean =
        ResponseParser.hasRecognizedJsonContent(json)

    private fun nonNullValue(json: JSONObject, key: String): Any? {
        if (!json.has(key)) return null
        val value = json.opt(key)
        return if (value == null || value == JSONObject.NULL) null else value
    }

    private fun hasNonBlankString(json: JSONObject, key: String): Boolean {
        val value = nonNullValue(json, key)
        return value is String && value.isNotBlank()
    }

    private fun isEmptyContainer(value: Any): Boolean = when (value) {
        is JSONArray -> value.length() == 0
        is JSONObject -> value.length() == 0
        else -> false
    }

    private fun isFailureFlag(json: JSONObject, key: String): Boolean {
        return when (val value = nonNullValue(json, key)) {
            null -> false
            is Boolean -> !value
            is Number -> value.toDouble() == 0.0
            is String -> value.trim().lowercase() in setOf("false", "0", "no", "off", "error", "failed", "failure")
            else -> true
        }
    }

    private fun isFailureCode(json: JSONObject, key: String): Boolean {
        return when (val value = nonNullValue(json, key)) {
            null -> false
            is Number -> isFailureCodeNumber(value.toDouble())
            is String -> {
                val normalized = value.trim().lowercase()
                when {
                    normalized.isEmpty() -> false
                    normalized in recognizedSuccessCodeValues -> false
                    normalized.toDoubleOrNull() != null -> isFailureCodeNumber(normalized.toDouble())
                    else -> true
                }
            }
            else -> true
        }
    }

    private fun isFailureCodeNumber(value: Double): Boolean =
        value != 0.0 && value !in 200.0..299.0

    private fun isBenignSuccessText(value: String): Boolean =
        value.trim().lowercase() in recognizedSuccessCodeValues
}
