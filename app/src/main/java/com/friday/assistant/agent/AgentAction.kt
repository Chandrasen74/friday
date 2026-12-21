package com.friday.assistant.agent

/**
 * Criteria used to find a view node on screen via the AccessibilityService.
 * All fields are optional except [index]; a selector matches when a node
 * satisfies every non-null criterion. [index] picks which matching node to
 * use (0 = first match).
 *
 * [nodeId] references the `[@id]` labels emitted by [ScreenSummaryFormatter]:
 * the incremental id [NodeTreeReader] assigns to each node of the latest
 * screen snapshot. When set it is a direct reference: the executor resolves
 * it against the current tree instead of scanning by criteria, and
 * [UiSelectorMatcher.matches] over live [android.view.accessibility.AccessibilityNodeInfo]
 * nodes ignores it (live nodes carry no stable screen-node id). If the id is
 * stale and the selector also carries descriptive criteria, the executor
 * falls back to scanning by those criteria; a nodeId-only selector has no
 * fallback (see [resolveSelector]).
 */
data class UiSelector(
    val text: String? = null,
    val textContains: String? = null,
    val contentDesc: String? = null,
    val resourceId: String? = null,
    val className: String? = null,
    val index: Int = 0,
    val nodeId: Int? = null
)

enum class Direction { UP, DOWN, LEFT, RIGHT }

/**
 * A single step the agent can ask the control loop to perform.
 * [reason] is a short human-readable label for UI/logging and is never
 * required.
 */
sealed interface AgentAction {
    val reason: String?

    data class Click(
        val selector: UiSelector,
        override val reason: String? = null
    ) : AgentAction

    data class LongClick(
        val selector: UiSelector,
        override val reason: String? = null
    ) : AgentAction

    data class TypeText(
        val selector: UiSelector,
        val text: String,
        val clearFirst: Boolean = false,
        override val reason: String? = null
    ) : AgentAction

    data class Scroll(
        val selector: UiSelector? = null,
        val direction: Direction = Direction.DOWN,
        override val reason: String? = null
    ) : AgentAction

    data class Swipe(
        val startX: Int,
        val startY: Int,
        val endX: Int,
        val endY: Int,
        val durationMs: Long = 300,
        override val reason: String? = null
    ) : AgentAction

    data class Wait(
        val ms: Long,
        override val reason: String? = null
    ) : AgentAction

    data class Back(
        override val reason: String? = null
    ) : AgentAction

    data class Home(
        override val reason: String? = null
    ) : AgentAction

    data class OpenApp(
        val packageName: String,
        override val reason: String? = null
    ) : AgentAction

    /** Capture the current screen state and return a summary (no visible change). */
    data class ReadScreen(
        override val reason: String? = null
    ) : AgentAction

    /** The task is complete; [message] is the final answer for the user. */
    data class Done(
        val message: String,
        override val reason: String? = null
    ) : AgentAction

    /** The agent needs input from the user before it can continue. */
    data class AskUser(
        val message: String,
        override val reason: String? = null
    ) : AgentAction
}

/** Outcome of executing one [AgentAction]. */
data class AgentActionResult(
    val ok: Boolean,
    val message: String = "",
    val screenSummary: String? = null,
    /**
     * Why the action did not run, when the UI should say more than "failed".
     * A user denial or an unanswered confirmation is a deliberate stop, not a
     * malfunction, so the run card renders it as "Stopped" instead of a red
     * error.
     */
    val reason: AgentResultReason = AgentResultReason.OTHER
)

/** Non-error reasons an [AgentActionResult] can carry. */
enum class AgentResultReason {
    /** Any other failure (element not found, service gone, ...). */
    OTHER,

    /** The user denied the confirmation dialog. */
    DENIED,

    /** The confirmation dialog was never answered before its timeout. */
    TIMED_OUT,

    /** The confirmation could not be requested at all (broken UI wiring). */
    CONFIRMATION_FAILED
}