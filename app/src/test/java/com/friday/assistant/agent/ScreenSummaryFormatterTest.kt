package com.friday.assistant.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenSummaryFormatterTest {

    private fun summary(nodes: List<ScreenNode>) = ScreenSummary(
        packageName = "com.example.app",
        activityName = ".MainActivity",
        nodes = nodes
    )

    @Test
    fun formatsHeader() {
        val out = ScreenSummaryFormatter.format(summary(emptyList()))
        assertTrue(out.startsWith("App: com.example.app Activity: .MainActivity"))
    }

    @Test
    fun includesClickableNodeWithText() {
        val node = ScreenNode(
            id = 12,
            className = "android.widget.Button",
            text = "Search",
            viewId = "com.app:id/search",
            bounds = "0,100,200,300",
            clickable = true
        )
        val out = ScreenSummaryFormatter.format(summary(listOf(node)))
        assertTrue(
            out.contains("[@12] Button \"Search\" id=com.app:id/search clickable bounds=0,100,200,300")
        )
    }

    @Test
    fun skipsMeaninglessContainersButKeepsMeaningfulChildren() {
        val container = ScreenNode(
            id = 1,
            className = "android.widget.FrameLayout",
            children = listOf(
                ScreenNode(
                    id = 2,
                    className = "android.widget.Button",
                    text = "OK",
                    clickable = true
                )
            )
        )
        val out = ScreenSummaryFormatter.format(summary(listOf(container)))
        assertFalse(out.contains("[@1]"))
        assertTrue(out.contains("[@2] Button \"OK\" clickable"))
    }

    @Test
    fun truncatesLongText() {
        val longText = "a".repeat(200)
        val node = ScreenNode(
            id = 3,
            className = "android.widget.TextView",
            text = longText
        )
        val out = ScreenSummaryFormatter.format(summary(listOf(node)))
        assertTrue(out.contains("a".repeat(80)))
        assertFalse(out.contains("a".repeat(81)))
    }

    @Test
    fun respectsMaxCharsCap() {
        val nodes = (0 until 200).map {
            ScreenNode(
                id = it,
                className = "android.widget.Button",
                text = "Button $it",
                clickable = true
            )
        }
        val out = ScreenSummaryFormatter.format(summary(nodes), maxChars = 500)
        assertTrue(out.length <= 500)
        assertTrue(out.endsWith("... (truncated)"))
    }

    @Test
    fun includesEditableAndScrollableFlags() {
        val edit = ScreenNode(id = 4, className = "android.widget.EditText", editable = true)
        val scroll = ScreenNode(id = 5, className = "android.widget.ListView", scrollable = true)
        val out = ScreenSummaryFormatter.format(summary(listOf(edit, scroll)))
        assertTrue(out.contains("[@4] EditText editable"))
        assertTrue(out.contains("[@5] ListView scrollable"))
    }

    @Test
    fun escapesQuotesAndControlCharactersInText() {
        val node = ScreenNode(
            id = 6,
            className = "android.widget.TextView",
            text = "say \"hi\"\nsecond line\twith\\backslash"
        )
        val out = ScreenSummaryFormatter.format(summary(listOf(node)))
        val nodeLine = out.lines().first { it.startsWith("[@6]") }
        assertTrue(
            nodeLine.contains("say \\\"hi\\\"\\nsecond line\\twith\\\\backslash")
        )
        // Raw control characters must not survive into the output line.
        assertFalse(nodeLine.contains("\t"))
    }

    @Test
    fun escapesSpecialCharactersInContentDesc() {
        val node = ScreenNode(
            id = 7,
            className = "android.widget.ImageButton",
            contentDesc = "close \"dialog\"\nbutton"
        )
        val out = ScreenSummaryFormatter.format(summary(listOf(node)))
        val nodeLine = out.lines().first { it.startsWith("[@7]") }
        assertTrue(nodeLine.contains("desc=\"close \\\"dialog\\\"\\nbutton\""))
    }

    @Test
    fun skippedContainersDoNotInflateChildDepth() {
        val leaf = ScreenNode(id = 9, className = "android.widget.TextView", text = "Deep")
        val inner = ScreenNode(
            id = 8,
            className = "android.widget.FrameLayout",
            children = listOf(leaf)
        )
        val outer = ScreenNode(
            id = 7,
            className = "android.widget.FrameLayout",
            children = listOf(inner)
        )
        val out = ScreenSummaryFormatter.format(summary(listOf(outer)))
        // Both containers are meaningless, so the leaf keeps their depth (0).
        val nodeLine = out.lines().first { it.contains("[@9]") }
        assertTrue(nodeLine.startsWith("[@9]"))
    }

    @Test
    fun meaningfulNodeIndentsItsChildren() {
        val child = ScreenNode(id = 11, className = "android.widget.TextView", text = "Child")
        val parent = ScreenNode(
            id = 10,
            className = "android.widget.LinearLayout",
            clickable = true,
            children = listOf(child)
        )
        val out = ScreenSummaryFormatter.format(summary(listOf(parent)))
        val lines = out.lines()
        assertTrue(lines.first { it.contains("[@10]") }.startsWith("[@10]"))
        assertTrue(lines.first { it.contains("[@11]") }.startsWith("  [@11]"))
    }

    @Test
    fun rendersLongClickableFocusedSelectedAndDisabledFlags() {
        val node = ScreenNode(
            id = 12,
            className = "android.widget.Button",
            text = "Save",
            longClickable = true,
            focused = true,
            selected = true,
            enabled = false
        )
        val out = ScreenSummaryFormatter.format(summary(listOf(node)))
        val nodeLine = out.lines().first { it.startsWith("[@12]") }
        assertTrue(nodeLine.contains("longClickable"))
        assertTrue(nodeLine.contains("focused"))
        assertTrue(nodeLine.contains("selected"))
        assertTrue(nodeLine.contains("disabled"))
    }

    @Test
    fun enabledNodeDoesNotShowDisabledFlag() {
        val node = ScreenNode(
            id = 13,
            className = "android.widget.Button",
            text = "Ok",
            enabled = true
        )
        val out = ScreenSummaryFormatter.format(summary(listOf(node)))
        assertFalse(out.contains("disabled"))
    }

    @Test
    fun blankTextDoesNotRenderEmptyQuotes() {
        // Blank text alone makes the node meaningless, so nothing is rendered.
        val onlyBlank = ScreenNode(id = 14, className = "android.widget.TextView", text = "   ")
        // Blank text with a meaningful viewId: no empty quotes, but the id shows.
        val withId = ScreenNode(
            id = 15,
            className = "android.widget.TextView",
            text = "",
            viewId = "com.app:id/tv"
        )
        val out = ScreenSummaryFormatter.format(summary(listOf(onlyBlank, withId)))
        assertFalse(out.contains("[@14]"))
        assertTrue(out.contains("[@15] TextView id=com.app:id/tv"))
        assertFalse(out.contains("\"\""))
    }

    @Test
    fun truncationDoesNotSplitSurrogatePair() {
        // 79 'a's then an emoji (surrogate pair) then more text: the cut at 80
        // would land between the surrogate halves, so it moves one earlier.
        val text = "a".repeat(79) + "\uD83D\uDE00" + "more"
        val node = ScreenNode(id = 16, className = "android.widget.TextView", text = text)
        val out = ScreenSummaryFormatter.format(summary(listOf(node)))
        assertTrue(out.contains("a".repeat(79)))
        assertFalse(out.contains("a".repeat(80)))
        assertFalse(out.contains("\uD83D"))
    }
}