package com.friday.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IncognitoPolicyTest {
    @Test
    fun allowsLocalPersistenceRequiresNormalSession() {
        val normal = ChatSession(id = "normal", title = "Normal")
        val incognito = ChatSession(id = "private", title = "Private", incognito = true)

        assertFalse(IncognitoPolicy.allowsLocalPersistence(null))
        assertTrue(IncognitoPolicy.allowsLocalPersistence(normal))
        assertFalse(IncognitoPolicy.allowsLocalPersistence(incognito))
    }

    @Test
    fun shouldDiscardOnClearOnlyForIncognitoSession() {
        val normal = ChatSession(id = "normal", title = "Normal")
        val incognito = ChatSession(id = "private", title = "Private", incognito = true)

        assertFalse(IncognitoPolicy.shouldDiscardOnClear(null))
        assertFalse(IncognitoPolicy.shouldDiscardOnClear(normal))
        assertTrue(IncognitoPolicy.shouldDiscardOnClear(incognito))
    }

    @Test
    fun incognitoGenerationFailuresDoNotExposeRawMessages() {
        val normal = ChatSession(id = "normal", title = "Normal")
        val incognito = ChatSession(id = "private", title = "Private", incognito = true)
        val sentinel = "FRIDAY_LOCAL_FAILURE_SENTINEL"

        assertEquals(
            "generation failed",
            IncognitoPolicy.sanitizeGenerationFailure(incognito, sentinel, remote = false)
        )
        assertEquals(
            "Remote API request failed",
            IncognitoPolicy.sanitizeGenerationFailure(incognito, sentinel, remote = true)
        )
        assertEquals(
            "generation failed",
            IncognitoPolicy.sanitizeGenerationFailure(normal, sentinel, remote = false)
        )
        assertEquals(
            "Local model inference failed.",
            IncognitoPolicy.sanitizeGenerationFailure(
                normal,
                "Local model inference failed.",
                remote = false
            )
        )
        assertEquals(
            "Remote API request failed",
            IncognitoPolicy.sanitizeGenerationFailure(normal, sentinel, remote = true)
        )
        assertEquals(
            "Remote API response could not be parsed.",
            IncognitoPolicy.sanitizeGenerationFailure(
                normal,
                "Remote API response could not be parsed.",
                remote = true
            )
        )
    }
}
