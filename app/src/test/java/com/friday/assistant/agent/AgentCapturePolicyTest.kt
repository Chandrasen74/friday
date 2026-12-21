package com.friday.assistant.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [AgentCapturePolicy]: validation of the screen snapshot
 * handed to the planner, and detection of a composer draft that has not
 * cleared yet.
 */
class AgentCapturePolicyTest {

    private fun summary(vararg nodes: ScreenNode) =
        ScreenSummary(packageName = "com.example.app", activityName = null, nodes = nodes.toList())

    @Test
    fun `null or empty screen is rejected with a clear message`() {
        assertEquals(AgentCapturePolicy.NO_SCREEN_MESSAGE, AgentCapturePolicy.validate(null, "/agent open Settings"))
        assertEquals(
            AgentCapturePolicy.NO_SCREEN_MESSAGE,
            AgentCapturePolicy.validate(summary(), "/agent open Settings")
        )
    }

    @Test
    fun `usable screen with no stale draft passes validation`() {
        val screen = summary(
            ScreenNode(id = 0, className = "android.widget.EditText", text = "", editable = true),
            ScreenNode(id = 1, text = "Settings", clickable = true)
        )
        assertNull(AgentCapturePolicy.validate(screen, "/agent open Settings"))
    }

    @Test
    fun `draft still present in an editable node fails validation`() {
        val screen = summary(
            ScreenNode(id = 0, className = "android.widget.EditText", text = "/agent open Settings", editable = true)
        )
        assertTrue(AgentCapturePolicy.editableContainsDraft(screen, "/agent open Settings"))
        assertEquals(
            AgentCapturePolicy.DRAFT_STILL_VISIBLE_MESSAGE,
            AgentCapturePolicy.validate(screen, "/agent open Settings")
        )
    }

    @Test
    fun `nested editable node still containing the draft is detected`() {
        val nested = ScreenNode(
            id = 1,
            children = listOf(
                ScreenNode(id = 2, editable = true, text = "  /AGENT   open   settings  ")
            )
        )
        val screen = summary(ScreenNode(id = 0, children = listOf(nested)))
        assertTrue(AgentCapturePolicy.editableContainsDraft(screen, "/agent open Settings"))
    }

    @Test
    fun `draft matched by substring in an editable field is detected`() {
        // The composer may prefix a label; a substring match is conservative.
        val screen = summary(
            ScreenNode(id = 0, editable = true, text = "Message: /agent open Settings")
        )
        assertTrue(AgentCapturePolicy.editableContainsDraft(screen, "/agent open Settings"))
    }

    @Test
    fun `non-editable text containing the draft is not treated as stale`() {
        val screen = summary(
            ScreenNode(id = 0, text = "/agent open Settings", editable = false)
        )
        assertFalse(AgentCapturePolicy.editableContainsDraft(screen, "/agent open Settings"))
        assertNull(AgentCapturePolicy.validate(screen, "/agent open Settings"))
    }

    @Test
    fun `very short drafts are ignored to avoid false matches`() {
        val screen = summary(ScreenNode(id = 0, editable = true, text = "go"))
        assertFalse(AgentCapturePolicy.editableContainsDraft(screen, "go"))
        assertNull(AgentCapturePolicy.validate(screen, "go"))
    }

    @Test
    fun `different text in the editable field does not block capture`() {
        val screen = summary(ScreenNode(id = 0, editable = true, text = "Search"))
        assertFalse(AgentCapturePolicy.editableContainsDraft(screen, "/agent open Settings"))
    }
}
