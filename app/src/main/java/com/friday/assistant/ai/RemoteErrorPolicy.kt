package com.friday.assistant.ai

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

internal class SanitizedRemoteException(message: String) : IllegalStateException(message)

object RemoteErrorPolicy {
    const val REMOTE_REQUEST_FAILED = "Remote API request failed"
    const val RESPONSE_PARSE_FAILED = "Remote API response could not be parsed."
    const val INVALID_ENDPOINT = "[invalid endpoint]"

    private val recognizedSuccessCodeValues = setOf("ok", "success", "succeeded", "completed")
    private val recognizedFailureCodeValues = setOf(
        "invalid_request",
        "invalid_key",
        "bad_request",
        "unauthorized",
        "forbidden",
        "not_found",
        "rate_limit",
        "timeout",
        "unsupported",
        "service_unavailable"
    )
    private val recognizedBenignDetailTypes = setOf(
        "ok",
        "success",
        "succeeded",
        "completed",
        "info",
        "notice",
        "warn",
        "warning"
    )
    private val recognizedFatalSeverities = setOf(
        "error",
        "fatal",
        "critical",
        "severe",
        "failed",
        "failure",
        "exception"
    )
    private val recognizedFatalEventNames = recognizedFatalSeverities
    private val fatalMarkerFragments = listOf("error", "fail", "fatal", "exception")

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

        if (ResponseParser.hasSseDataEvent(trimmed) || ResponseParser.hasSseEventField(trimmed)) {
            if (hasFatalSseEventName(trimmed)) {
                throw SanitizedRemoteException(RESPONSE_PARSE_FAILED)
            }
            if (hasSseDetailError(trimmed)) {
                throw SanitizedRemoteException(RESPONSE_PARSE_FAILED)
            }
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
        if (!ResponseParser.hasSseDataEvent(trimmed) && !ResponseParser.hasSseEventField(trimmed)) {
            return false
        }
        if (hasFatalSseEventName(trimmed)) return true

        return ResponseParser.sseBlocks(trimmed).any { block ->
            block.payloadCandidates.any { payload ->
                payload.trimStart().startsWith("{") && isErrorShapedJson(payload)
            }
        }
    }

    internal fun isFatalSseEventName(eventName: String?): Boolean {
        val normalized = eventName?.trim()?.lowercase().orEmpty()
        if (normalized.isEmpty()) return false
        return normalized in recognizedFatalEventNames ||
            fatalMarkerFragments.any { marker -> normalized.contains(marker) }
    }

    internal fun hasFatalSseEventName(responseBody: String): Boolean =
        ResponseParser.sseBlocks(responseBody).any { block ->
            isFatalSseEventName(block.eventName)
        }

    internal fun hasSseDetailError(responseBody: String): Boolean {
        val trimmed = responseBody.trim().trimStart('\uFEFF').trim()
        if (trimmed.startsWith("{")) {
            val json = try {
                JSONObject(trimmed)
            } catch (_: Exception) {
                null
            }
            if (json != null && hasErrorDetail(json)) {
                return true
            }
        }

        return ResponseParser.sseBlocks(trimmed).any { block ->
            block.payloads.any { payload -> hasSseDetailErrorPayload(payload) }
        }
    }

    private fun hasSseDetailErrorPayload(payload: String): Boolean {
        val structuralPayload = payload.trimStart()
        if (!structuralPayload.startsWith("{")) return false
        val json = try {
            JSONObject(structuralPayload)
        } catch (_: Exception) {
            null
        } ?: return false
        return hasErrorDetail(json)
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
            JSONObject(text.trimStart())
        } catch (_: Exception) {
            return false
        }

        if (hasFatalMarker(json)) return true

        // A structured top-level detail is a fatal server error even when the
        // same payload also contains partial or cumulative assistant content.
        if (hasErrorDetail(json)) return true

        val hasRecognizedContent = ResponseParser.hasRecognizedJsonContent(json)
        val hasTopLevelMessage = !hasRecognizedContent && hasNonBlankString(json, "message") &&
            !isBenignText(json.optString("message"))
        val hasTopLevelMsg = !hasRecognizedContent && hasNonBlankString(json, "msg") &&
            !isBenignText(json.optString("msg"))
        return hasTopLevelMessage || hasTopLevelMsg
    }

    private fun nonNullValue(json: JSONObject, key: String): Any? {
        if (!json.has(key)) return null
        val value = json.opt(key)
        return if (value == null || value == JSONObject.NULL) null else value
    }

    private fun hasNonBlankString(json: JSONObject, key: String): Boolean {
        val value = nonNullValue(json, key)
        return value is String && value.isNotBlank()
    }

    private fun hasErrorDetail(json: JSONObject): Boolean {
        return when (val detail = nonNullValue(json, "detail")) {
            null -> false
            else -> classifyStructuredError(detail)
        }
    }

    private fun classifyStructuredError(value: Any): Boolean {
        return when (value) {
            is String -> value.isNotBlank() && !isBenignText(value)
            is JSONArray -> {
                var hasError = false
                for (index in 0 until value.length()) {
                    if (classifyStructuredError(value.opt(index))) {
                        hasError = true
                        break
                    }
                }
                hasError
            }
            is JSONObject -> {
                if (hasExplicitFatalMarker(value)) return true
                if (isBenignStatusDetail(value)) return false
                if (isExplicitBenignDetail(value)) return false

                val message = structuredMessage(value)
                if (message != null) return !isBenignText(message)

                // Unknown structured details remain fatal unless they contain
                // a recognized benign message, type, or severity.
                value.keys().hasNext()
            }
            else -> true
        }
    }

    private fun hasExplicitFatalMarker(json: JSONObject): Boolean =
        hasFatalMarker(json)

    private fun hasFatalMarker(json: JSONObject): Boolean {
        if (nonNullValue(json, "error") != null) return true
        if (isFailureFlag(json, "success")) return true
        if (isFailureFlag(json, "ok")) return true
        if (isFatalStructuredCode(json, "code")) return true
        if (isFatalStructuredCode(json, "error_code")) return true

        val errors = nonNullValue(json, "errors")
        if (errors != null && !isEmptyContainer(errors)) return true
        if (hasNonBlankString(json, "error_message")) return true

        val statusValue = nonNullValue(json, "status")
        if (isFatalMarkerValue(statusValue)) return true
        if (statusValue is Number && statusValue.toInt() >= 400) return true

        if (isFatalMarkerValue(nonNullValue(json, "type"))) return true

        return isFatalMarkerValue(nonNullValue(json, "severity"))
    }

    private fun isFatalMarkerValue(value: Any?): Boolean {
        val normalized = (value as? String)?.trim()?.lowercase().orEmpty()
        if (normalized.isEmpty() || normalized in recognizedBenignDetailTypes) return false
        if (normalized in recognizedFatalSeverities) return true
        return fatalMarkerFragments.any { marker -> normalized.contains(marker) }
    }

    private fun isExplicitBenignDetail(json: JSONObject): Boolean {
        val type = (nonNullValue(json, "type") as? String)?.trim()?.lowercase()
        if (type in recognizedBenignDetailTypes) return true

        val severity = (nonNullValue(json, "severity") as? String)?.trim()?.lowercase()
        if (severity in recognizedBenignDetailTypes) return true

        val message = structuredMessage(json)
        return message != null && isBenignText(message)
    }

    private fun isBenignStatusDetail(json: JSONObject): Boolean {
        val status = (nonNullValue(json, "status") as? String)?.trim()?.lowercase()
        if (status in recognizedBenignDetailTypes) return true
        return json.has("ok") && json.optBoolean("ok", false)
    }

    private fun structuredMessage(json: JSONObject): String? =
        sequenceOf("message", "msg", "detail", "reason")
            .mapNotNull { key -> nonNullValue(json, key) as? String }
            .firstOrNull { it.isNotBlank() }

    private fun isFatalStructuredCode(json: JSONObject, key: String): Boolean {
        val value = nonNullValue(json, key)
        if (value is String) {
            val normalized = value.trim().lowercase()
            if (normalized in recognizedBenignDetailTypes) return false
            if (key == "error_code") return normalized.isNotEmpty()
        }
        return isFailureCode(json, key)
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
            is String -> value.trim().lowercase() in setOf(
                "false",
                "0",
                "no",
                "off",
                "error",
                "failed",
                "failure",
                "exception"
            )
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
                    normalized in recognizedFailureCodeValues -> true
                    normalized.contains("error") ||
                        normalized.contains("fail") ||
                        normalized.contains("exception") -> true
                    normalized.startsWith("err_") ||
                        normalized.startsWith("error_") ||
                        normalized.startsWith("invalid_") -> true
                    else -> false
                }
            }
            else -> true
        }
    }

    private fun isFailureCodeNumber(value: Double): Boolean =
        value != 0.0 && value !in 200.0..299.0

    private fun isBenignText(value: String): Boolean =
        value.trim().lowercase() in recognizedBenignDetailTypes
}
