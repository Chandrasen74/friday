package com.friday.assistant.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [UiSelectorMatcher.matches] against the plain [ScreenNode]
 * model (no Android runtime required).
 */
class UiSelectorMatcherTest {

    private fun node(
        id: Int = 0,
        text: String? = null,
        contentDesc: String? = null,
        viewId: String? = null,
        className: String? = null
    ) = ScreenNode(
        id = id,
        text = text,
        contentDesc = contentDesc,
        viewId = viewId,
        className = className
    )

    @Test
    fun `matches exact text`() {
        val n = node(text = "Settings")
        assertTrue(UiSelectorMatcher.matches(n, UiSelector(text = "Settings")))
        assertFalse(UiSelectorMatcher.matches(n, UiSelector(text = "setting")))
        assertFalse(UiSelectorMatcher.matches(n, UiSelector(text = "Settings ")))
    }

    @Test
    fun `matches textContains as substring`() {
        val n = node(text = "Open Wi-Fi Settings")
        assertTrue(UiSelectorMatcher.matches(n, UiSelector(textContains = "Wi-Fi")))
        assertTrue(UiSelectorMatcher.matches(n, UiSelector(textContains = "Settings")))
        assertFalse(UiSelectorMatcher.matches(n, UiSelector(textContains = "Bluetooth")))
    }

    @Test
    fun `textContains fails when node text is null`() {
        val n = node()
        assertFalse(UiSelectorMatcher.matches(n, UiSelector(textContains = "anything")))
    }

    @Test
    fun `matches contentDesc exactly`() {
        val n = node(contentDesc = "Search")
        assertTrue(UiSelectorMatcher.matches(n, UiSelector(contentDesc = "Search")))
        assertFalse(UiSelectorMatcher.matches(n, UiSelector(contentDesc = "Back")))
    }

    @Test
    fun `matches resourceId against node viewId`() {
        val n = node(viewId = "com.app:id/search")
        assertTrue(UiSelectorMatcher.matches(n, UiSelector(resourceId = "com.app:id/search")))
        assertFalse(UiSelectorMatcher.matches(n, UiSelector(resourceId = "com.app:id/other")))
    }

    @Test
    fun `matches className exactly`() {
        val n = node(className = "android.widget.Button")
        assertTrue(UiSelectorMatcher.matches(n, UiSelector(className = "android.widget.Button")))
        assertFalse(UiSelectorMatcher.matches(n, UiSelector(className = "android.widget.TextView")))
    }

    @Test
    fun `matches when every criterion is satisfied`() {
        val n = node(
            text = "Save",
            contentDesc = "Save button",
            viewId = "com.app:id/save",
            className = "android.widget.Button"
        )
        val selector = UiSelector(
            text = "Save",
            contentDesc = "Save button",
            resourceId = "com.app:id/save",
            className = "android.widget.Button"
        )
        assertTrue(UiSelectorMatcher.matches(n, selector))
    }

    @Test
    fun `fails when a single criterion fails`() {
        val n = node(text = "Save", className = "android.widget.Button")
        val selector = UiSelector(text = "Save", className = "android.widget.TextView")
        assertFalse(UiSelectorMatcher.matches(n, selector))
    }

    @Test
    fun `empty selector matches any node`() {
        val n = node(text = "whatever", className = "android.widget.TextView")
        assertTrue(UiSelectorMatcher.matches(n, UiSelector()))
    }

    @Test
    fun `matches nodeId against node id`() {
        val n = node(id = 12, text = "Save")
        assertTrue(UiSelectorMatcher.matches(n, UiSelector(nodeId = 12)))
        assertTrue(UiSelectorMatcher.matches(n, UiSelector(nodeId = 12, text = "Save")))
        assertFalse(UiSelectorMatcher.matches(n, UiSelector(nodeId = 13)))
        assertFalse(UiSelectorMatcher.matches(n, UiSelector(nodeId = 0, text = "Save")))
    }

    @Test
    fun `nodeId null in selector does not constrain the match`() {
        val n = node(id = 5, text = "Save")
        assertTrue(UiSelectorMatcher.matches(n, UiSelector(text = "Save")))
    }

    @Test
    fun `null node fields never match non-null criteria`() {
        val n = node()
        assertFalse(UiSelectorMatcher.matches(n, UiSelector(text = "x")))
        assertFalse(UiSelectorMatcher.matches(n, UiSelector(textContains = "x")))
        assertFalse(UiSelectorMatcher.matches(n, UiSelector(contentDesc = "x")))
        assertFalse(UiSelectorMatcher.matches(n, UiSelector(resourceId = "x")))
        assertFalse(UiSelectorMatcher.matches(n, UiSelector(className = "x")))
    }
}