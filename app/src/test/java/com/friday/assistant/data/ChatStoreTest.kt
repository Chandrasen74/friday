package com.friday.assistant.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ChatStoreTest {
    @JvmField
    @Rule
    val tempFolder = TemporaryFolder()

    private fun store(): ChatStore {
        val files = tempFolder.newFolder("files")
        val cache = tempFolder.newFolder("cache")
        return ChatStore(files, cache)
    }

    @Test
    fun saveExcludesIncognitoContentAndSanitizesActiveId() {
        val chatStore = store()
        val normal = ChatSession(
            id = "normal-id",
            title = "Normal sentinel",
            messages = listOf(ChatMessage(role = ChatRole.USER, content = "normal synthetic content"))
        )
        val incognito = ChatSession(
            id = "incognito-id",
            title = "Private sentinel",
            messages = listOf(ChatMessage(role = ChatRole.USER, content = "incognito synthetic secret")),
            incognito = true
        )

        assertTrue(chatStore.save(listOf(normal, incognito), incognito.id))

        val file = File(tempFolder.root, "files/friday_chats.json")
        val raw = file.readText()
        val json = JSONObject(raw)
        assertEquals(1, json.getJSONArray("sessions").length())
        assertEquals("normal-id", json.getString("activeSessionId"))
        assertTrue(raw.contains("normal synthetic content"))
        assertFalse(raw.contains("incognito synthetic secret"))
        assertFalse(raw.contains("Private sentinel"))
        assertFalse(raw.contains("\"incognito\""))
        assertFalse(raw.contains("sessionSearchQuery"))
        assertFalse(File(tempFolder.root, "files/friday_chats.json.tmp").exists())
    }

    @Test
    fun saveWithOnlyIncognitoSessionsStoresAnEmptyNormalList() {
        val chatStore = store()
        val incognito = ChatSession(
            id = "incognito-id",
            title = "Private sentinel",
            messages = listOf(ChatMessage(role = ChatRole.USER, content = "incognito synthetic secret")),
            incognito = true
        )

        assertTrue(chatStore.save(listOf(incognito), incognito.id))

        val json = JSONObject(File(tempFolder.root, "files/friday_chats.json").readText())
        assertEquals(0, json.getJSONArray("sessions").length())
        assertEquals("", json.getString("activeSessionId"))
        assertFalse(File(tempFolder.root, "files/friday_chats.json").readText().contains("sentinel"))
    }

    @Test
    fun exportExcludesIncognitoSessionsAndContent() {
        val chatStore = store()
        val normal = ChatSession(
            id = "normal-id",
            title = "Normal sentinel",
            messages = listOf(ChatMessage(role = ChatRole.USER, content = "normal synthetic content"))
        )
        val incognito = ChatSession(
            id = "incognito-id",
            title = "Private sentinel",
            messages = listOf(ChatMessage(role = ChatRole.USER, content = "incognito synthetic secret")),
            incognito = true
        )

        val exported = chatStore.exportJson(listOf(normal, incognito), incognito.id)

        assertTrue(exported.contains("normal synthetic content"))
        assertFalse(exported.contains("incognito synthetic secret"))
        assertFalse(exported.contains("Private sentinel"))
        assertEquals("normal-id", JSONObject(exported).getString("activeSessionId"))
    }

    @Test
    fun exportFromDiskFiltersUntrustedIncognitoEntries() {
        val files = tempFolder.newFolder("files")
        val cache = tempFolder.newFolder("cache")
        val chatStore = ChatStore(files, cache)
        File(files, "friday_chats.json").writeText(
            """
            {
              "activeSessionId": "private-id",
              "sessions": [
                {
                  "id": "private-id",
                  "title": "Private sentinel",
                  "incognito": true,
                  "messages": [
                    {"id":"private-message","role":"USER","content":"incognito synthetic secret","timestamp":1}
                  ]
                }
              ]
            }
            """.trimIndent()
        )

        val exported = chatStore.exportJson()

        assertFalse(exported.contains("incognito synthetic secret"))
        assertEquals(0, JSONObject(exported).getJSONArray("sessions").length())
        assertEquals("", JSONObject(exported).getString("activeSessionId"))
    }

    @Test
    fun importSkipsIncognitoEntriesAndRestoresNormalSessionsAsNonIncognito() {
        val chatStore = store()
        val json = """
            {
              "activeSessionId": "private-id",
              "sessions": [
                {
                  "id": "private-id",
                  "title": "Private sentinel",
                  "incognito": true,
                  "messages": [
                    {"id":"private-message","role":"USER","content":"incognito synthetic secret","timestamp":1}
                  ]
                },
                {
                  "id": "normal-id",
                  "title": "Normal sentinel",
                  "messages": [
                    {"id":"normal-message","role":"USER","content":"normal synthetic content","timestamp":1}
                  ]
                }
              ]
            }
        """.trimIndent()

        val (sessions, activeId) = chatStore.parseImport(json)

        assertEquals(listOf("normal-id"), sessions.map { it.id })
        assertEquals("normal-id", activeId)
        assertFalse(sessions.single().incognito)
        assertFalse(sessions.any { it.messages.any { message -> message.content.contains("secret") } })
    }

    @Test
    fun importAcceptsOnlyExplicitFalseIncognitoMarker() {
        val chatStore = store()
        val falseMarker = """
            {
              "activeSessionId": "normal-id",
              "sessions": [
                {
                  "id": "normal-id",
                  "title": "Normal sentinel",
                  "incognito": false,
                  "messages": []
                }
              ]
            }
        """.trimIndent()

        val (sessions, activeId) = chatStore.parseImport(falseMarker)

        assertEquals(listOf("normal-id"), sessions.map { it.id })
        assertEquals("normal-id", activeId)
        assertFalse(sessions.single().incognito)
    }

    @Test
    fun importRejectsMalformedIncognitoMarkers() {
        val chatStore = store()
        val malformedMarkers = listOf(
            "true",
            "\"yes\"",
            "1",
            "0",
            "\"true\"",
            "null",
            "[]",
            "{}"
        )

        malformedMarkers.forEach { marker ->
            val json = """
                {
                  "activeSessionId": "untrusted-id",
                  "sessions": [
                    {
                      "id": "untrusted-id",
                      "title": "Untrusted sentinel",
                      "incognito": $marker,
                      "messages": [
                        {"id":"untrusted-message","role":"USER","content":"untrusted content","timestamp":1}
                      ]
                    }
                  ]
                }
            """.trimIndent()

            val (sessions, activeId) = chatStore.parseImport(json)

            assertTrue("Marker $marker should be rejected", sessions.isEmpty())
            assertTrue(activeId == null)
        }
    }

    @Test
    fun incognitoPolicyDisablesLocalPersistenceAndTelemetry() {
        val normal = ChatSession(id = "normal", title = "Normal")
        val incognito = ChatSession(id = "private", title = "Private", incognito = true)

        assertTrue(IncognitoPolicy.allowsLocalPersistence(normal))
        assertFalse(IncognitoPolicy.allowsLocalPersistence(incognito))
        assertTrue(IncognitoPolicy.allowsTelemetry(normal))
        assertFalse(IncognitoPolicy.allowsTelemetry(incognito))
        assertFalse(IncognitoPolicy.allowsTelemetry(null))
    }

    @Test
    fun clearDeletesAllTargetsAndReturnsTrue() {
        val files = tempFolder.newFolder("files")
        val cache = tempFolder.newFolder("cache")
        val chatStore = ChatStore(files, cache)
        File(files, "friday_chats.json").writeText("current")
        File(cache, "friday_chats.json").writeText("legacy")
        File(files, "friday_chats.json.tmp").writeText("temporary")

        assertTrue(chatStore.clear())

        assertFalse(File(files, "friday_chats.json").exists())
        assertFalse(File(cache, "friday_chats.json").exists())
        assertFalse(File(files, "friday_chats.json.tmp").exists())
    }

    @Test
    fun clearReportsUndeletableTargetAndStillAttemptsOtherTargets() {
        val files = tempFolder.newFolder("files")
        val cache = tempFolder.newFolder("cache")
        val chatStore = ChatStore(files, cache)
        val target = File(files, "friday_chats.json")
        val legacy = File(cache, "friday_chats.json")
        val tmp = File(files, "friday_chats.json.tmp")
        assertTrue(target.mkdir())
        File(target, "keep").writeText("synthetic content")
        legacy.writeText("legacy")
        tmp.writeText("temporary")

        assertFalse(chatStore.clear())

        assertTrue(target.exists())
        assertEquals("synthetic content", File(target, "keep").readText())
        assertFalse(legacy.exists())
        assertFalse(tmp.exists())
    }

    @Test
    fun legacyJsonWithoutIncognitoFieldStillLoads() {
        val files = tempFolder.newFolder("files")
        val cache = tempFolder.newFolder("cache")
        val chatStore = ChatStore(files, cache)
        File(files, "friday_chats.json").writeText(
            """
            {
              "activeSessionId": "legacy-id",
              "sessions": [
                {
                  "id": "legacy-id",
                  "title": "Legacy sentinel",
                  "createdAt": 1,
                  "updatedAt": 2,
                  "messages": [
                    {"id":"legacy-message","role":"ASSISTANT","content":"legacy synthetic content","timestamp":3}
                  ]
                }
              ]
            }
            """.trimIndent()
        )

        val (sessions, activeId) = chatStore.load()

        assertEquals("legacy-id", sessions.single().id)
        assertEquals("legacy-id", activeId)
        assertFalse(sessions.single().incognito)
    }
}
