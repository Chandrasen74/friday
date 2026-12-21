package com.friday.assistant.agent

/**
 * Readiness checks for the screen snapshot handed to the planner.
 *
 * A fixed pre-capture delay is only a guess that the composer has cleared and
 * Compose has recomposed. This policy turns that guess into an observable
 * condition: the snapshot is usable only when the accessibility service
 * returned nodes and the composer no longer holds the just-sent draft in an
 * editable field. Polling [editableContainsDraft] (see ChatViewModel) waits
 * for the real state instead of trusting the clock, and [validate] produces a
 * clear failure message when the wrong screen (or no screen) was captured.
 *
 * Pure Kotlin: unit-tested with hand-built [ScreenSummary] trees.
 */
object AgentCapturePolicy {

    /** Drafts shorter than this are too ambiguous to match safely. */
    const val MIN_DRAFT_MATCH_CHARS = 4

    const val NO_SCREEN_MESSAGE =
        "Could not read the screen. Check that F.R.I.D.A.Y. is enabled in Android " +
            "Accessibility settings, then try the task again."

    const val DRAFT_STILL_VISIBLE_MESSAGE =
        "The message box still shows your draft, so the screen was not ready. " +
            "Wait a moment and try the task again."

    /**
     * True when an editable node still contains [draft], i.e. the composer has
     * not cleared yet and the planner would see (and could click) the draft.
     * Matching normalises whitespace and ignores case; drafts shorter than
     * [MIN_DRAFT_MATCH_CHARS] never match.
     */
    fun editableContainsDraft(summary: ScreenSummary, draft: String): Boolean {
        val needle = normalize(draft)
        if (needle.length < MIN_DRAFT_MATCH_CHARS) return false
        return summary.nodes.asSequence()
            .flatMap { it.asSequence() }
            .any { node -> node.editable && normalize(node.text).contains(needle) }
    }

    /**
     * Returns a user-facing failure message when [summary] cannot be planned
     * against, or null when it is usable. A null/empty snapshot means the
     * accessibility service is gone or the active window had no content; a
     * draft still in an editable field means the screen is mid-recomposition.
     */
    fun validate(summary: ScreenSummary?, draft: String): String? = when {
        summary == null -> NO_SCREEN_MESSAGE
        summary.nodes.isEmpty() -> NO_SCREEN_MESSAGE
        editableContainsDraft(summary, draft) -> DRAFT_STILL_VISIBLE_MESSAGE
        else -> null
    }

    private fun normalize(value: String?): String =
        value.orEmpty().trim().replace(WHITESPACE, " ").lowercase()

    private fun ScreenNode.asSequence(): Sequence<ScreenNode> =
        sequence {
            yield(this@asSequence)
            for (child in children) yieldAll(child.asSequence())
        }

    private val WHITESPACE = Regex("\\s+")
}
