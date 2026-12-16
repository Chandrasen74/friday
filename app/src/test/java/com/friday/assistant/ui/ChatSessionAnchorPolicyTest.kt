package com.friday.assistant.ui

import com.friday.assistant.data.ChatMessage
import com.friday.assistant.data.ChatRole
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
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

    @Test
    fun slowDragReleasedWithoutFlingCommitsUserScrollIntent() {
        // The finger paused before lifting, so the previous snapshot was
        // dragged but not scrolling. Movement still counts for settlement.
        assertTrue(
            shouldCommitUserScrollIntent(
                userScrollActive = true,
                hasUserScrollMovement = true,
                isDragged = false,
                isScrollInProgress = false
            )
        )
    }

    @Test
    fun flingSettledAwayFromBottomCommitsUserScrollIntent() {
        assertTrue(
            shouldCommitUserScrollIntent(
                userScrollActive = true,
                hasUserScrollMovement = true,
                isDragged = false,
                isScrollInProgress = false
            )
        )
    }

    @Test
    fun scrollStillMovingDoesNotCommitUserScrollIntentYet() {
        assertFalse(
            shouldCommitUserScrollIntent(
                userScrollActive = true,
                hasUserScrollMovement = true,
                isDragged = false,
                isScrollInProgress = true
            )
        )
        assertFalse(
            shouldCommitUserScrollIntent(
                userScrollActive = true,
                hasUserScrollMovement = true,
                isDragged = true,
                isScrollInProgress = false
            )
        )
    }

    @Test
    fun settledSnapshotWithoutUserMovementDoesNotCommitIntent() {
        assertFalse(
            shouldCommitUserScrollIntent(
                userScrollActive = true,
                hasUserScrollMovement = false,
                isDragged = false,
                isScrollInProgress = false
            )
        )
        assertFalse(
            shouldCommitUserScrollIntent(
                userScrollActive = false,
                hasUserScrollMovement = true,
                isDragged = false,
                isScrollInProgress = false
            )
        )
    }

    @Test
    fun nonDragScrollPositionChangeArmsUserScrollIntent() {
        assertTrue(
            shouldArmUserScrollIntent(
                isDragged = false,
                positionChanged = true,
                isProgrammaticScroll = false,
                layoutChanged = false
            )
        )
    }

    @Test
    fun programmaticScrollDoesNotArmUserScrollIntent() {
        assertFalse(
            shouldArmUserScrollIntent(
                isDragged = false,
                positionChanged = true,
                isProgrammaticScroll = true,
                layoutChanged = false
            )
        )
    }

    @Test
    fun unchangedPositionDoesNotArmNonDragUserScrollIntent() {
        assertFalse(
            shouldArmUserScrollIntent(
                isDragged = false,
                positionChanged = false,
                isProgrammaticScroll = false,
                layoutChanged = false
            )
        )
    }

    @Test
    fun layoutOnlyPositionChangeDoesNotArmUserScrollIntent() {
        assertFalse(
            shouldArmUserScrollIntent(
                isDragged = false,
                positionChanged = true,
                isProgrammaticScroll = false,
                layoutChanged = true
            )
        )
    }

    @Test
    fun mixedLayoutAndProgrammaticSampleRetainsGenuineUserInput() {
        assertTrue(
            shouldArmUserScrollIntent(
                isDragged = false,
                positionChanged = true,
                isProgrammaticScroll = true,
                layoutChanged = true,
                hasUserInputSignal = true
            )
        )
        assertFalse(
            shouldArmUserScrollIntent(
                isDragged = false,
                positionChanged = true,
                isProgrammaticScroll = true,
                layoutChanged = true,
                hasUserInputSignal = false
            )
        )
    }

    @Test
    fun nestedScrollSignalAcceptsOnlyDirectUserInput() {
        assertTrue(
            isUserInputNestedScroll(
                source = NestedScrollSource.UserInput,
                consumedY = 24f
            )
        )
        assertFalse(
            isUserInputNestedScroll(
                source = NestedScrollSource.SideEffect,
                consumedY = 24f
            )
        )
        assertFalse(
            isUserInputNestedScroll(
                source = NestedScrollSource.UserInput,
                consumedY = 0f
            )
        )
    }

    @Test
    fun bottomOffsetKeepsLatestMessageVisibleAtViewportBottom() {
        assertTrue(chatBottomScrollOffset(viewportHeight = 1_200) == -1_200)
        assertTrue(chatBottomScrollOffset(viewportHeight = 0) == 0)
    }

    @Test
    fun finalSpacerVisibleIsNearBottom() {
        assertTrue(
            isNearChatBottom(
                totalItemCount = 10,
                lastVisibleIndex = 9,
                lastVisibleItemOffset = 900,
                lastVisibleItemSize = 12,
                viewportHeight = 1000
            )
        )
    }

    @Test
    fun lastShortMessageVisibleIsNearBottom() {
        assertTrue(
            isNearChatBottom(
                totalItemCount = 10,
                lastVisibleIndex = 8,
                lastVisibleItemOffset = 700,
                lastVisibleItemSize = 200,
                viewportHeight = 1000
            )
        )
    }

    @Test
    fun middleOfTallLastMessageIsNotNearBottom() {
        // One tall reply in a 1000px viewport: its top is at the
        // viewport top, another full message height sits below the fold.
        assertFalse(
            isNearChatBottom(
                totalItemCount = 4,
                lastVisibleIndex = 2,
                lastVisibleItemOffset = 0,
                lastVisibleItemSize = 3000,
                viewportHeight = 1000
            )
        )
    }

    @Test
    fun endOfTallLastMessageWithinOneViewportIsNearBottom() {
        assertTrue(
            isNearChatBottom(
                totalItemCount = 4,
                lastVisibleIndex = 2,
                lastVisibleItemOffset = -2400,
                lastVisibleItemSize = 3000,
                viewportHeight = 1000
            )
        )
    }

    @Test
    fun earlierItemsAreNotNearBottom() {
        assertFalse(
            isNearChatBottom(
                totalItemCount = 10,
                lastVisibleIndex = 3,
                lastVisibleItemOffset = 0,
                lastVisibleItemSize = 200,
                viewportHeight = 1000
            )
        )
        assertFalse(
            isNearChatBottom(
                totalItemCount = 0,
                lastVisibleIndex = -1,
                lastVisibleItemOffset = 0,
                lastVisibleItemSize = 0,
                viewportHeight = 1000
            )
        )
    }

    @Test
    fun canceledFollowAnimationWithStaleCountDoesNotLookLikeAnOwnSend() {
        val messages = listOf(
            ChatMessage(id = "u1", role = ChatRole.USER, content = "earlier", timestamp = 100L),
            ChatMessage(id = "a1", role = ChatRole.ASSISTANT, content = "reply", timestamp = 101L)
        )
        val before = ChatMessageBaseline(
            messageCount = 2,
            latestUserMessage = latestUserMessageRevision(messages)
        )
        val after = ChatMessageBaseline(
            messageCount = 4,
            latestUserMessage = latestUserMessageRevision(messages)
        )

        assertFalse(hasOwnSendSince(previous = before, current = after))
    }

    @Test
    fun ownSendFollowDetectsUserMessageBeforeStreamingPlaceholder() {
        val beforeMessages = listOf(
            ChatMessage(id = "u1", role = ChatRole.USER, content = "earlier", timestamp = 100L)
        )
        val afterMessages = listOf(
            ChatMessage(id = "u1", role = ChatRole.USER, content = "earlier", timestamp = 100L),
            ChatMessage(id = "u2", role = ChatRole.USER, content = "ownsend marker check", timestamp = 200L),
            ChatMessage(id = "a2", role = ChatRole.ASSISTANT, content = "", isStreaming = true)
        )

        assertTrue(
            hasOwnSendSince(
                previous = ChatMessageBaseline(1, latestUserMessageRevision(beforeMessages)),
                current = ChatMessageBaseline(3, latestUserMessageRevision(afterMessages))
            )
        )
    }

    @Test
    fun sameCountUserEditIsRecognizedAsAnOwnSend() {
        val beforeMessages = listOf(
            ChatMessage(id = "u1", role = ChatRole.USER, content = "first", timestamp = 100L),
            ChatMessage(id = "a1", role = ChatRole.ASSISTANT, content = "reply", timestamp = 101L),
            ChatMessage(id = "u2", role = ChatRole.USER, content = "edit me", timestamp = 200L),
            ChatMessage(id = "a2", role = ChatRole.ASSISTANT, content = "old reply", timestamp = 201L)
        )
        val afterMessages = listOf(
            ChatMessage(id = "u1", role = ChatRole.USER, content = "first", timestamp = 100L),
            ChatMessage(id = "a1", role = ChatRole.ASSISTANT, content = "reply", timestamp = 101L),
            ChatMessage(id = "u2", role = ChatRole.USER, content = "edited", timestamp = 300L),
            ChatMessage(id = "a2", role = ChatRole.ASSISTANT, content = "", isStreaming = true)
        )

        assertTrue(
            hasOwnSendSince(
                previous = ChatMessageBaseline(4, latestUserMessageRevision(beforeMessages)),
                current = ChatMessageBaseline(4, latestUserMessageRevision(afterMessages))
            )
        )
    }

    @Test
    fun truncatedHistoryUserEditIsRecognizedAsAnOwnSend() {
        val beforeMessages = listOf(
            ChatMessage(id = "u1", role = ChatRole.USER, content = "edit me", timestamp = 100L),
            ChatMessage(id = "a1", role = ChatRole.ASSISTANT, content = "reply", timestamp = 101L),
            ChatMessage(id = "u2", role = ChatRole.USER, content = "later", timestamp = 200L),
            ChatMessage(id = "a2", role = ChatRole.ASSISTANT, content = "later reply", timestamp = 201L)
        )
        val afterMessages = listOf(
            ChatMessage(id = "u1", role = ChatRole.USER, content = "edited", timestamp = 300L),
            ChatMessage(id = "a2", role = ChatRole.ASSISTANT, content = "", isStreaming = true)
        )

        assertTrue(
            hasOwnSendSince(
                previous = ChatMessageBaseline(4, latestUserMessageRevision(beforeMessages)),
                current = ChatMessageBaseline(2, latestUserMessageRevision(afterMessages))
            )
        )
    }

    @Test
    fun ownSendFollowIgnoresAssistantOnlyGrowthAndHistoryShrinkWithoutAUserRevision() {
        val messages = listOf(
            ChatMessage(id = "u1", role = ChatRole.USER, content = "earlier", timestamp = 100L),
            ChatMessage(id = "a1", role = ChatRole.ASSISTANT, content = "", isStreaming = true)
        )
        val previous = ChatMessageBaseline(1, latestUserMessageRevision(messages))
        val assistantOnlyGrowth = ChatMessageBaseline(2, latestUserMessageRevision(messages))
        val truncatedWithoutEdit = ChatMessageBaseline(0, latestUserMessageRevision(emptyList()))

        assertFalse(hasOwnSendSince(previous, assistantOnlyGrowth))
        assertFalse(hasOwnSendSince(previous, truncatedWithoutEdit))
    }

    @Test
    fun portraitRestoreNearBottomTargetsFinalSpacerNotLatestAssistantTop() {
        val messages = listOf(
            ChatMessage(id = "u1", role = ChatRole.USER, content = "question"),
            ChatMessage(id = "a1", role = ChatRole.ASSISTANT, content = "short reply")
        )
        // Final spacer index is messageCount + 1, latest assistant top is 2.
        assertTrue(
            chatRestoreBottomTargetIndex(messages, isLandscape = false, imeVisible = false) == 3
        )
        assertTrue(
            chatRestoreBottomTargetIndex(messages, isLandscape = false, imeVisible = true) == 3
        )
        assertTrue(
            chatRestoreBottomTargetIndex(messages, isLandscape = true, imeVisible = false) == 3
        )
    }

    @Test
    fun landscapeImeRestoreTargetsLatestAssistantTop() {
        val messages = listOf(
            ChatMessage(id = "u1", role = ChatRole.USER, content = "question"),
            ChatMessage(id = "a1", role = ChatRole.ASSISTANT, content = "short reply")
        )
        assertTrue(
            chatRestoreBottomTargetIndex(messages, isLandscape = true, imeVisible = true) == 2
        )
        assertTrue(
            chatRestoreBottomTargetIndex(emptyList(), isLandscape = true, imeVisible = true) == 1
        )
    }

    @Test
    fun landscapeTallReplyImeHideReanchorsToTrueBottom() {
        val messages = listOf(
            ChatMessage(id = "u1", role = ChatRole.USER, content = "question"),
            ChatMessage(
                id = "a1",
                role = ChatRole.ASSISTANT,
                content = "tall reply\n".repeat(1_000)
            )
        )

        // The assistant-top anchor is geometrically far from the final spacer,
        // but it is still the intended follow anchor in landscape with IME.
        assertTrue(
            isUserAtFollowAnchor(
                isNearBottom = false,
                firstVisibleIndex = 2,
                firstVisibleItemScrollOffset = 0,
                latestAssistantIndex = 2,
                isLandscape = true,
                imeVisible = true
            )
        )
        assertFalse(
            isUserAtFollowAnchor(
                isNearBottom = false,
                firstVisibleIndex = 2,
                firstVisibleItemScrollOffset = 120,
                latestAssistantIndex = 2,
                isLandscape = true,
                imeVisible = true
            )
        )
        assertTrue(
            shouldReanchorOnImeHide(
                savedWasNearBottom = true,
                hasActiveUserScroll = false,
                hasUserScrollIntentAwayFromBottom = false
            )
        )
        assertTrue(chatScrollToLatestTargetIndex(messages) == 3)
        assertTrue(
            chatFollowTargetIndex(
                messages = messages,
                isLandscape = true,
                imeVisible = true
            ) == 2
        )
    }

    @Test
    fun imeHideReanchorsToTrueBottomWhenNoNonBottomIntentExists() {
        assertTrue(
            shouldReanchorOnImeHide(
                savedWasNearBottom = true,
                hasActiveUserScroll = false,
                hasUserScrollIntentAwayFromBottom = false
            )
        )
        assertTrue(
            chatFollowTargetIndex(
                messages = listOf(
                    ChatMessage(id = "u1", role = ChatRole.USER, content = "question"),
                    ChatMessage(id = "a1", role = ChatRole.ASSISTANT, content = "reply")
                ),
                isLandscape = false,
                imeVisible = false
            ) == 3
        )
        assertTrue(
            chatFollowTargetIndex(
                messages = listOf(
                    ChatMessage(id = "u1", role = ChatRole.USER, content = "question"),
                    ChatMessage(id = "a1", role = ChatRole.ASSISTANT, content = "reply")
                ),
                isLandscape = true,
                imeVisible = false
            ) == 3
        )
    }

    @Test
    fun imeHideDoesNotOverrideAnActiveNonBottomIntent() {
        assertFalse(
            shouldReanchorOnImeHide(
                savedWasNearBottom = true,
                hasActiveUserScroll = true,
                hasUserScrollIntentAwayFromBottom = false
            )
        )
        assertFalse(
            shouldReanchorOnImeHide(
                savedWasNearBottom = true,
                hasActiveUserScroll = false,
                hasUserScrollIntentAwayFromBottom = true
            )
        )
        assertFalse(
            shouldReanchorOnImeHide(
                savedWasNearBottom = false,
                hasActiveUserScroll = false,
                hasUserScrollIntentAwayFromBottom = false
            )
        )
    }

    private fun showButton(
        hasMessages: Boolean = true,
        listPositionReady: Boolean = true,
        isRestorePending: Boolean = false,
        isAwayFromBottom: Boolean = true,
        hasScrollableOverflow: Boolean = true,
        isModelPickerOpen: Boolean = false
    ): Boolean = shouldShowScrollToLatestButton(
        hasMessages = hasMessages,
        listPositionReady = listPositionReady,
        isRestorePending = isRestorePending,
        isAwayFromBottom = isAwayFromBottom,
        hasScrollableOverflow = hasScrollableOverflow,
        isModelPickerOpen = isModelPickerOpen
    )

    @Test
    fun scrollToLatestButtonShowsWhenSettledAwayFromBottom() {
        assertTrue(showButton())
    }

    @Test
    fun scrollToLatestButtonHidesAtBottomAndForShortContent() {
        assertFalse(showButton(isAwayFromBottom = false))
        assertFalse(showButton(hasScrollableOverflow = false))
        assertFalse(showButton(hasMessages = false))
    }

    @Test
    fun scrollToLatestButtonHidesDuringRestoreAndPicker() {
        assertFalse(showButton(isRestorePending = true))
        assertFalse(showButton(listPositionReady = false))
        assertFalse(showButton(isModelPickerOpen = true))
    }

    @Test
    fun pickerOpenWaitsForZeroImeInsetAfterSlowDismissal() = runTest {
        var imeInsetPx = 240
        var opened = false
        val pickerJob = launch {
            opened = waitForZeroImeInset(
                currentImeInsetPx = { imeInsetPx },
                timeoutMs = 2_000L,
                pollIntervalMs = 50L
            )
        }

        advanceTimeBy(800L)
        assertFalse(opened)

        imeInsetPx = 0
        advanceUntilIdle()
        assertTrue(opened)
        assertTrue(pickerJob.isCompleted)
    }

    @Test
    fun pickerOpenRestoresModelChipFocusWhenImeInsetNeverSettles() = runTest {
        var focusRestored = false
        val opened = waitForZeroImeInset(
            currentImeInsetPx = { 240 },
            timeoutMs = 1_000L,
            pollIntervalMs = 50L,
            onTimeout = { focusRestored = true }
        )

        assertFalse(opened)
        assertTrue(focusRestored)
    }

    @Test
    fun pickerTimeoutFocusRecoveryWaitsForImeToSettle() = runTest {
        var imeInsetPx = 240
        var focusRestored = false
        val recoveryJob = launch {
            restoreFocusAfterImeSettles(
                currentImeInsetPx = { imeInsetPx },
                requestFocus = { focusRestored = true },
                timeoutMs = 1_000L,
                pollIntervalMs = 50L
            )
        }

        advanceTimeBy(500L)
        assertFalse(focusRestored)

        imeInsetPx = 0
        advanceUntilIdle()
        assertTrue(focusRestored)
        assertTrue(recoveryJob.isCompleted)
    }

    @Test
    fun pickerHideRethrowsCancellation() = runTest {
        var cancellationObserved = false

        try {
            hidePickerSheetSafely {
                throw CancellationException("picker close cancelled")
            }
        } catch (_: CancellationException) {
            cancellationObserved = true
        }

        assertTrue(cancellationObserved)
    }

    @Test
    fun pickerHideSuppressesOrdinaryHideFailure() = runTest {
        var closeFlowCompleted = false

        hidePickerSheetSafely {
            throw IllegalStateException("sheet already hidden")
        }
        closeFlowCompleted = true

        assertTrue(closeFlowCompleted)
    }
}
