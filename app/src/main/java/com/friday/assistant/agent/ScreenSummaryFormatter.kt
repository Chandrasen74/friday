package com.friday.assistant.agent

/**
 * Formats a [ScreenSummary] into compact plain text suitable for LLM context.
 *
 * Output shape:
 * ```
 * App: <package> Activity: <activity>
 * [@12] Button "Search" id=com.app:id/search clickable bounds=0,100,200,300
 *   [@13] TextView "Result"
 * ```
 *
 * Rules:
 * - Only meaningful nodes are listed (a node is meaningful when it has
 *   non-blank text/contentDesc/viewId or is clickable/editable/scrollable).
 *   Blank text/contentDesc/viewId are treated as absent, so empty `""`
 *   quotes are never rendered.
 * - Children of a meaningful node are indented by 2 spaces per nesting
 *   level. A skipped (meaningless) container does not add indentation:
 *   its children render at the same depth the container would have had.
 * - Text and content descriptions are truncated to 80 characters (never
 *   splitting a surrogate pair), then escaped so untrusted content cannot
 *   break out of its quotes or inject lines: `\` becomes `\\`, `"` becomes
 *   `\"`, newline becomes `\n`, carriage return becomes `\r`, tab becomes
 *   `\t`. Because escaping happens after truncation, a field may occupy up
 *   to twice the truncation length.
 * - Flags rendered when set: clickable, longClickable, editable,
 *   scrollable, focused, selected, and disabled (when `enabled == false`).
 * - Total output is capped at [maxChars]; when exceeded the tail is cut and
 *   `... (truncated)` is appended (the marker counts toward the cap).
 */
object ScreenSummaryFormatter {

    private const val TRUNCATION_MARKER = "... (truncated)"
    private const val MAX_TEXT_LENGTH = 80

    fun format(summary: ScreenSummary, maxChars: Int = 6000): String {
        val sb = StringBuilder()
        sb.append("App: ").append(summary.packageName ?: "unknown")
            .append(" Activity: ").append(summary.activityName ?: "unknown")
            .append('\n')
        for (node in summary.nodes) {
            renderNode(node, depth = 0, sb = sb)
        }
        val output = sb.toString()
        if (output.length <= maxChars) return output
        val keep = (maxChars - TRUNCATION_MARKER.length).coerceAtLeast(0)
        return output.substring(0, keep.coerceAtMost(output.length)) + TRUNCATION_MARKER
    }

    private fun renderNode(node: ScreenNode, depth: Int, sb: StringBuilder) {
        val meaningful = isMeaningful(node)
        if (meaningful) {
            val parts = mutableListOf("[@${node.id}]")
            node.className?.substringAfterLast('.')?.let { parts += it }
            node.text?.takeIf { it.isNotBlank() }?.let { parts += "\"${escape(truncate(it))}\"" }
            node.contentDesc?.takeIf { it.isNotBlank() }?.let { parts += "desc=\"${escape(truncate(it))}\"" }
            node.viewId?.takeIf { it.isNotBlank() }?.let { parts += "id=$it" }
            if (node.clickable) parts += "clickable"
            if (node.longClickable) parts += "longClickable"
            if (node.editable) parts += "editable"
            if (node.scrollable) parts += "scrollable"
            if (node.focused) parts += "focused"
            if (node.selected) parts += "selected"
            if (!node.enabled) parts += "disabled"
            node.bounds?.let { parts += "bounds=$it" }
            sb.append("  ".repeat(depth)).append(parts.joinToString(" ")).append('\n')
        }
        // A skipped container must not inflate the depth of its children.
        val childDepth = if (meaningful) depth + 1 else depth
        for (child in node.children) {
            renderNode(child, childDepth, sb)
        }
    }

    private fun isMeaningful(node: ScreenNode): Boolean =
        !node.text.isNullOrBlank() ||
            !node.contentDesc.isNullOrBlank() ||
            !node.viewId.isNullOrBlank() ||
            node.clickable ||
            node.editable ||
            node.scrollable

    /** Truncates to [MAX_TEXT_LENGTH], never splitting a surrogate pair. */
    private fun truncate(text: String): String {
        if (text.length <= MAX_TEXT_LENGTH) return text
        var cut = MAX_TEXT_LENGTH
        if (Character.isHighSurrogate(text[cut - 1])) cut--
        return text.substring(0, cut)
    }

    /** Escapes untrusted text so it cannot break out of quotes or inject lines. */
    private fun escape(text: String): String = text
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "\\r")
        .replace("\t", "\\t")
}