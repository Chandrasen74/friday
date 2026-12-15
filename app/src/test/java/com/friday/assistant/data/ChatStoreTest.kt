package com.friday.assistant.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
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
            messages = listOf(
                ChatMessage(
                    id = "incognito-streaming-id",
                    role = ChatRole.ASSISTANT,
                    content = "incognito synthetic secret",
                    isStreaming = true
                )
            ),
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
    fun saveStreamingMessagePersistsPartialContentAndMarker() {
        val chatStore = store()
        val session = ChatSession(
            id = "normal-id",
            title = "Streaming session",
            messages = listOf(
                ChatMessage(role = ChatRole.USER, content = "Synthetic prompt"),
                ChatMessage(
                    id = "assistant-id",
                    role = ChatRole.ASSISTANT,
                    content = "Partial synthetic response",
                    isStreaming = true
                )
            )
        )

        assertTrue(chatStore.save(listOf(session), session.id))

        val json = JSONObject(File(tempFolder.root, "files/friday_chats.json").readText())
        val message = json.getJSONArray("sessions")
            .getJSONObject(0)
            .getJSONArray("messages")
            .getJSONObject(1)
        assertEquals("Partial synthetic response", message.getString("content"))
        assertTrue(message.getBoolean("isStreaming"))
    }

    @Test
    fun loadRecoversPersistedStreamingMessageWithoutSynchronousPersistence() {
        val files = tempFolder.newFolder("files")
        val cache = tempFolder.newFolder("cache")
        val chatStore = ChatStore(files, cache)
        File(files, "friday_chats.json").writeText(
            """
            {
              "activeSessionId": "normal-id",
              "sessions": [
                {
                  "id": "normal-id",
                  "title": "Streaming session",
                  "messages": [
                    {
                      "id": "assistant-id",
                      "role": "ASSISTANT",
                      "content": "Partial synthetic response",
                      "isStreaming": true,
                      "timestamp": 1
                    }
                  ]
                }
              ]
            }
            """.trimIndent()
        )

        val loaded = chatStore.load()
        val message = loaded.sessions.single().messages.single()

        assertFalse(message.isStreaming)
        assertTrue(message.isError)
        assertTrue(loaded.requiresPersistence)
        assertEquals(
            "Partial synthetic response\n\n[Generation interrupted when the app closed.]",
            message.content
        )

        val persisted = JSONObject(File(files, "friday_chats.json").readText())
            .getJSONArray("sessions")
            .getJSONObject(0)
            .getJSONArray("messages")
            .getJSONObject(0)
        assertTrue(persisted.getBoolean("isStreaming"))
        assertFalse(persisted.optBoolean("isError"))
        assertEquals("Partial synthetic response", persisted.getString("content"))
    }

    @Test
    fun loadPreservesRawWhitespaceWhileRecoveringStreamingMessage() {
        val files = tempFolder.newFolder("files")
        val cache = tempFolder.newFolder("cache")
        val chatStore = ChatStore(files, cache)
        File(files, "friday_chats.json").writeText(
            """
            {
              "activeSessionId": "normal-id",
              "sessions": [
                {
                  "id": "normal-id",
                  "title": "Streaming session",
                  "messages": [
                    {
                      "id": "assistant-id",
                      "role": "ASSISTANT",
                      "content": "  Partial synthetic response  ",
                      "isStreaming": true,
                      "timestamp": 1
                    }
                  ]
                }
              ]
            }
            """.trimIndent()
        )

        val message = chatStore.load().sessions.single().messages.single()

        assertEquals(
            "  Partial synthetic response  \n\n${GenerationInterruptionPolicy.INTERRUPTED_NOTICE}",
            message.content
        )
    }

    @Test
    fun loadKeepsLongInterruptedReplyStableAcrossRepeatedLoads() {
        val files = tempFolder.newFolder("files")
        val cache = tempFolder.newFolder("cache")
        val chatStore = ChatStore(files, cache)
        val partial = "x".repeat(20_500)
        File(files, "friday_chats.json").writeText(
            """
            {
              "activeSessionId": "normal-id",
              "sessions": [
                {
                  "id": "normal-id",
                  "title": "Long streaming session",
                  "messages": [
                    {
                      "id": "assistant-id",
                      "role": "ASSISTANT",
                      "content": "$partial",
                      "isStreaming": true,
                      "timestamp": 1
                    }
                  ]
                }
              ]
            }
            """.trimIndent()
        )

        val expected = "$partial\n\n${GenerationInterruptionPolicy.INTERRUPTED_NOTICE}"

        val firstLoad = chatStore.load()
        val first = firstLoad.sessions.single().messages.single()
        assertEquals(expected, first.content)
        assertFalse(first.isStreaming)
        assertTrue(first.isError)
        assertTrue(firstLoad.requiresPersistence)

        val secondLoad = chatStore.load()
        val second = secondLoad.sessions.single().messages.single()
        assertEquals(expected, second.content)
        assertFalse(second.isStreaming)
        assertTrue(second.isError)

        assertTrue(chatStore.save(firstLoad.sessions, firstLoad.activeSessionId.orEmpty()))
        val persisted = JSONObject(File(files, "friday_chats.json").readText())
            .getJSONArray("sessions")
            .getJSONObject(0)
            .getJSONArray("messages")
            .getJSONObject(0)
        assertEquals(expected, persisted.getString("content"))
        assertFalse(persisted.getBoolean("isStreaming"))
        assertTrue(persisted.getBoolean("isError"))
    }

    @Test
    fun importKeepsLongInterruptedReplyStableAcrossRepeatedParses() {
        val chatStore = store()
        val partial = "y".repeat(20_500)
        val json = """
            {
              "activeSessionId": "normal-id",
              "sessions": [
                {
                  "id": "normal-id",
                  "title": "Long imported session",
                  "messages": [
                    {
                      "id": "assistant-id",
                      "role": "ASSISTANT",
                      "content": "$partial",
                      "isStreaming": true,
                      "timestamp": 1
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val expected = "$partial\n\n${GenerationInterruptionPolicy.INTERRUPTED_NOTICE}"

        val first = chatStore.parseImport(json).first.single().messages.single()
        assertEquals(expected, first.content)
        assertFalse(first.isStreaming)
        assertTrue(first.isError)

        val second = chatStore.parseImport(json).first.single().messages.single()
        assertEquals(expected, second.content)
        assertFalse(second.isStreaming)
        assertTrue(second.isError)
    }

    @Test
    fun loadRecoversBlankStreamingMessageInsteadOfDroppingIt() = runTest {
        val files = tempFolder.newFolder("files")
        val cache = tempFolder.newFolder("cache")
        val chatStore = ChatStore(files, cache)
        File(files, "friday_chats.json").writeText(
            """
            {
              "activeSessionId": "normal-id",
              "sessions": [
                {
                  "id": "normal-id",
                  "title": "Streaming session",
                  "messages": [
                    {
                      "id": "assistant-id",
                      "role": "ASSISTANT",
                      "content": "",
                      "isStreaming": true,
                      "timestamp": 1
                    }
                  ]
                }
              ]
            }
            """.trimIndent()
        )

        val loaded = chatStore.load()
        val message = loaded.sessions.single().messages.single()

        assertFalse(message.isStreaming)
        assertTrue(message.isError)
        assertEquals("(interrupted)", message.content)
        assertTrue(loaded.requiresPersistence)

        val beforeAsyncPersistence = JSONObject(File(files, "friday_chats.json").readText())
            .getJSONArray("sessions")
            .getJSONObject(0)
            .getJSONArray("messages")
            .getJSONObject(0)
        assertTrue(beforeAsyncPersistence.getBoolean("isStreaming"))
        assertEquals("", beforeAsyncPersistence.getString("content"))

        var saved = false
        val saveAccepted = chatStore.persistenceCoordinator.runSave(loaded.persistencePoint) {
            saved = chatStore.save(loaded.sessions, loaded.activeSessionId.orEmpty())
        }
        assertTrue(saveAccepted)
        assertTrue(saved)
        val persisted = JSONObject(File(files, "friday_chats.json").readText())
            .getJSONArray("sessions")
            .getJSONObject(0)
            .getJSONArray("messages")
            .getJSONObject(0)
        assertFalse(persisted.getBoolean("isStreaming"))
        assertTrue(persisted.getBoolean("isError"))
        assertEquals("(interrupted)", persisted.getString("content"))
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
    fun durableClearPersistsAnEmptySnapshotAndRemovesLegacyState() {
        val files = tempFolder.newFolder("files")
        val cache = tempFolder.newFolder("cache")
        val chatStore = ChatStore(files, cache)
        val session = ChatSession(
            id = "old-session",
            title = "Old session",
            messages = listOf(ChatMessage(role = ChatRole.USER, content = "old content"))
        )
        assertTrue(chatStore.save(listOf(session), session.id))
        File(cache, "friday_chats.json").writeText("legacy")
        File(files, "friday_chats.json.tmp").writeText("temporary")

        assertTrue(chatStore.clearAndPersistEmptyState())

        val persisted = JSONObject(File(files, "friday_chats.json").readText())
        assertEquals(0, persisted.getJSONArray("sessions").length())
        assertEquals("", persisted.getString("activeSessionId"))
        assertFalse(File(cache, "friday_chats.json").exists())
        assertFalse(File(files, "friday_chats.json.tmp").exists())
        assertTrue(chatStore.load().sessions.isEmpty())
    }

    @Test
    fun durableClearTreatsCleanupFailureAsSuccessAfterPrimarySnapshotIsEmpty() {
        val files = tempFolder.newFolder("files")
        val cache = tempFolder.newFolder("cache")
        val legacy = File(cache, "friday_chats.json")
        assertTrue(legacy.mkdirs())
        File(legacy, "keep").writeText("synthetic content")
        val chatStore = ChatStore(files, cache)

        assertTrue(chatStore.clearAndPersistEmptyState())

        val persisted = JSONObject(File(files, "friday_chats.json").readText())
        assertEquals(0, persisted.getJSONArray("sessions").length())
        assertEquals("", persisted.getString("activeSessionId"))
        assertTrue(legacy.exists())
    }

    @Test
    fun saveReportsFailedReplacementAndPreservesExistingSnapshot() {
        val files = tempFolder.newFolder("files")
        val cache = tempFolder.newFolder("cache")
        val primary = File(files, "friday_chats.json")
        primary.writeText("old snapshot")
        val chatStore = ChatStore(files, cache, ChatFileReplacer { _, _ -> false })
        val session = ChatSession(
            id = "new-session",
            title = "New session",
            messages = listOf(ChatMessage(role = ChatRole.USER, content = "new content"))
        )

        assertFalse(chatStore.save(listOf(session), session.id))

        assertEquals("old snapshot", primary.readText())
        assertTrue(
            files.listFiles { file -> file.name.startsWith("friday_chats.json.tmp.") }.orEmpty().isEmpty()
        )
    }

    @Test
    fun durableClearReportsFailedReplacementAndPreservesLegacyAndTemporaryState() {
        val files = tempFolder.newFolder("files")
        val cache = tempFolder.newFolder("cache")
        val primary = File(files, "friday_chats.json")
        val legacy = File(cache, "friday_chats.json")
        val temporary = File(files, "friday_chats.json.tmp")
        primary.writeText("old snapshot")
        legacy.writeText("legacy snapshot")
        temporary.writeText("temporary snapshot")
        val chatStore = ChatStore(files, cache, ChatFileReplacer { _, _ -> false })

        assertFalse(chatStore.clearAndPersistEmptyState())

        assertEquals("old snapshot", primary.readText())
        assertTrue(legacy.exists())
        assertTrue(temporary.exists())
    }

    @Test
    fun storesForSameFilesShareLockAndUseDistinctTemporaryFiles() {
        val files = tempFolder.newFolder("files")
        val cache = tempFolder.newFolder("cache")
        val first = ChatStore(files, cache)
        val second = ChatStore(files, cache)

        val lockField = ChatStore::class.java.getDeclaredField("lock").apply { isAccessible = true }
        val tmpField = ChatStore::class.java.getDeclaredField("tmpFile").apply { isAccessible = true }
        val firstLock = lockField.get(first)
        val secondLock = lockField.get(second)
        val firstTmp = (tmpField.get(first) as File).absolutePath
        val secondTmp = (tmpField.get(second) as File).absolutePath

        assertSame(firstLock, secondLock)
        assertNotEquals(firstTmp, secondTmp)
    }

    @Test
    fun clearRemovesStaleTemporaryFilesFromSharedStoreDirectory() {
        val files = tempFolder.newFolder("files")
        val cache = tempFolder.newFolder("cache")
        val chatStore = ChatStore(files, cache)
        val staleTmp = File(files, "friday_chats.json.tmp.stale-instance")
        staleTmp.writeText("temporary")

        assertTrue(chatStore.clear())

        assertFalse(staleTmp.exists())
    }

    @Test
    fun persistenceOrderedAfterClearWaitsForClearCompletion() = runTest {
        val order = ChatPersistenceOrder()
        val clearId = order.beginClear()
        var persisted = false

        val save = launch(start = CoroutineStart.UNDISPATCHED) {
            order.awaitClear(order.latestClearId())
            persisted = true
        }

        assertFalse(persisted)
        order.completeClear(clearId)
        save.join()
        assertTrue(persisted)
    }

    @Test
    fun saveBeforeNewerClearIsSuperseded() = runTest {
        val order = ChatPersistenceOrder()
        val firstClear = order.beginClear()
        val capturedBeforeSecondClear = order.latestClearId()
        val secondClear = order.beginClear()
        var staleSavePersisted = false

        val staleSave = launch(start = CoroutineStart.UNDISPATCHED) {
            order.awaitClear(capturedBeforeSecondClear)
            if (!order.isSaveSuperseded(capturedBeforeSecondClear)) {
                staleSavePersisted = true
            }
        }

        order.completeClear(firstClear)
        staleSave.join()
        assertFalse(staleSavePersisted)
        assertTrue(order.isSaveSuperseded(capturedBeforeSecondClear))

        order.completeClear(secondClear)
        val capturedAfterSecondClear = order.latestClearId()
        order.awaitClear(capturedAfterSecondClear)
        assertFalse(order.isSaveSuperseded(capturedAfterSecondClear))
    }

    @Test
    fun trailingSaveBeforeClearIsSupersededAndNewGenerationSaveAfterClearPersists() = runTest {
        val chatStore = store()
        val firstGeneration = ChatSession(
            id = "generation-1",
            title = "First generation",
            messages = listOf(ChatMessage(role = ChatRole.ASSISTANT, content = "first generation"))
        )
        val secondGeneration = ChatSession(
            id = "generation-2",
            title = "Second generation",
            messages = listOf(ChatMessage(role = ChatRole.ASSISTANT, content = "second generation"))
        )
        assertTrue(chatStore.save(listOf(firstGeneration), firstGeneration.id))

        val order = ChatPersistenceOrder()
        val capturedBeforeClear = order.latestClearId()
        val allowTrailingSaveCheck = CompletableDeferred<Unit>()
        var staleSavePersisted = false
        val trailingSave = launch(start = CoroutineStart.UNDISPATCHED) {
            order.awaitClear(capturedBeforeClear)
            allowTrailingSaveCheck.await()
            if (!order.isSaveSuperseded(capturedBeforeClear)) {
                staleSavePersisted = chatStore.save(listOf(firstGeneration), firstGeneration.id)
            }
        }

        val clearId = order.beginClear()
        assertTrue(chatStore.clear())
        order.completeClear(clearId)
        allowTrailingSaveCheck.complete(Unit)
        trailingSave.join()

        assertFalse(staleSavePersisted)
        assertFalse(File(tempFolder.root, "files/friday_chats.json").exists())

        val capturedAfterClear = order.latestClearId()
        val newGenerationSave = launch(start = CoroutineStart.UNDISPATCHED) {
            order.awaitClear(capturedAfterClear)
            if (!order.isSaveSuperseded(capturedAfterClear)) {
                chatStore.save(listOf(secondGeneration), secondGeneration.id)
            }
        }
        newGenerationSave.join()

        val persisted = JSONObject(File(tempFolder.root, "files/friday_chats.json").readText())
            .getJSONArray("sessions")
            .getJSONObject(0)
            .getJSONArray("messages")
            .getJSONObject(0)
        assertEquals("second generation", persisted.getString("content"))
    }

    @Test
    fun staleSaveFromAnotherStoreInstanceCannotOutliveClear() = runTest {
        val files = tempFolder.newFolder("files")
        val cache = tempFolder.newFolder("cache")
        val firstStore = ChatStore(files, cache)
        val secondStore = ChatStore(files, cache)
        val staleSession = ChatSession(
            id = "stale-session",
            title = "Stale session",
            messages = listOf(ChatMessage(role = ChatRole.USER, content = "stale content"))
        )
        val staleSaveEntered = CompletableDeferred<Unit>()
        val releaseStaleSave = CompletableDeferred<Unit>()
        val staleSavePoint = secondStore.persistenceCoordinator.captureSavePoint()

        val staleSave = launch {
            secondStore.persistenceCoordinator.runSave(staleSavePoint) {
                staleSaveEntered.complete(Unit)
                releaseStaleSave.await()
                secondStore.save(listOf(staleSession), staleSession.id)
            }
        }
        staleSaveEntered.await()

        val clearJob = firstStore.persistenceCoordinator.startClear(this) {
            firstStore.clear()
        }
        yield()

        assertFalse(clearJob.isCompleted)
        releaseStaleSave.complete(Unit)
        staleSave.join()
        clearJob.join()

        assertFalse(File(files, "friday_chats.json").exists())
    }

    @Test
    fun delayedOlderClearCannotDeleteNewerPostClearSaveAcrossStoreInstances() = runTest {
        val files = tempFolder.newFolder("files")
        val cache = tempFolder.newFolder("cache")
        val firstStore = ChatStore(files, cache)
        val secondStore = ChatStore(files, cache)
        val newSession = ChatSession(
            id = "new-session",
            title = "New session",
            messages = listOf(ChatMessage(role = ChatRole.USER, content = "new content"))
        )
        val olderClearStarted = CompletableDeferred<Unit>()
        val releaseOlderClear = CompletableDeferred<Unit>()

        val olderClear = firstStore.persistenceCoordinator.startClear(this) {
            olderClearStarted.complete(Unit)
            releaseOlderClear.await()
            firstStore.clear()
        }
        olderClearStarted.await()

        val newerClear = secondStore.persistenceCoordinator.startClear(this) {
            secondStore.clear()
        }
        val postClearSavePoint = secondStore.persistenceCoordinator.captureSavePoint()
        val postClearSaveStarted = CompletableDeferred<Unit>()
        var postClearSaveRan = false
        val postClearSave = launch {
            postClearSaveStarted.complete(Unit)
            val saveWasCurrent = secondStore.persistenceCoordinator.runSave(postClearSavePoint) {
                postClearSaveRan = secondStore.save(listOf(newSession), newSession.id)
            }
            assertTrue(saveWasCurrent)
        }
        postClearSaveStarted.await()
        assertFalse(postClearSave.isCompleted)

        releaseOlderClear.complete(Unit)
        olderClear.join()
        newerClear.join()
        postClearSave.join()

        assertTrue(postClearSaveRan)
        val persisted = JSONObject(File(files, "friday_chats.json").readText())
            .getJSONArray("sessions")
            .getJSONObject(0)
            .getJSONArray("messages")
            .getJSONObject(0)
        assertEquals("new content", persisted.getString("content"))
    }

    @Test
    fun loadDuringPendingClearWaitsAndDoesNotResurrectChats() = runTest {
        val files = tempFolder.newFolder("files")
        val cache = tempFolder.newFolder("cache")
        val firstStore = ChatStore(files, cache)
        val secondStore = ChatStore(files, cache)
        File(files, "friday_chats.json").writeText(
            """
            {
              "activeSessionId": "old-session",
              "sessions": [
                {
                  "id": "old-session",
                  "title": "Old session",
                  "messages": [
                    {"id":"old-message","role":"USER","content":"old content","timestamp":1}
                  ]
                }
              ]
            }
            """.trimIndent()
        )
        val clearStarted = CompletableDeferred<Unit>()
        val releaseClear = CompletableDeferred<Unit>()

        val clearJob = firstStore.persistenceCoordinator.startClear(this) {
            clearStarted.complete(Unit)
            releaseClear.await()
            firstStore.clear()
        }
        clearStarted.await()

        val loadJob = async(Dispatchers.IO) { secondStore.load() }
        val earlyLoad = try {
            withTimeoutOrNull(500L) { loadJob.await() }
        } finally {
            releaseClear.complete(Unit)
        }

        assertTrue("Load must wait for the pending clear", earlyLoad == null)
        clearJob.join()
        val loaded = loadJob.await()

        assertTrue(loaded.sessions.isEmpty())
        assertFalse(File(files, "friday_chats.json").exists())
    }

    @Test
    fun staleLoadedSnapshotCannotBePersistedAfterClear() = runTest {
        val files = tempFolder.newFolder("files")
        val cache = tempFolder.newFolder("cache")
        val firstStore = ChatStore(files, cache)
        val secondStore = ChatStore(files, cache)
        File(files, "friday_chats.json").writeText(
            """
            {
              "activeSessionId": "old-session",
              "sessions": [
                {
                  "id": "old-session",
                  "title": "Old session",
                  "messages": [
                    {"id":"old-message","role":"USER","content":"old content","timestamp":1}
                  ]
                }
              ]
            }
            """.trimIndent()
        )
        val staleLoad = secondStore.load()
        assertEquals("old-session", staleLoad.sessions.single().id)

        val clearJob = firstStore.persistenceCoordinator.startClear(this) {
            firstStore.clear()
        }
        clearJob.join()

        var staleSaveRan = false
        val saveAccepted = secondStore.persistenceCoordinator.runSave(staleLoad.persistencePoint) {
            staleSaveRan = secondStore.save(staleLoad.sessions, staleLoad.activeSessionId.orEmpty())
        }

        assertFalse(saveAccepted)
        assertFalse(staleSaveRan)
        assertFalse(File(files, "friday_chats.json").exists())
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
