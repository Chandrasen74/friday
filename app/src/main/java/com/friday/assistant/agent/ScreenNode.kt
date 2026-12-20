package com.friday.assistant.agent

/**
 * A single view node captured from the accessibility tree in one snapshot.
 * [id] is a stable index assigned within the snapshot (used as the `@id`
 * reference in [ScreenSummaryFormatter] output and [AgentAction] selectors).
 */
data class ScreenNode(
    val id: Int, // stable index within a snapshot
    val className: String? = null,
    val packageName: String? = null,
    val text: String? = null,
    val contentDesc: String? = null,
    val viewId: String? = null,
    val bounds: String? = null, // "left,top,right,bottom"
    val clickable: Boolean = false,
    val longClickable: Boolean = false,
    val editable: Boolean = false,
    val scrollable: Boolean = false,
    val enabled: Boolean = true,
    val focused: Boolean = false,
    val selected: Boolean = false,
    val children: List<ScreenNode> = emptyList()
)