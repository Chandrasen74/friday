package com.friday.assistant.agent

import android.view.accessibility.AccessibilityNodeInfo

/**
 * Pure selector-matching logic shared by the node-tree reader and the action
 * executor.
 *
 * A node matches a [UiSelector] when it satisfies **every** non-null criterion.
 * [UiSelector.index] is *not* applied here: the caller collects all matches in
 * traversal order and picks the one at [UiSelector.index]. Keeping selection
 * separate from matching keeps this function trivially unit-testable against
 * the plain [ScreenNode] model.
 *
 * Field mapping:
 * - [UiSelector.text]        <-> node text (exact)
 * - [UiSelector.textContains] <-> node text (substring)
 * - [UiSelector.contentDesc] <-> node content description (exact)
 * - [UiSelector.resourceId]  <-> node view id / `viewIdResourceName` (exact)
 * - [UiSelector.className]   <-> node class name (exact)
 * - [UiSelector.nodeId]      <-> [ScreenNode.id] (exact); only honored by the
 *   [ScreenNode] overload. Live [AccessibilityNodeInfo] objects carry no
 *   stable screen-node id, so the overload below ignores [UiSelector.nodeId]
 *   and matches on the remaining criteria (node-id resolution happens in the
 *   action executor against the current tree snapshot instead).
 */
object UiSelectorMatcher {

    /** Matches a captured [ScreenNode]. Pure; safe to unit-test without Android. */
    fun matches(node: ScreenNode, selector: UiSelector): Boolean {
        if (selector.nodeId != null && node.id != selector.nodeId) return false
        return matchesCore(
            text = node.text,
            contentDesc = node.contentDesc,
            viewId = node.viewId,
            className = node.className,
            selector = selector
        )
    }

    /**
     * Matches a live [AccessibilityNodeInfo] from the accessibility tree.
     * [UiSelector.nodeId] is deliberately ignored here: live nodes have no
     * stable id. Callers that must act on a node id should resolve it against
     * the tree snapshot first (see `AccessibilityActionExecutor`).
     */
    fun matches(node: AccessibilityNodeInfo, selector: UiSelector): Boolean =
        try {
            matchesCore(
                text = node.text?.toString(),
                contentDesc = node.contentDescription?.toString(),
                viewId = node.viewIdResourceName,
                className = node.className?.toString(),
                selector = selector
            )
        } catch (e: Exception) {
            // Stale/recycled node: treat as a non-match instead of throwing.
            false
        }

    private fun matchesCore(
        text: String?,
        contentDesc: String?,
        viewId: String?,
        className: String?,
        selector: UiSelector
    ): Boolean {
        if (selector.text != null && text != selector.text) return false
        if (selector.textContains != null &&
            (text == null || !text.contains(selector.textContains))
        ) return false
        if (selector.contentDesc != null && contentDesc != selector.contentDesc) return false
        if (selector.resourceId != null && viewId != selector.resourceId) return false
        if (selector.className != null && className != selector.className) return false
        return true
    }
}