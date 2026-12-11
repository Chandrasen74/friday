package com.friday.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalPersistencePolicyTest {
    @Test
    fun failedPersistenceSetsDedicatedPersistenceError() {
        assertEquals(
            LocalPersistencePolicy.CHAT_HISTORY_SAVE_ERROR,
            LocalPersistencePolicy.persistenceErrorAfterSave(currentError = null, saveSucceeded = false)
        )
    }

    @Test
    fun successfulPersistenceClearsOnlyMatchingPersistenceError() {
        assertNull(
            LocalPersistencePolicy.persistenceErrorAfterSave(
                currentError = LocalPersistencePolicy.CHAT_HISTORY_SAVE_ERROR,
                saveSucceeded = true
            )
        )
        assertEquals(
            "unrelated generation error",
            LocalPersistencePolicy.persistenceErrorAfterSave(
                currentError = "unrelated generation error",
                saveSucceeded = true
            )
        )
    }

    @Test
    fun failedChatSaveSetsPersistenceError() {
        assertEquals(
            LocalPersistencePolicy.CHAT_HISTORY_SAVE_ERROR,
            LocalPersistencePolicy.chatErrorAfterSave(currentError = null, saveSucceeded = false)
        )
    }

    @Test
    fun successfulChatSaveClearsOnlyMatchingPersistenceError() {
        assertNull(
            LocalPersistencePolicy.chatErrorAfterSave(
                currentError = LocalPersistencePolicy.CHAT_HISTORY_SAVE_ERROR,
                saveSucceeded = true
            )
        )
        assertEquals(
            "unrelated generation error",
            LocalPersistencePolicy.chatErrorAfterSave(
                currentError = "unrelated generation error",
                saveSucceeded = true
            )
        )
    }
}
