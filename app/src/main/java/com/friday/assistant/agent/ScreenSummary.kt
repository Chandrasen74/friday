package com.friday.assistant.agent

/**
 * One captured snapshot of the screen: the focused app plus the tree of
 * [ScreenNode]s found in it. Pure data; formatting for LLM context is done
 * by [ScreenSummaryFormatter].
 */
data class ScreenSummary(
    val packageName: String?,
    val activityName: String?,
    val nodes: List<ScreenNode>,
    val capturedAtMs: Long = System.currentTimeMillis()
)