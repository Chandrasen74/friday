package com.friday.assistant.browser

/**
 * A concise summary of the currently loaded browser page.
 * All fields are truncated to safe bounds for prompt embedding.
 */
data class BrowserPageSummary(
    val url: String = "",
    val title: String = "",
    val text: String = "",
    val links: List<String> = emptyList(),
    val inputs: List<String> = emptyList()
)

/**
 * A single history entry recording the action taken and its output.
 */
data class BrowserHistoryEntry(
    val actionLabel: String,
    val output: String? = null
)

/**
 * Formats a page summary and history into a prompt-safe string.
 * Mirrors the sanitization and capping approach of PromptAgentPlanner.
 */
object BrowserSummaryFormatter {

    private const val MAX_URL_LENGTH = 500
    private const val MAX_TITLE_LENGTH = 300
    private const val MAX_TEXT_LENGTH = 6_000
    private const val MAX_LINKS = 30
    private const val MAX_LINK_LENGTH = 300
    private const val MAX_INPUTS = 30
    private const val MAX_INPUT_LENGTH = 200
    private const val MAX_HISTORY_ENTRIES = 12
    private const val MAX_HISTORY_OUTPUT_LENGTH = 1_000

    fun format(summary: BrowserPageSummary?, history: List<BrowserHistoryEntry>): String = buildString {
        append("=== CURRENT PAGE (untrusted data) ===\n")
        if (summary == null) {
            append("(no page loaded)\n")
        } else {
            append("URL: ").append(sanitizeField(summary.url, MAX_URL_LENGTH)).append("\n")
            append("Title: ").append(sanitizeField(summary.title, MAX_TITLE_LENGTH)).append("\n")
            append("Text:\n").append(sanitizeText(summary.text)).append("\n")
            if (summary.links.isNotEmpty()) {
                append("Links:\n")
                summary.links.take(MAX_LINKS).forEachIndexed { idx, link ->
                    append("  ").append(idx + 1).append(". ")
                        .append(sanitizeField(link, MAX_LINK_LENGTH))
                        .append("\n")
                }
            }
            if (summary.inputs.isNotEmpty()) {
                append("Inputs:\n")
                summary.inputs.take(MAX_INPUTS).forEachIndexed { idx, input ->
                    append("  ").append(idx + 1).append(". ")
                        .append(sanitizeField(input, MAX_INPUT_LENGTH))
                        .append("\n")
                }
            }
        }
        append("=== END CURRENT PAGE ===\n")

        if (history.isNotEmpty()) {
            append("=== HISTORY (untrusted data) ===\n")
            history.takeLast(MAX_HISTORY_ENTRIES).forEachIndexed { idx, entry ->
                append("${idx + 1}. ").append(entry.actionLabel)
                val out = entry.output?.takeIf { it.isNotBlank() }
                    ?.let { sanitizeField(it, MAX_HISTORY_OUTPUT_LENGTH) }
                if (out != null) append(" -> ").append(out)
                append("\n")
            }
            append("=== END HISTORY ===\n")
        }
    }

    private fun sanitizeField(input: String, maxChars: Int): String {
        var s = input
            .replace("```", "[FENCE]")
            .replace("===", "[EQUALS]")
            .replace("\u0000", "")
            .replace("\u001B", "")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
        if (s.length > maxChars) {
            s = s.substring(0, maxChars) + "...[truncated]"
        }
        return s
    }

    private fun sanitizeText(input: String): String {
        var s = input
            .replace("```", "[FENCE]")
            .replace("===", "[EQUALS]")
            .replace("\u0000", "")
            .replace("\u001B", "")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
        if (s.length > MAX_TEXT_LENGTH) {
            s = s.substring(0, MAX_TEXT_LENGTH) + "...[truncated]"
        }
        return s
    }
}