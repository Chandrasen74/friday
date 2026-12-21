package com.friday.assistant.agent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Executes [AgentAction]s against the live UI through an [AccessibilityService].
 *
 * The service is read lazily via [serviceProvider] on every call because the
 * system can bind and destroy the accessibility service at any time; the
 * provider lets the caller decide how to obtain the current instance (for
 * example `FridayAccessibilityService.instance`).
 *
 * Safety: every Android interaction is null-tolerant. A missing service, a
 * missing root, a stale/recycled node, or a failed gesture yields an
 * [AgentActionResult] with `ok = false` and a human-readable message rather
 * than throwing. Nodes are never recycled here.
 */
class AccessibilityActionExecutor(
    private val serviceProvider: () -> AccessibilityService?
) {

    /**
     * Performs [action]. [currentRoot] supplies the current window root; it is
     * invoked once per call and the resulting tree is used for node lookups.
     */
    suspend fun execute(
        action: AgentAction,
        currentRoot: () -> AccessibilityNodeInfo?
    ): AgentActionResult {
        val service = serviceProvider()
            ?: return AgentActionResult(false, "Accessibility service is not connected")
        val root = currentRoot()
        return when (action) {
            is AgentAction.Click -> click(service, root, action)
            is AgentAction.LongClick -> longClick(service, root, action)
            is AgentAction.TypeText -> typeText(service, root, action)
            is AgentAction.Scroll -> scroll(service, root, action)
            is AgentAction.Swipe -> swipe(service, action)
            is AgentAction.Wait -> {
                // Defensive cap: never let a parsed wait pin the agent for
                // minutes; clamp to [1ms, 30s].
                val ms = action.ms.coerceIn(1L, 30_000L)
                delay(ms)
                AgentActionResult(true, "Waited $ms ms")
            }
            is AgentAction.Back ->
                globalAction(service, AccessibilityService.GLOBAL_ACTION_BACK, "Back")
            is AgentAction.Home ->
                globalAction(service, AccessibilityService.GLOBAL_ACTION_HOME, "Home")
            is AgentAction.OpenApp ->
                AgentActionResult(false, "Opening apps by package name is not supported in this stage")
            is AgentAction.ReadScreen -> readScreen(root)
            is AgentAction.Done -> AgentActionResult(true, action.message)
            is AgentAction.AskUser -> AgentActionResult(true, action.message)
        }
    }

    /**
     * Resolves a trustworthy, user-visible label for [selector] against the
     * current tree, or null when the selector does not resolve or the node has
     * no usable label. Only text, content description and view id count: a
     * generic class name ("android.widget.FrameLayout") is not a trustworthy
     * description for a confirmation dialog, so it is never returned. Used by
     * [AgentBridge.describeTarget] to gate nodeId-only actions.
     */
    fun labelFor(
        selector: UiSelector,
        currentRoot: () -> AccessibilityNodeInfo?
    ): String? {
        val node = findNode(currentRoot(), selector) ?: return null
        return try {
            node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                ?: node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                ?: node.viewIdResourceName?.substringAfterLast('/')?.trim()?.takeIf { it.isNotEmpty() }
        } catch (e: Exception) {
            null
        }
    }

    // region Click / LongClick

    private suspend fun click(
        service: AccessibilityService,
        root: AccessibilityNodeInfo?,
        action: AgentAction.Click
    ): AgentActionResult {
        val matched = findNode(root, action.selector) ?: return notFound(action.selector)
        val target = clickableTarget(matched)
        if (safePerformAction(target, AccessibilityNodeInfo.ACTION_CLICK)) {
            return AgentActionResult(true, "Clicked ${describe(matched)}")
        }
        val center = centerOf(target)
        if (center != null && performTap(service, center.x, center.y)) {
            return AgentActionResult(true, "Tapped ${describe(matched)} at ${center.x},${center.y}")
        }
        return AgentActionResult(false, "Could not click ${describe(matched)}")
    }

    private suspend fun longClick(
        service: AccessibilityService,
        root: AccessibilityNodeInfo?,
        action: AgentAction.LongClick
    ): AgentActionResult {
        val matched = findNode(root, action.selector) ?: return notFound(action.selector)
        val target = clickableTarget(matched)
        if (safePerformAction(target, AccessibilityNodeInfo.ACTION_LONG_CLICK)) {
            return AgentActionResult(true, "Long-clicked ${describe(matched)}")
        }
        val center = centerOf(target)
        if (center != null && performLongPress(service, center.x, center.y)) {
            return AgentActionResult(true, "Long-pressed ${describe(matched)} at ${center.x},${center.y}")
        }
        return AgentActionResult(false, "Could not long-click ${describe(matched)}")
    }

    // endregion

    // region TypeText

    private suspend fun typeText(
        service: AccessibilityService,
        root: AccessibilityNodeInfo?,
        action: AgentAction.TypeText
    ): AgentActionResult {
        val matched = findNode(root, action.selector) ?: return notFound(action.selector)
        // A stale/recycled node throws on property access; treat an unreadable
        // focus state as "not focused" and attempt to focus it anyway.
        val alreadyFocused = try {
            matched.isFocused
        } catch (e: Exception) {
            false
        }
        if (!alreadyFocused) {
            safePerformAction(matched, AccessibilityNodeInfo.ACTION_FOCUS)
        }
        // ACTION_SET_TEXT replaces the existing text anyway, but honor the
        // flag explicitly: clear first so a node whose app intercepts the
        // set is still reset before the final text is applied.
        if (action.clearFirst) {
            val clearArgs = Bundle().apply {
                putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    ""
                )
            }
            safePerformAction(matched, AccessibilityNodeInfo.ACTION_SET_TEXT, clearArgs)
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, action.text)
        }
        return if (safePerformAction(matched, AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            AgentActionResult(true, "Typed into ${describe(matched)}")
        } else {
            AgentActionResult(false, "Could not type into ${describe(matched)}")
        }
    }

    // endregion

    // region Scroll / Swipe

    private suspend fun scroll(
        service: AccessibilityService,
        root: AccessibilityNodeInfo?,
        action: AgentAction.Scroll
    ): AgentActionResult {
        val selector = action.selector
        if (selector != null) {
            val node = findNode(root, selector)
            if (node != null && isScrollable(node)) {
                val forward = action.direction == Direction.DOWN || action.direction == Direction.RIGHT
                val scrollAction = if (forward) {
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                } else {
                    AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                }
                if (safePerformAction(node, scrollAction)) {
                    return AgentActionResult(true, "Scrolled ${action.direction}")
                }
            }
        }
        return gestureScroll(service, action.direction)
    }

    private suspend fun gestureScroll(
        service: AccessibilityService,
        direction: Direction
    ): AgentActionResult {
        val metrics = service.resources.displayMetrics
        val w = metrics.widthPixels
        val h = metrics.heightPixels
        val coords = when (direction) {
            Direction.DOWN -> intArrayOf(w / 2, (h * 0.70f).toInt(), w / 2, (h * 0.30f).toInt())
            Direction.UP -> intArrayOf(w / 2, (h * 0.30f).toInt(), w / 2, (h * 0.70f).toInt())
            Direction.LEFT -> intArrayOf((w * 0.70f).toInt(), h / 2, (w * 0.30f).toInt(), h / 2)
            Direction.RIGHT -> intArrayOf((w * 0.30f).toInt(), h / 2, (w * 0.70f).toInt(), h / 2)
        }
        return if (performSwipe(service, coords[0], coords[1], coords[2], coords[3], DEFAULT_SWIPE_MS)) {
            AgentActionResult(true, "Swiped ${direction}")
        } else {
            AgentActionResult(false, "Could not swipe ${direction}")
        }
    }

    private suspend fun swipe(
        service: AccessibilityService,
        action: AgentAction.Swipe
    ): AgentActionResult {
        val duration = action.durationMs.coerceIn(1L, 10_000L)
        val metrics = service.resources.displayMetrics
        val startX = clampCoord(action.startX, metrics.widthPixels)
        val startY = clampCoord(action.startY, metrics.heightPixels)
        val endX = clampCoord(action.endX, metrics.widthPixels)
        val endY = clampCoord(action.endY, metrics.heightPixels)
        val ok = performSwipe(service, startX, startY, endX, endY, duration)
        return if (ok) {
            AgentActionResult(true, "Swiped from $startX,$startY to $endX,$endY")
        } else {
            AgentActionResult(false, "Could not swipe")
        }
    }

    // endregion

    // region Global actions / read screen

    private fun globalAction(
        service: AccessibilityService,
        action: Int,
        label: String
    ): AgentActionResult {
        return if (service.performGlobalAction(action)) {
            AgentActionResult(true, "$label performed")
        } else {
            AgentActionResult(false, "Could not perform $label")
        }
    }

    private fun readScreen(root: AccessibilityNodeInfo?): AgentActionResult {
        if (root == null) {
            return AgentActionResult(
                false,
                "No screen content available (accessibility service not connected or no active window)"
            )
        }
        // packageName may be null (e.g. secure/system windows); NodeTreeReader
        // and ScreenSummaryFormatter both accept a null package name.
        val packageName = root.packageName?.toString()
        val summary = NodeTreeReader.read(root, packageName, activityName = null)
        val formatted = ScreenSummaryFormatter.format(summary)
        return AgentActionResult(true, "Screen captured", screenSummary = formatted)
    }

    // endregion

    // region Node finding

    /**
     * Finds the node [selector] points at. When [UiSelector.nodeId] is set it
     * is resolved from the tree snapshot by [findByTreeIndex]; if the selector
     * also carries descriptive criteria the resolved live node is re-verified
     * against them (the id came from an earlier [NodeTreeReader] capture and the
     * screen may have changed). If the id is stale or the resolved node fails
     * that verification, a selector with descriptive criteria falls back to the
     * breadth-first criteria scan (see [resolveSelector]) instead of failing, so
     * a live node satisfying the criteria can still be found after the tree
     * changed. A nodeId-only selector has no fallback: a stale id resolves to
     * null. Returns null when the root is null or no node matches. Scanning is
     * capped at [MAX_SCAN_NODES] to bound work on large trees.
     */
    private fun findNode(root: AccessibilityNodeInfo?, selector: UiSelector): AccessibilityNodeInfo? {
        if (root == null) return null
        return resolveSelector(
            selector = selector,
            hasDescriptiveCriteria = hasDescriptiveCriteria(selector),
            resolveById = { nodeId -> findByTreeIndex(root, nodeId) },
            matches = { node, sel -> UiSelectorMatcher.matches(node, sel) },
            findDescriptive = { findByDescriptiveCriteria(root, selector) }
        )
    }

    /**
     * Breadth-first scan for the [UiSelector.index]-th node satisfying
     * [selector]'s descriptive criteria. [UiSelectorMatcher] ignores
     * [UiSelector.nodeId] on live nodes, so this is a pure criteria scan and
     * verifies every non-null criterion of [selector]. Scanning is capped at
     * [MAX_SCAN_NODES].
     */
    private fun findByDescriptiveCriteria(
        root: AccessibilityNodeInfo,
        selector: UiSelector
    ): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var scanned = 0
        var matchCount = 0
        while (queue.isNotEmpty() && scanned < MAX_SCAN_NODES) {
            val node = queue.removeFirst()
            scanned++
            // Nodes can be recycled/stale between captures; skip any node
            // whose properties cannot be read instead of throwing.
            try {
                if (UiSelectorMatcher.matches(node, selector)) {
                    if (matchCount == selector.index) return node
                    matchCount++
                }
                for (i in 0 until node.childCount) {
                    val child = node.getChild(i) ?: continue
                    queue.addLast(child)
                }
            } catch (e: Exception) {
                continue
            }
        }
        return null
    }

    /**
     * Resolves a screen-summary node id ([UiSelector.nodeId], the `[@id]`
     * label from [ScreenSummaryFormatter]) to a live node.
     *
     * [NodeTreeReader] numbers nodes in depth-first pre-order (a node is
     * numbered before its children) over the same tree, bounded by depth and
     * total node count. This walks the live tree in exactly that order and
     * returns the node at position [nodeId], so the id can be mapped back to
     * a live node without any per-node bookkeeping. The traversal caps below
     * must stay in sync with [NodeTreeReader]'s bounds, otherwise ids resolve
     * to the wrong node.
     *
     * Returns null when [nodeId] is out of range for the current tree (the
     * screen changed since the snapshot) or a node could not be fetched.
     */
    private fun findByTreeIndex(root: AccessibilityNodeInfo, nodeId: Int): AccessibilityNodeInfo? {
        val counter = intArrayOf(0)
        return walkByTreeIndex(root, depth = 0, nodeId = nodeId, counter = counter)
    }

    private fun walkByTreeIndex(
        node: AccessibilityNodeInfo,
        depth: Int,
        nodeId: Int,
        counter: IntArray
    ): AccessibilityNodeInfo? {
        if (depth > MAX_TREE_DEPTH || counter[0] >= MAX_TREE_NODES) return null
        val position = counter[0]
        counter[0]++
        if (position == nodeId) return node
        if (depth < MAX_TREE_DEPTH && counter[0] < MAX_TREE_NODES) {
            // Stale/recycled nodes throw on property access; skip them and
            // keep walking so pre-order numbering stays consistent.
            val childCount = try {
                node.childCount
            } catch (e: Exception) {
                return null
            }
            for (i in 0 until childCount) {
                val child = try {
                    node.getChild(i)
                } catch (e: Exception) {
                    null
                } ?: continue
                walkByTreeIndex(child, depth + 1, nodeId, counter)?.let { return it }
            }
        }
        return null
    }

    /**
     * Returns the nearest clickable ancestor of [node] (inclusive), or [node]
     * itself when nothing clickable is found within [MAX_ANCESTOR_HOPS].
     */
    private fun clickableTarget(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        var current = node
        var hops = 0
        while (current != null && hops < MAX_ANCESTOR_HOPS) {
            // Property/parent access can throw on a stale/recycled node; fall
            // back to the node we started with instead of crashing.
            val clickable: Boolean
            val parent: AccessibilityNodeInfo?
            try {
                clickable = current.isClickable
                parent = current.parent
            } catch (e: Exception) {
                return node
            }
            if (clickable) return current
            current = parent
            hops++
        }
        return node
    }

    /** Null-safe scrollable probe: a stale node is treated as not scrollable. */
    private fun isScrollable(node: AccessibilityNodeInfo?): Boolean =
        try {
            node?.isScrollable == true
        } catch (e: Exception) {
            false
        }

    private fun centerOf(node: AccessibilityNodeInfo?): Point? {
        if (node == null) return null
        val rect = Rect()
        // getBoundsInScreen can throw on a stale/recycled node.
        try {
            node.getBoundsInScreen(rect)
        } catch (e: Exception) {
            return null
        }
        if (rect.isEmpty) return null
        return Point(rect.centerX(), rect.centerY())
    }

    // endregion

    // region Gestures

    private suspend fun performTap(service: AccessibilityService, x: Int, y: Int): Boolean =
        dispatchStroke(service, x, y, x, y, TAP_DURATION_MS)

    private suspend fun performLongPress(service: AccessibilityService, x: Int, y: Int): Boolean =
        dispatchStroke(service, x, y, x, y, LONG_PRESS_DURATION_MS)

    private suspend fun performSwipe(
        service: AccessibilityService,
        startX: Int,
        startY: Int,
        endX: Int,
        endY: Int,
        durationMs: Long
    ): Boolean = dispatchStroke(service, startX, startY, endX, endY, durationMs)

    /**
     * Dispatches a single-stroke gesture and suspends until the system reports
     * completion or cancellation. Returns false when dispatch fails or the
     * gesture is cancelled; never throws.
     */
    private suspend fun dispatchStroke(
        service: AccessibilityService,
        startX: Int,
        startY: Int,
        endX: Int,
        endY: Int,
        durationMs: Long
    ): Boolean {
        val path = Path().apply {
            moveTo(startX.toFloat(), startY.toFloat())
            if (endX != startX || endY != startY) {
                lineTo(endX.toFloat(), endY.toFloat())
            }
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return suspendCancellableCoroutine { cont ->
            val callback = object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(false)
                }
            }
            val dispatched = try {
                service.dispatchGesture(gesture, callback, null)
            } catch (e: Exception) {
                false
            }
            if (!dispatched && cont.isActive) cont.resume(false)
        }
    }

    // endregion

    // region Helpers

    private fun safePerformAction(
        node: AccessibilityNodeInfo?,
        actionId: Int,
        args: Bundle? = null
    ): Boolean {
        if (node == null) return false
        return try {
            if (args != null) node.performAction(actionId, args) else node.performAction(actionId)
        } catch (e: Exception) {
            false
        }
    }

    private fun notFound(selector: UiSelector): AgentActionResult =
        AgentActionResult(false, "No node matched ${describe(selector)}")

    /** True when [selector] carries at least one descriptive criterion besides nodeId. */
    private fun hasDescriptiveCriteria(selector: UiSelector): Boolean =
        selector.text != null ||
            selector.textContains != null ||
            selector.contentDesc != null ||
            selector.resourceId != null ||
            selector.className != null

    private fun describe(selector: UiSelector): String {
        val parts = mutableListOf<String>()
        selector.nodeId?.let { parts += "nodeId=$it" }
        selector.text?.let { parts += "text='$it'" }
        selector.textContains?.let { parts += "textContains='$it'" }
        selector.contentDesc?.let { parts += "desc='$it'" }
        selector.resourceId?.let { parts += "id='$it'" }
        selector.className?.let { parts += "class='$it'" }
        return if (parts.isEmpty()) "<any>" else parts.joinToString(", ")
    }

    private fun describe(node: AccessibilityNodeInfo): String {
        val label = try {
            node.text?.toString()
                ?: node.contentDescription?.toString()
                ?: node.viewIdResourceName
                ?: node.className?.toString()
        } catch (e: Exception) {
            null
        } ?: "node"
        return "'$label'"
    }

    /**
     * Clamps a gesture coordinate to the display bounds when the metrics are
     * usable; otherwise falls back to a loose +/-[MAX_COORD] window. The
     * parser already bounds coordinates to 100k; this is a tighter second
     * gate in case malformed actions reach the executor.
     */
    private fun clampCoord(value: Int, limit: Int): Int =
        if (limit > 0) value.coerceIn(0, limit) else value.coerceIn(-MAX_COORD, MAX_COORD)

    private data class Point(val x: Int, val y: Int)

    // endregion

    private companion object {
        const val MAX_SCAN_NODES = 1500
        const val MAX_ANCESTOR_HOPS = 8

        // Must mirror NodeTreeReader.MAX_DEPTH / MAX_NODES: screen-summary
        // node ids are DFS pre-order positions within those bounds.
        const val MAX_TREE_DEPTH = 30
        const val MAX_TREE_NODES = 400
        const val TAP_DURATION_MS = 100L
        const val LONG_PRESS_DURATION_MS = 600L
        const val DEFAULT_SWIPE_MS = 300L
        const val MAX_COORD = 10_000
    }
}