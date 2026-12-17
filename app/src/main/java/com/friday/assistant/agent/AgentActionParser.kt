package com.friday.assistant.agent

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Parses JSON tool-call payloads into [AgentAction]s.
 *
 * Accepted single-action format:
 * ```json
 * {"action":"click","selector":{"textContains":"Settings"},"reason":"Open settings"}
 * ```
 *
 * Supported actions: click, long_click, type_text, scroll, swipe, wait,
 * back, home, open_app, read_screen, done, ask_user. The parser is strict:
 * an unknown action, a missing required field, or malformed JSON fails with
 * a [Result] error rather than being silently coerced.
 */
object AgentActionParser {

    /** Hard limits for untrusted model-generated payloads. */
    private const val MAX_INPUT_LENGTH = 64_000
    private const val MAX_ARRAY_LENGTH = 50
    private const val MAX_REASON_LENGTH = 512
    private const val MAX_MESSAGE_LENGTH = 4_096
    private const val MAX_TEXT_LENGTH = 4_096
    private const val MAX_SELECTOR_STRING_LENGTH = 512
    private const val MAX_PACKAGE_LENGTH = 256
    private const val WAIT_MS_MIN = 1L
    private const val WAIT_MS_MAX = 30_000L
    private const val SWIPE_DURATION_MIN = 1L
    private const val SWIPE_DURATION_MAX = 10_000L
    private const val SELECTOR_INDEX_MIN = 0L
    private const val SELECTOR_INDEX_MAX = 1_000L
    private const val NODE_ID_MIN = 0L
    private const val NODE_ID_MAX = 100_000L
    private const val COORDINATE_MIN = -100_000L
    private const val COORDINATE_MAX = 100_000L

    private val PACKAGE_NAME_PATTERN = Regex("^[A-Za-z0-9._]+$")

    fun parse(json: String): Result<AgentAction> = try {
        if (json.length > MAX_INPUT_LENGTH) {
            error("agent action JSON exceeds $MAX_INPUT_LENGTH characters")
        }
        Result.success(parseObject(JSONObject(json)))
    } catch (e: JSONException) {
        Result.failure(IllegalArgumentException("Malformed agent action JSON: ${e.message}", e))
    } catch (e: IllegalArgumentException) {
        Result.failure(e)
    } catch (e: StackOverflowError) {
        Result.failure(IllegalArgumentException("Agent action JSON too deeply nested", e))
    }

    /** Parses a JSON array of action objects. All entries must parse; nothing is skipped. */
    fun parseAll(jsonArray: String): Result<List<AgentAction>> = try {
        if (jsonArray.length > MAX_INPUT_LENGTH) {
            error("agent action JSON array exceeds $MAX_INPUT_LENGTH characters")
        }
        val array = JSONArray(jsonArray)
        if (array.length() > MAX_ARRAY_LENGTH) {
            error("agent action array exceeds $MAX_ARRAY_LENGTH entries")
        }
        val actions = ArrayList<AgentAction>(array.length())
        for (i in 0 until array.length()) {
            actions.add(parseObject(array.getJSONObject(i)))
        }
        Result.success(actions)
    } catch (e: JSONException) {
        Result.failure(IllegalArgumentException("Malformed agent action JSON array: ${e.message}", e))
    } catch (e: IllegalArgumentException) {
        Result.failure(e)
    } catch (e: StackOverflowError) {
        Result.failure(IllegalArgumentException("Agent action JSON too deeply nested", e))
    }

    private fun parseObject(obj: JSONObject): AgentAction {
        val action = obj.optString("action").trim().lowercase()
        val reason = obj.optString("reason").takeIf { it.isNotBlank() }
            ?.let { cappedString(it, "reason", MAX_REASON_LENGTH) }
        val selector = optSelector(obj)

        return when (action) {
            "click" -> AgentAction.Click(requireSelector(obj, selector), reason)
            "long_click" -> AgentAction.LongClick(requireSelector(obj, selector), reason)
            "type_text" -> {
                val text = cappedString(obj.optString("text"), "text", MAX_TEXT_LENGTH)
                if (text.isEmpty()) error("type_text requires a non-empty 'text' field")
                AgentAction.TypeText(
                    selector = requireSelector(obj, selector),
                    text = text,
                    clearFirst = obj.optBoolean("clearFirst", false),
                    reason = reason
                )
            }
            "scroll" -> {
                val direction = obj.optString("direction").takeIf { it.isNotBlank() }?.let {
                    parseDirection(it)
                } ?: Direction.DOWN
                AgentAction.Scroll(selector = selector, direction = direction, reason = reason)
            }
            "swipe" -> {
                val startX = requireCoordinate(obj, "startX")
                val startY = requireCoordinate(obj, "startY")
                val endX = requireCoordinate(obj, "endX")
                val endY = requireCoordinate(obj, "endY")
                val durationMs = obj.optLong("durationMs", 300L)
                if (durationMs !in SWIPE_DURATION_MIN..SWIPE_DURATION_MAX) {
                    error("swipe 'durationMs' must be between $SWIPE_DURATION_MIN and $SWIPE_DURATION_MAX")
                }
                AgentAction.Swipe(startX, startY, endX, endY, durationMs, reason)
            }
            "wait" -> {
                val ms = requireLong(obj, "ms")
                if (ms !in WAIT_MS_MIN..WAIT_MS_MAX) {
                    error("wait 'ms' must be between $WAIT_MS_MIN and $WAIT_MS_MAX")
                }
                AgentAction.Wait(ms, reason)
            }
            "back" -> AgentAction.Back(reason)
            "home" -> AgentAction.Home(reason)
            "open_app" -> {
                val packageName = obj.optString("packageName")
                if (packageName.isBlank()) error("open_app requires a non-blank 'packageName' field")
                if (packageName.length > MAX_PACKAGE_LENGTH) {
                    error("'packageName' exceeds $MAX_PACKAGE_LENGTH characters")
                }
                if (!PACKAGE_NAME_PATTERN.matches(packageName)) {
                    error("open_app 'packageName' must contain only letters, digits, dots and underscores")
                }
                AgentAction.OpenApp(packageName, reason)
            }
            "read_screen" -> AgentAction.ReadScreen(reason)
            "done" -> {
                val message = cappedString(obj.optString("message"), "message", MAX_MESSAGE_LENGTH)
                if (message.isBlank()) error("done requires a non-blank 'message' field")
                AgentAction.Done(message, reason)
            }
            "ask_user" -> {
                val message = cappedString(obj.optString("message"), "message", MAX_MESSAGE_LENGTH)
                if (message.isBlank()) error("ask_user requires a non-blank 'message' field")
                AgentAction.AskUser(message, reason)
            }
            else -> error("Unknown agent action: '$action'")
        }
    }

    private fun parseDirection(value: String): Direction = when (value.trim().lowercase()) {
        "up" -> Direction.UP
        "down" -> Direction.DOWN
        "left" -> Direction.LEFT
        "right" -> Direction.RIGHT
        else -> error("Unknown scroll direction: '$value'")
    }

    /** Returns the optional "selector" object, or null when absent. */
    private fun optSelector(obj: JSONObject): UiSelector? {
        val sel = obj.optJSONObject("selector") ?: return null
        val index = sel.optLong("index", 0L)
        if (index !in SELECTOR_INDEX_MIN..SELECTOR_INDEX_MAX) {
            error("selector 'index' must be between $SELECTOR_INDEX_MIN and $SELECTOR_INDEX_MAX")
        }
        return UiSelector(
            text = selString(sel, "text"),
            textContains = selString(sel, "textContains"),
            contentDesc = selString(sel, "contentDesc"),
            resourceId = selString(sel, "resourceId"),
            className = selString(sel, "className"),
            index = index.toInt(),
            nodeId = selNodeId(sel)
        ).takeIf { it.hasCriteria() }
            ?: error("selector must define at least one of: text, textContains, contentDesc, resourceId, className, nodeId")
    }

    /**
     * Reads the optional screen-node id from a selector. Accepts the `nodeId`
     * or `id` key (as an integer or an all-digit string) and validates the
     * range, so a stale or malformed reference fails loudly instead of
     * silently matching the wrong node.
     */
    private fun selNodeId(sel: JSONObject): Int? {
        val raw = when {
            sel.has("nodeId") && !sel.isNull("nodeId") -> sel.opt("nodeId")
            sel.has("id") && !sel.isNull("id") -> sel.opt("id")
            else -> null
        } ?: return null
        val value = when (raw) {
            is Number -> {
                val asDouble = raw.toDouble()
                if (asDouble != Math.rint(asDouble)) {
                    error("selector 'nodeId' must be an integer")
                }
                asDouble.toLong()
            }
            is String -> raw.trim().toLongOrNull()
                ?: error("selector 'nodeId' must be an integer")
            else -> error("selector 'nodeId' must be an integer")
        }
        if (value !in NODE_ID_MIN..NODE_ID_MAX) {
            error("selector 'nodeId' must be between $NODE_ID_MIN and $NODE_ID_MAX")
        }
        return value.toInt()
    }

    private fun requireSelector(obj: JSONObject, selector: UiSelector?): UiSelector =
        selector ?: error("${obj.optString("action")} requires a 'selector' object")

    private fun requireCoordinate(obj: JSONObject, field: String): Int {
        val value = requireLong(obj, field)
        if (value !in COORDINATE_MIN..COORDINATE_MAX) {
            error("swipe '$field' must be between $COORDINATE_MIN and $COORDINATE_MAX")
        }
        return value.toInt()
    }

    private fun requireLong(obj: JSONObject, field: String): Long =
        if (obj.has(field) && !obj.isNull(field)) obj.getLong(field)
        else error("Missing required field: '$field'")

    /** Rejects strings longer than [max] so huge payloads can't flow into actions. */
    private fun cappedString(value: String, field: String, max: Int): String {
        if (value.length > max) error("'$field' exceeds $max characters")
        return value
    }

    private fun selString(sel: JSONObject, field: String): String? =
        sel.optString(field).takeIf { it.isNotEmpty() }
            ?.let { cappedString(it, field, MAX_SELECTOR_STRING_LENGTH) }

    private fun UiSelector.hasCriteria(): Boolean =
        nodeId != null ||
            !text.isNullOrEmpty() || !textContains.isNullOrEmpty() ||
            !contentDesc.isNullOrEmpty() || !resourceId.isNullOrEmpty() ||
            !className.isNullOrEmpty()

    private fun error(message: String): Nothing = throw IllegalArgumentException(message)
}