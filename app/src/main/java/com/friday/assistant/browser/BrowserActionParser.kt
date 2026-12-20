package com.friday.assistant.browser

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Parses JSON tool-call payloads into [BrowserAction]s.
 *
 * Accepted single-action format:
 * ```json
 * {"action":"navigate","url":"https://example.com","reason":"Open example"}
 * ```
 *
 * Supported actions: navigate, click_text, type_into, scroll_down, scroll_up, wait,
 * extract_text, go_back, ask_user, done. The parser is strict: an unknown action,
 * a missing required field, or malformed JSON fails with a [Result] error rather
 * than being silently coerced.
 *
 * JSON keys use snake_case for action names.
 */
object BrowserActionParser {

    /** Hard limits for untrusted model-generated payloads. */
    private const val MAX_INPUT_LENGTH = 64_000
    private const val MAX_ARRAY_LENGTH = 50
    private const val MAX_REASON_LENGTH = 512
    private const val MAX_MESSAGE_LENGTH = 4_096
    private const val MAX_URL_LENGTH = 2_048
    private const val MAX_TEXT_LENGTH = 4_096
    private const val MAX_TARGET_HINT_LENGTH = 512
    private const val MAX_NOTE_LENGTH = 512
    private const val WAIT_MS_MIN = 0L
    private const val WAIT_MS_MAX = 30_000L

    private val URL_PATTERN = Regex("""^(?i)https?://[A-Za-z0-9.-]+(:[0-9]{1,5})?([/?#]\S*)?$""")
    private val JSON_FENCE_REGEX = Regex("```[a-zA-Z]*\\s*([\\s\\S]*?)```")

    /**
     * Parses a single JSON object into a [BrowserAction].
     * Handles markdown code fences (```json ... ```) by extracting the fenced content.
     * Rejects arrays (use [parseAll] for arrays).
     */
    fun parse(json: String): Result<BrowserAction> {
        return try {
            if (json.length > MAX_INPUT_LENGTH) {
                error("browser action JSON exceeds $MAX_INPUT_LENGTH characters")
            }
            val payload = extractJsonPayload(json)
                ?: return Result.failure(IllegalArgumentException("No JSON object or array found in input"))
            val trimmed = payload.trim()
            if (trimmed.startsWith("[")) {
                val array = JSONArray(trimmed)
                if (array.length() == 0) error("Empty action array")
                if (array.length() > 1) {
                    error("expected a single action, got ${array.length()}")
                }
                Result.success(parseObject(array.getJSONObject(0)))
            } else {
                Result.success(parseObject(JSONObject(trimmed)))
            }
        } catch (e: JSONException) {
            Result.failure(IllegalArgumentException("Malformed browser action JSON: ${e.message}", e))
        } catch (e: IllegalArgumentException) {
            Result.failure(e)
        } catch (e: StackOverflowError) {
            Result.failure(IllegalArgumentException("Browser action JSON too deeply nested", e))
        }
    }

    /**
     * Parses a JSON array of action objects. All entries must parse; nothing is skipped.
     * Also accepts a single object as a 1-element list.
     */
    fun parseAll(json: String): Result<List<BrowserAction>> = try {
        if (json.length > MAX_INPUT_LENGTH) {
            error("browser action JSON array exceeds $MAX_INPUT_LENGTH characters")
        }
        val payload = extractJsonPayload(json)
            ?: return Result.failure(IllegalArgumentException("No JSON object or array found in input"))
        val trimmed = payload.trim()
        val array = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            JSONArray().put(JSONObject(trimmed))
        }
        if (array.length() == 0) error("Empty action array")
        if (array.length() > MAX_ARRAY_LENGTH) {
            error("browser action array exceeds $MAX_ARRAY_LENGTH entries")
        }
        val actions = ArrayList<BrowserAction>(array.length())
        for (i in 0 until array.length()) {
            actions.add(parseObject(array.getJSONObject(i)))
        }
        Result.success(actions)
    } catch (e: JSONException) {
        Result.failure(IllegalArgumentException("Malformed browser action JSON array: ${e.message}", e))
    } catch (e: IllegalArgumentException) {
        Result.failure(e)
    } catch (e: StackOverflowError) {
        Result.failure(IllegalArgumentException("Browser action JSON too deeply nested", e))
    }

    /**
     * Extracts the first JSON object or array from [text]. Handles markdown
     * code fences (```json ... ```): the content of the first fenced
     * block is preferred, falling back to a raw scan of [text]. Returns
     * null when no balanced JSON value is found.
     */
    private fun extractJsonPayload(text: String): String? {
        JSON_FENCE_REGEX.find(text)?.let { match ->
            extractBalanced(match.groupValues[1])?.let { return it }
        }
        return extractBalanced(text)
    }

    /**
     * Scans [text] for the first '[' or '{' and returns the balanced
     * substring ending at its matching closer, ignoring brackets inside
     * JSON string literals. Returns null when unbalanced or not found.
     */
    private fun extractBalanced(text: String): String? {
        val start = text.indexOfFirst { it == '[' || it == '{' }
        if (start < 0) return null
        val expectedClose = if (text[start] == '[') ']' else '}'

        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until text.length) {
            val c = text[i]
            when {
                escaped -> escaped = false
                inString && c == '\\' -> escaped = true
                c == '"' -> inString = !inString
                inString -> Unit
                c == '[' || c == '{' -> depth++
                c == ']' || c == '}' -> {
                    depth--
                    if (depth == 0) {
                        return if (c == expectedClose) text.substring(start, i + 1) else null
                    }
                }
            }
        }
        return null
    }

    private fun parseObject(obj: JSONObject): BrowserAction {
        val action = obj.optString("action").trim().lowercase()
        val reason = obj.optString("reason").takeIf { it.isNotBlank() }
            ?.let { cappedString(it, "reason", MAX_REASON_LENGTH) }

        return when (action) {
            "navigate" -> {
                val rawUrl = obj.optString("url")
                if (rawUrl.isBlank()) error("navigate requires a non-blank 'url' field")
                if (rawUrl.any { it.isWhitespace() || it <= '\u001F' || it == '\u007F' || it == '\\' }) {
                    error("navigate 'url' must not contain whitespace, control characters, or backslash")
                }
                val url = rawUrl.trim()
                val cappedUrl = cappedString(url, "url", MAX_URL_LENGTH)
                if (!URL_PATTERN.matches(cappedUrl)) {
                    error("navigate 'url' must use http or https scheme")
                }
                // Additional host validation: no leading/trailing dot or hyphen in any label
                val hostPart = cappedUrl.substringAfter("://").substringBefore("/").substringBefore("?").substringBefore("#")
                val host = hostPart.substringBefore(":")
                if (host.startsWith(".") || host.endsWith(".") || host.startsWith("-") || host.endsWith("-")) {
                    error("navigate 'url' host must not start or end with dot or hyphen")
                }
                // Check each label for leading/trailing hyphen
                val labels = host.split(".")
                for (label in labels) {
                    if (label.startsWith("-") || label.endsWith("-")) {
                        error("navigate 'url' host label must not start or end with hyphen")
                    }
                }
                // Port validation
                if (hostPart.contains(":")) {
                    val portStr = hostPart.substringAfter(":")
                    val port = portStr.toIntOrNull()
                    if (port == null || port !in 1..65535) {
                        error("navigate 'url' port must be between 1 and 65535")
                    }
                }
                BrowserAction.Navigate(cappedUrl, reason)
            }
            "click_text" -> {
                val text = cappedString(obj.optString("text"), "text", MAX_TEXT_LENGTH)
                if (text.isEmpty()) error("click_text requires a non-empty 'text' field")
                BrowserAction.ClickText(text, reason)
            }
            "type_into" -> {
                val targetHint = cappedString(obj.optString("targetHint"), "targetHint", MAX_TARGET_HINT_LENGTH)
                if (targetHint.isEmpty()) error("type_into requires a non-empty 'targetHint' field")
                val text = cappedString(obj.optString("text"), "text", MAX_TEXT_LENGTH)
                if (text.isEmpty()) error("type_into requires a non-empty 'text' field")
                val submit = obj.optBoolean("submit", false)
                BrowserAction.TypeInto(targetHint, text, submit, reason)
            }
            "scroll_down" -> BrowserAction.ScrollDown(reason)
            "scroll_up" -> BrowserAction.ScrollUp(reason)
            "wait" -> {
                // Strict integer check: reject floats, strings, negatives, >30000, missing
                if (!obj.has("ms") || obj.isNull("ms")) error("Missing required field: 'ms'")
                val msValue = obj.get("ms")
                val ms: Long = when (msValue) {
                    is Number -> msValue.toLong()
                    else -> error("wait 'ms' must be an integer number")
                }
                if (ms !in WAIT_MS_MIN..WAIT_MS_MAX) {
                    error("wait 'ms' must be between $WAIT_MS_MIN and $WAIT_MS_MAX")
                }
                // Additional check: reject if original value was a double with fractional part
                // or if the JSON value was not an integral type
                val isIntegerType = when (msValue) {
                    is Long -> true
                    is Int -> true
                    is Short -> true
                    is Byte -> true
                    is Double -> msValue == msValue.toLong().toDouble()
                    is Float -> msValue == msValue.toLong().toFloat()
                    else -> false
                }
                if (!isIntegerType) {
                    error("wait 'ms' must be an integer number")
                }
                BrowserAction.Wait(ms, reason)
            }
            "extract_text" -> {
                val note = obj.optString("note", "").takeIf { it.isNotBlank() }
                    ?.let { cappedString(it, "note", MAX_NOTE_LENGTH) } ?: ""
                BrowserAction.ExtractText(note, reason)
            }
            "go_back" -> BrowserAction.GoBack(reason)
            "ask_user" -> {
                val message = cappedString(obj.optString("message"), "message", MAX_MESSAGE_LENGTH)
                if (message.isBlank()) error("ask_user requires a non-blank 'message' field")
                BrowserAction.AskUser(message, reason)
            }
            "done" -> {
                val message = cappedString(obj.optString("message"), "message", MAX_MESSAGE_LENGTH)
                if (message.isBlank()) error("done requires a non-blank 'message' field")
                BrowserAction.Done(message, reason)
            }
            else -> error("Unknown browser action: '$action'")
        }
    }

    /** Rejects strings longer than [max] so huge payloads can't flow into actions. */
    private fun cappedString(value: String, field: String, max: Int): String {
        if (value.length > max) error("'$field' exceeds $max characters")
        return value
    }

    private fun error(message: String): Nothing = throw IllegalArgumentException(message)
}