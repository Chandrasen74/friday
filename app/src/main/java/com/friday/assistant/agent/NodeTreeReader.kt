package com.friday.assistant.agent

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Reads a live accessibility tree rooted at an [AccessibilityNodeInfo] and
 * converts it into a [ScreenSummary] the rest of the agent can reason about.
 *
 * The traversal is depth-first, bounded by [MAX_DEPTH] (nesting level) and
 * [MAX_NODES] (total nodes captured) so a pathological tree cannot exhaust
 * memory or stall the control loop. Nodes are visited parent-before-child and
 * each receives a stable incremental [ScreenNode.id] within the snapshot, which
 * is the reference used by [ScreenSummaryFormatter] output and by
 * [AgentAction] selectors.
 *
 * Notes:
 * - [AccessibilityNodeInfo.getChild] may return null; null children are skipped.
 * - Nodes are never recycled here: the accessibility framework owns their
 *   lifecycle and recycling a node we did not create risks use-after-recycle
 *   crashes in the system server.
 * - Off-screen nodes are intentionally kept (the tree is small and bounded);
 *   filtering is left to [ScreenSummaryFormatter.isMeaningful].
 */
object NodeTreeReader {

    private const val MAX_DEPTH = 30
    private const val MAX_NODES = 400

    /**
     * Captures [root] into a [ScreenSummary]. When [root] is null (no window,
     * service not connected) an empty summary is returned rather than throwing.
     *
     * [packageName] and [activityName] describe the focused app; callers pass
     * whatever they know (the root node's package, the current activity, etc.).
     */
    fun read(
        root: AccessibilityNodeInfo?,
        packageName: String?,
        activityName: String?
    ): ScreenSummary {
        if (root == null) {
            return ScreenSummary(packageName, activityName, emptyList())
        }
        val state = TraversalState()
        val rootNode = build(root, depth = 0, state = state)
            ?: return ScreenSummary(packageName, activityName, emptyList())
        return ScreenSummary(packageName, activityName, listOf(rootNode))
    }

    private fun build(
        node: AccessibilityNodeInfo,
        depth: Int,
        state: TraversalState
    ): ScreenNode? {
        if (depth > MAX_DEPTH || state.isFull) return null
        val id = state.nextId()
        val children = mutableListOf<ScreenNode>()
        if (depth < MAX_DEPTH && !state.isFull) {
            // childCount/getChild can throw on a stale/recycled node; treat the
            // node as childless rather than aborting the whole capture.
            val childCount = try {
                node.childCount
            } catch (e: Exception) {
                0
            }
            for (i in 0 until childCount) {
                val child = try {
                    node.getChild(i)
                } catch (e: Exception) {
                    null
                } ?: continue
                build(child, depth + 1, state)?.let { children.add(it) }
            }
        }
        // Reading any single property of a stale node throws; skip that node
        // (return null) instead of letting the exception escape read().
        return try {
            ScreenNode(
                id = id,
                className = node.className?.toString(),
                packageName = node.packageName?.toString(),
                text = node.text?.toString(),
                contentDesc = node.contentDescription?.toString(),
                viewId = node.viewIdResourceName,
                bounds = boundsToString(node),
                clickable = node.isClickable,
                longClickable = node.isLongClickable,
                editable = node.isEditable,
                scrollable = node.isScrollable,
                enabled = node.isEnabled,
                focused = node.isFocused,
                selected = node.isSelected,
                children = children
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun boundsToString(node: AccessibilityNodeInfo): String? {
        val rect = Rect()
        // getBoundsInScreen can throw on a stale/recycled node.
        return try {
            node.getBoundsInScreen(rect)
            if (rect.isEmpty) null else "${rect.left},${rect.top},${rect.right},${rect.bottom}"
        } catch (e: Exception) {
            null
        }
    }

    /** Mutable counters shared across a single [read] traversal. */
    private class TraversalState {
        private var next = 0

        /** True once [MAX_NODES] nodes have been assigned. */
        val isFull: Boolean get() = next >= MAX_NODES

        fun nextId(): Int = next++
    }
}