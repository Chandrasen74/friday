package com.friday.assistant.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * Stores user-created template bodies as local private data in a fixed app file.
 * Built-in templates remain code-owned and are never written here.
 */
class ChatTemplateStore(filesDir: File) {
    private val file = File(filesDir, FILE_NAME)
    private val lock = Any()

    constructor(context: Context) : this(context.filesDir)

    fun loadCustomTemplates(): List<ChatTemplate> = synchronized(lock) {
        if (!file.exists()) return emptyList()
        if (file.length() > MAX_FILE_BYTES) return emptyList()
        val templates = runCatching { parseTemplates(file.readText()) }.getOrDefault(emptyList())
        templates.filterNot { it.builtIn }
    }

    fun saveCustomTemplates(templates: List<ChatTemplate>): Boolean = synchronized(lock) {
        val tmp = File(file.parentFile ?: return false, "$FILE_NAME.tmp")
        try {
            val staleRemoved = runCatching {
                !tmp.exists() || (!tmp.isDirectory && tmp.delete())
            }.getOrDefault(false)
            if (!staleRemoved) {
                return@synchronized false
            }
            val validTemplates = templates.asSequence()
                .filterNot { it.builtIn }
                .filterNot { it.id in builtInIds }
                .mapNotNull { normalize(it) }
                .distinctBy { it.id }
                .toList()
            if (validTemplates.size > MAX_TEMPLATE_COUNT) {
                return@synchronized false
            }
            val array = JSONArray()
            validTemplates.forEach { array.put(toJson(it)) }
            val root = JSONObject().put("templates", array)
            val serialized = root.toString()
            if (serialized.toByteArray(Charsets.UTF_8).size.toLong() > MAX_FILE_BYTES) {
                return@synchronized false
            }
            tmp.writeText(serialized)
            replaceAtomically(tmp, file)
        } catch (_: Exception) {
            false
        } finally {
            runCatching {
                if (tmp.exists()) tmp.delete()
            }
        }
    }

    private fun parseTemplates(text: String): List<ChatTemplate> {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return emptyList()
        val array = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            JSONObject(trimmed).optJSONArray("templates") ?: JSONArray()
        }
        if (array.length() > MAX_TEMPLATE_COUNT) return emptyList()
        val templates = mutableListOf<ChatTemplate>()
        val seenIds = mutableSetOf<String>()
        for (index in 0 until array.length()) {
            val obj = array.optJSONObject(index) ?: continue
            val template = fromJson(obj) ?: continue
            if (template.id in builtInIds || !seenIds.add(template.id)) continue
            templates += template
        }
        return templates
    }

    private fun fromJson(obj: JSONObject): ChatTemplate? {
        if (obj.optBoolean("builtIn", false)) return null
        val title = obj.optString("title", "").trim().take(ChatTemplateLimits.MAX_TITLE_LENGTH)
        val rawBody = obj.optString("body", "")
        if (title.isBlank() || rawBody.isBlank()) return null
        val body = rawBody.take(ChatTemplateLimits.MAX_BODY_LENGTH)
        val now = System.currentTimeMillis()
        return ChatTemplate(
            id = obj.optString("id", "").trim().take(128).ifBlank { UUID.randomUUID().toString() },
            title = title,
            body = body,
            description = obj.optString("description", "")
                .trim()
                .take(ChatTemplateLimits.MAX_DESCRIPTION_LENGTH),
            createdAt = obj.optLong("createdAt", now).let { if (it <= 0L) now else it },
            updatedAt = obj.optLong("updatedAt", now).let { if (it <= 0L) now else it },
            builtIn = false
        )
    }

    private fun normalize(template: ChatTemplate): ChatTemplate? {
        val title = template.title.trim().take(ChatTemplateLimits.MAX_TITLE_LENGTH)
        if (title.isBlank() || template.body.isBlank()) return null
        val body = template.body.take(ChatTemplateLimits.MAX_BODY_LENGTH)
        return template.copy(
            id = template.id.trim().take(128).ifBlank { UUID.randomUUID().toString() },
            title = title,
            body = body,
            description = template.description.trim().take(ChatTemplateLimits.MAX_DESCRIPTION_LENGTH),
            builtIn = false
        )
    }

    private fun toJson(template: ChatTemplate): JSONObject = JSONObject()
        .put("id", template.id)
        .put("title", template.title)
        .put("body", template.body)
        .put("description", template.description)
        .put("createdAt", template.createdAt)
        .put("updatedAt", template.updatedAt)
        .put("builtIn", false)

    private fun replaceAtomically(tmp: File, target: File): Boolean {
        return try {
            Files.move(
                tmp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
            true
        } catch (_: Exception) {
            replaceWithFallback(tmp, target)
        }
    }

    private fun replaceWithFallback(tmp: File, target: File): Boolean {
        return try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            true
        } catch (_: Exception) {
            runCatching { tmp.delete() }
            false
        }
    }

    companion object {
        private const val FILE_NAME = "friday_chat_templates.json"
        private const val MAX_FILE_BYTES = 5_000_000L
        private const val MAX_TEMPLATE_COUNT = 500
        private val builtInIds = ChatTemplateDefaults.builtIns.map { it.id }.toSet()
    }
}
