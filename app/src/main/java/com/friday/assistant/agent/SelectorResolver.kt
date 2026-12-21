package com.friday.assistant.agent

/**
 * Pure resolution logic for a [UiSelector] against node handles of type [T].
 *
 * Extracted from `AccessibilityActionExecutor.findNode` so the stale-nodeId
 * fallback can be unit-tested without an Android accessibility runtime (the
 * test dependencies are JUnit4, kotlinx-coroutines-test and org.json only;
 * there is no Robolectric).
 *
 * Resolution order:
 * 1. [UiSelector.nodeId] is null: return [findDescriptive], the
 *    breadth-first scan for the [UiSelector.index]-th node satisfying the
 *    selector's descriptive criteria.
 * 2. [resolveById] returns a node:
 *    - the selector carries no descriptive criteria: use it directly (a
 *      nodeId is a direct reference into a tree snapshot).
 *    - the selector carries descriptive criteria: verify it with [matches]
 *      and use it only when verification passes. A node id is a reference
 *      into a *previous* snapshot; the screen may have changed underneath
 *      it, so the id can now resolve to a different node. Acting on an
 *      unverified node would mean acting on the wrong element.
 * 3. [resolveById] fails (stale id) or verification fails, and the selector
 *    carries descriptive criteria: fall back to [findDescriptive] so a live
 *    node satisfying every criterion can still be found after the tree
 *    changed. The scan itself performs the verification (the matcher checks
 *    all non-null criteria and ignores [UiSelector.nodeId] on live nodes).
 * 4. A stale nodeId with no descriptive criteria has no fallback: return
 *    null. A nodeId-only selector is a deliberate direct reference.
 */
internal fun <T> resolveSelector(
    selector: UiSelector,
    hasDescriptiveCriteria: Boolean,
    resolveById: (Int) -> T?,
    matches: (T, UiSelector) -> Boolean,
    findDescriptive: () -> T?
): T? {
    val nodeId = selector.nodeId ?: return findDescriptive()
    val resolved = resolveById(nodeId)
    if (resolved != null && (!hasDescriptiveCriteria || matches(resolved, selector))) {
        return resolved
    }
    return if (hasDescriptiveCriteria) findDescriptive() else null
}