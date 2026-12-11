package com.friday.assistant.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ChatTemplateTest {
    @JvmField
    @Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun builtInsArePresentAndReadOnly() {
        assertEquals(6, ChatTemplateDefaults.builtIns.size)
        assertTrue(ChatTemplateDefaults.builtIns.all { it.builtIn })
        assertNull(
            ChatTemplateFactory.update(
                existing = ChatTemplateDefaults.builtIns.first(),
                title = "Changed",
                body = "Changed body"
            )
        )
    }

    @Test
    fun customTemplateCreateReadUpdateDeleteRoundTrips() {
        val files = tempFolder.newFolder("files")
        val store = ChatTemplateStore(files)
        val created = ChatTemplateFactory.create(
            title = "Synthetic template",
            body = "Synthetic body",
            description = "Synthetic description"
        )!!
        var custom = listOf(created)

        assertTrue(store.saveCustomTemplates(custom))
        custom = store.loadCustomTemplates()
        assertEquals(created.id, custom.single().id)
        assertEquals(created.body, custom.single().body)

        val updated = ChatTemplateFactory.update(
            existing = custom.single(),
            title = "Updated synthetic template",
            body = "Updated synthetic body"
        )!!
        custom = listOf(updated)
        assertTrue(store.saveCustomTemplates(custom))
        assertEquals("Updated synthetic body", store.loadCustomTemplates().single().body)

        custom = custom.filterNot { it.id == created.id }
        assertTrue(store.saveCustomTemplates(custom))
        assertTrue(store.loadCustomTemplates().isEmpty())
    }

    @Test
    fun customTemplateBodyPreservesLeadingAndTrailingWhitespace() {
        val rawBody = "  indented line\n    code\n\n "
        val files = tempFolder.newFolder("files")
        val store = ChatTemplateStore(files)
        val created = ChatTemplateFactory.create(title = "Synthetic", body = rawBody)!!

        assertEquals(rawBody, created.body)

        val updated = ChatTemplateFactory.update(
            existing = created,
            title = "Updated synthetic",
            body = rawBody
        )!!
        assertEquals(rawBody, updated.body)

        assertTrue(store.saveCustomTemplates(listOf(updated)))
        assertEquals(rawBody, store.loadCustomTemplates().single().body)
    }

    @Test
    fun blankTitleOrBodyIsRejected() {
        assertNull(ChatTemplateFactory.create(title = " ", body = "body"))
        assertNull(ChatTemplateFactory.create(title = "title", body = " "))
    }

    @Test
    fun maximumLengthsAreEnforced() {
        val template = ChatTemplateFactory.create(
            title = "T".repeat(ChatTemplateLimits.MAX_TITLE_LENGTH + 50),
            body = "B".repeat(ChatTemplateLimits.MAX_BODY_LENGTH + 50),
            description = "D".repeat(ChatTemplateLimits.MAX_DESCRIPTION_LENGTH + 50)
        )!!

        assertEquals(ChatTemplateLimits.MAX_TITLE_LENGTH, template.title.length)
        assertEquals(ChatTemplateLimits.MAX_BODY_LENGTH, template.body.length)
        assertEquals(ChatTemplateLimits.MAX_DESCRIPTION_LENGTH, template.description.length)
    }

    @Test
    fun malformedJsonDoesNotBreakLoading() {
        val files = tempFolder.newFolder("files")
        File(files, "friday_chat_templates.json").writeText("{ malformed")
        val store = ChatTemplateStore(files)

        assertTrue(store.loadCustomTemplates().isEmpty())
    }

    @Test
    fun partialCorruptionSkipsBadEntriesAndPreservesValidTemplates() {
        val files = tempFolder.newFolder("files")
        File(files, "friday_chat_templates.json").writeText(
            """
            {
              "templates": [
                {
                  "id": "valid-id",
                  "title": "Valid synthetic template",
                  "body": "Valid synthetic body",
                  "description": "Valid description",
                  "createdAt": 1,
                  "updatedAt": 2,
                  "builtIn": false
                },
                {
                  "id": "blank-title",
                  "title": " ",
                  "body": "Body that must be skipped"
                },
                {
                  "id": "missing-body"
                }
              ]
            }
            """.trimIndent()
        )
        val store = ChatTemplateStore(files)

        val templates = store.loadCustomTemplates()

        assertEquals(listOf("valid-id"), templates.map { it.id })
        assertEquals("Valid synthetic body", templates.single().body)
    }

    @Test
    fun saveUsesFixedLocalFileAndLeavesNoTemporaryFile() {
        val files = tempFolder.newFolder("files")
        val store = ChatTemplateStore(files)
        val template = ChatTemplateFactory.create(title = "Synthetic", body = "Body")!!

        assertTrue(store.saveCustomTemplates(listOf(template)))

        val file = File(files, "friday_chat_templates.json")
        assertTrue(file.exists())
        assertFalse(File(files, "friday_chat_templates.json.tmp").exists())
        assertEquals(1, JSONObject(file.readText()).getJSONArray("templates").length())
    }

    @Test
    fun failedTemporaryWriteCleansUpAndPreservesExistingTarget() {
        val files = tempFolder.newFolder("files")
        val store = ChatTemplateStore(files)
        val target = File(files, "friday_chat_templates.json")
        val tmp = File(files, "friday_chat_templates.json.tmp")
        val template = ChatTemplateFactory.create(title = "Synthetic", body = "Body")!!
        target.writeText("previous target")
        assertTrue(tmp.mkdir())

        assertFalse(store.saveCustomTemplates(listOf(template)))

        assertEquals("previous target", target.readText())
        assertFalse(tmp.exists())
    }

    @Test
    fun failedReplacementCleansUpTemporaryFileAndPreservesTargetPath() {
        val files = tempFolder.newFolder("files")
        val store = ChatTemplateStore(files)
        val target = File(files, "friday_chat_templates.json")
        val tmp = File(files, "friday_chat_templates.json.tmp")
        val template = ChatTemplateFactory.create(title = "Synthetic", body = "Body")!!
        assertTrue(target.mkdir())
        File(target, "keep").writeText("existing target")

        assertFalse(store.saveCustomTemplates(listOf(template)))

        assertTrue(target.isDirectory)
        assertEquals("existing target", File(target, "keep").readText())
        assertFalse(tmp.exists())
    }

    @Test
    fun saveRejectsMoreThanMaximumTemplateCountWithoutReplacingTarget() {
        val files = tempFolder.newFolder("files")
        val store = ChatTemplateStore(files)
        val target = File(files, "friday_chat_templates.json")
        val tmp = File(files, "friday_chat_templates.json.tmp")
        target.writeText("previous target")
        val templates = (0..500).map { index ->
            ChatTemplate(id = "synthetic-$index", title = "Synthetic $index", body = "Body $index")
        }

        assertFalse(store.saveCustomTemplates(templates))

        assertEquals("previous target", target.readText())
        assertFalse(tmp.exists())
    }

    @Test
    fun saveRejectsEscapedAggregateAboveFiveMegabytesWithoutReplacingTarget() {
        val files = tempFolder.newFolder("files")
        val store = ChatTemplateStore(files)
        val target = File(files, "friday_chat_templates.json")
        val tmp = File(files, "friday_chat_templates.json.tmp")
        target.writeText("previous target")
        val templates = (0 until 120).map { index ->
            ChatTemplate(
                id = "escaped-$index",
                title = "Escaped $index",
                body = "\u0000".repeat(ChatTemplateLimits.MAX_BODY_LENGTH)
            )
        }

        assertFalse(store.saveCustomTemplates(templates))

        assertEquals("previous target", target.readText())
        assertFalse(tmp.exists())
    }

    @Test
    fun loadRejectsFileWithMoreThanMaximumTemplateCount() {
        val files = tempFolder.newFolder("files")
        val target = File(files, "friday_chat_templates.json")
        val array = org.json.JSONArray()
        (0..500).forEach { index ->
            array.put(
                JSONObject()
                    .put("id", "synthetic-$index")
                    .put("title", "Synthetic $index")
                    .put("body", "Body $index")
            )
        }
        target.writeText(JSONObject().put("templates", array).toString())
        val store = ChatTemplateStore(files)

        assertTrue(store.loadCustomTemplates().isEmpty())
    }

    @Test
    fun loadAcceptsFileExactlyAtFiveMegabyteLimit() {
        val files = tempFolder.newFolder("files")
        val target = File(files, "friday_chat_templates.json")
        val prefix = "{\"templates\":[]}"
        target.writeText(prefix + " ".repeat(5_000_000 - prefix.length))
        val store = ChatTemplateStore(files)

        assertEquals(5_000_000L, target.length())
        assertTrue(store.loadCustomTemplates().isEmpty())
    }

    @Test
    fun builtInTemplatesAreNeverWrittenToCustomStore() {
        val files = tempFolder.newFolder("files")
        val store = ChatTemplateStore(files)

        assertTrue(store.saveCustomTemplates(ChatTemplateDefaults.builtIns))
        assertTrue(store.loadCustomTemplates().isEmpty())
    }

    @Test
    fun searchFiltersByTitleDescriptionAndBody() {
        val templates = listOf(
            ChatTemplate(id = "one", title = "Alpha", body = "First"),
            ChatTemplate(id = "two", title = "Beta", body = "Sentinel body"),
            ChatTemplate(id = "three", title = "Gamma", body = "", description = "Sentinel description")
        )

        assertEquals(listOf("two", "three"), ChatTemplateSearch.filter(templates, "sentinel").map { it.id })
        assertEquals(listOf("one"), ChatTemplateSearch.filter(templates, "alpha").map { it.id })
    }

    @Test
    fun applyInsertsIntoBlankDraftWithoutOverwritingNonblankDraft() {
        val blank = ChatTemplateComposer.apply(currentDraft = "", body = "Synthetic body")
        assertTrue(blank.applied)
        assertFalse(blank.requiresReplaceConfirmation)
        assertEquals("Synthetic body", blank.draft)

        val preserved = ChatTemplateComposer.apply(currentDraft = "Existing draft", body = "Synthetic body")
        assertFalse(preserved.applied)
        assertTrue(preserved.requiresReplaceConfirmation)
        assertEquals("Existing draft", preserved.draft)

        val replaced = ChatTemplateComposer.apply(
            currentDraft = "Existing draft",
            body = "Synthetic body",
            replaceExisting = true
        )
        assertTrue(replaced.applied)
        assertEquals("Synthetic body", replaced.draft)
    }
}
