package com.friday.assistant.ui

import com.friday.assistant.data.ChatMessage
import com.friday.assistant.data.ChatRole
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSessionAnchorPolicyTest {
    @Test
    fun initializedSessionWithoutPendingAnchorDoesNotRequireSessionAnchor() {
        assertFalse(
            requiresChatSessionAnchor(
                initializedSessionId = "session-a",
                currentSessionId = "session-a",
                pendingAnchorSessionId = null
            )
        )
    }

    @Test
    fun differentCurrentSessionRequiresSessionAnchor() {
        assertTrue(
            requiresChatSessionAnchor(
                initializedSessionId = "session-a",
                currentSessionId = "session-b",
                pendingAnchorSessionId = null
            )
        )
    }

    @Test
    fun pendingAnchorForAnotherSessionRequiresSessionAnchor() {
        assertTrue(
            requiresChatSessionAnchor(
                initializedSessionId = "session-a",
                currentSessionId = "session-a",
                pendingAnchorSessionId = "session-b"
            )
        )
    }

    @Test
    fun pendingAnchorForCurrentSessionSurvivesConfigurationRestart() {
        assertTrue(
            requiresChatSessionAnchor(
                initializedSessionId = "session-a",
                currentSessionId = "session-a",
                pendingAnchorSessionId = "session-a"
            )
        )
    }

    @Test
    fun finalMessageReplacementWithSameContentIsDetected() {
        val before = latestChatMessageRevision(
            listOf(
                ChatMessage(
                    id = "message-1",
                    role = ChatRole.ASSISTANT,
                    content = "same content"
                )
            )
        )
        val after = latestChatMessageRevision(
            listOf(
                ChatMessage(
                    id = "message-2",
                    role = ChatRole.ASSISTANT,
                    content = "same content"
                )
            )
        )

        assertTrue(hasLatestChatMessageChanged(before, after))
    }

    @Test
    fun unchangedConfigurationRestoreDoesNotTriggerASecondFollowScroll() {
        assertFalse(
            shouldFollowAfterConfigurationRestore(
                configurationRestoreVersion = 4L,
                consumedConfigurationRestoreVersion = 3L,
                contentChangedSinceRestore = false
            )
        )
    }

    @Test
    fun contentChangedDuringConfigurationRestoreStillFollows() {
        assertTrue(
            shouldFollowAfterConfigurationRestore(
                configurationRestoreVersion = 4L,
                consumedConfigurationRestoreVersion = 3L,
                contentChangedSinceRestore = true
            )
        )
    }

    @Test
    fun laterContentFollowUsesTheNormalFollowPolicy() {
        assertTrue(
            shouldFollowAfterConfigurationRestore(
                configurationRestoreVersion = 4L,
                consumedConfigurationRestoreVersion = 4L,
                contentChangedSinceRestore = false
            )
        )
    }
}
