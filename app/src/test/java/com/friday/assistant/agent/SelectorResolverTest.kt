package com.friday.assistant.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Unit tests for the pure [resolveSelector] helper behind
 * `AccessibilityActionExecutor.findNode`. These cover the stale-nodeId
 * fallback without an Android accessibility runtime: when a nodeId no longer
 * resolves, or resolves to a node that fails descriptive verification, a
 * selector with descriptive criteria must fall back to the descriptive
 * search, and a nodeId-only selector must not. No real keys or user data
 * anywhere; synthetic labels only.
 */
class SelectorResolverTest {

    private data class FakeNode(val label: String)

    private fun resolve(
        selector: UiSelector,
        hasDescriptiveCriteria: Boolean,
        resolveById: (Int) -> FakeNode?,
        matches: (FakeNode, UiSelector) -> Boolean = { _, _ -> false },
        findDescriptive: () -> FakeNode? = { null }
    ): FakeNode? = resolveSelector(
        selector = selector,
        hasDescriptiveCriteria = hasDescriptiveCriteria,
        resolveById = resolveById,
        matches = matches,
        findDescriptive = findDescriptive
    )

    @Test
    fun `nodeId only uses the resolved node directly`() {
        var descriptiveCalls = 0
        var matchCalls = 0
        val result = resolve(
            selector = UiSelector(nodeId = 44),
            hasDescriptiveCriteria = false,
            resolveById = { if (it == 44) FakeNode("send") else null },
            matches = { _, _ -> matchCalls++; true },
            findDescriptive = { descriptiveCalls++; FakeNode("other") }
        )
        assertEquals(FakeNode("send"), result)
        assertEquals(0, descriptiveCalls)
        // No descriptive criteria means nothing to verify against.
        assertEquals(0, matchCalls)
    }

    @Test
    fun `stale nodeId without descriptive criteria returns null`() {
        var descriptiveCalls = 0
        val result = resolve(
            selector = UiSelector(nodeId = 44),
            hasDescriptiveCriteria = false,
            resolveById = { null },
            findDescriptive = { descriptiveCalls++; FakeNode("other") }
        )
        // A nodeId-only selector is a direct reference: a stale id must not
        // silently act on some other node.
        assertNull(result)
        assertEquals(0, descriptiveCalls)
    }

    @Test
    fun `resolved node passing verification is used without fallback`() {
        var descriptiveCalls = 0
        val result = resolve(
            selector = UiSelector(nodeId = 44, contentDesc = "Send message"),
            hasDescriptiveCriteria = true,
            resolveById = { FakeNode("send") },
            matches = { _, _ -> true },
            findDescriptive = { descriptiveCalls++; FakeNode("other") }
        )
        assertEquals(FakeNode("send"), result)
        assertEquals(0, descriptiveCalls)
    }

    @Test
    fun `resolved node failing verification falls back to descriptive search`() {
        var resolveCalls = 0
        var descriptiveCalls = 0
        val result = resolve(
            selector = UiSelector(nodeId = 44, contentDesc = "Send message"),
            hasDescriptiveCriteria = true,
            resolveById = { resolveCalls++; FakeNode("stale-node") },
            matches = { _, _ -> false },
            findDescriptive = { descriptiveCalls++; FakeNode("send") }
        )
        // The id resolved, but the node at that position is no longer the
        // Send button, so the criteria scan decides.
        assertEquals(FakeNode("send"), result)
        assertEquals(1, resolveCalls)
        assertEquals(1, descriptiveCalls)
    }

    @Test
    fun `unresolvable nodeId with descriptive criteria falls back to descriptive search`() {
        var descriptiveCalls = 0
        val result = resolve(
            selector = UiSelector(nodeId = 44, textContains = "Send"),
            hasDescriptiveCriteria = true,
            resolveById = { null },
            findDescriptive = { descriptiveCalls++; FakeNode("send") }
        )
        assertEquals(FakeNode("send"), result)
        assertEquals(1, descriptiveCalls)
    }

    @Test
    fun `fallback that finds nothing returns null`() {
        val result = resolve(
            selector = UiSelector(nodeId = 44, contentDesc = "Send message"),
            hasDescriptiveCriteria = true,
            resolveById = { null },
            findDescriptive = { null }
        )
        assertNull(result)
    }

    @Test
    fun `null nodeId always uses the descriptive search`() {
        var resolveCalls = 0
        val result = resolve(
            selector = UiSelector(text = "Send"),
            hasDescriptiveCriteria = true,
            resolveById = { resolveCalls++; FakeNode("stale-node") },
            findDescriptive = { FakeNode("send") }
        )
        assertEquals(FakeNode("send"), result)
        assertEquals(0, resolveCalls)
    }
}