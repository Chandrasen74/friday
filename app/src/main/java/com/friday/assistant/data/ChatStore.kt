package com.friday.assistant.data

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class ChatStore(filesDir: File, cacheDir: File) {
    private val file = File(filesDir, "friday_chats.json")
    private val legacyCacheFile = File(cacheDir, "friday_chats.json")
    private val tmpFile = File(filesDir, "friday_chats.json.tmp")
    private val lock = Any()

    constructor(context: Context) : this(context.filesDir, context.cacheDir)

    fun load(): Pair<List<ChatSession>, String?> {
        val source = synchronized(lock) {
            when {
                file.exists() -> file
                legacyCacheFile.exists() -> legacyCacheFile
                else -> null
            }
        } ?: return emptyList<ChatSession>() to null
        return try {
            val text = synchronized(lock) { source.readText() }
            val parsed = parseSessionsJson(text)
            if (source == legacyCacheFile && parsed.first.isNotEmpty()) {
                runCatching { save(parsed.first, parsed.second ?: parsed.first.first().id) }
            }
            parsed
        } catch (e: Exception) {
            Log.w("FRIDAY", "STORE: failed to load chats: ${e.javaClass.simpleName}")
            emptyList<ChatSession>() to null
        }
    }

    fun save(sessions: List<ChatSession>, activeSessionId: String): Boolean = synchronized(lock) {
        try {
            val obj = toJson(sessions, activeSessionId)
            tmpFile.writeText(obj.toString())
            replaceAtomically(tmpFile, file)
        } catch (e: Exception) {
            Log.w("FRIDAY", "STORE: failed to save chats: ${e.javaClass.simpleName}")
            runCatching { tmpFile.delete() }
            false
        }
    }

    fun exportJson(): String = synchronized(lock) {
        runCatching {
            if (file.exists()) {
                val (sessions, activeId) = parseSessionsJson(file.readText())
                toJson(sessions, activeId.orEmpty()).toString()
            } else {
                toJson(emptyList(), "").toString()
            }
        }.getOrDefault("{\"sessions\":[]}")
    }

    fun exportJson(sessions: List<ChatSession>, activeSessionId: String): String = runCatching {
        toJson(sessions, activeSessionId).toString()
    }.getOrDefault("{\"sessions\":[]}")

    fun parseImport(json: String): Pair<List<ChatSession>, String?> {
        return try {
            if (json.length > 5_000_000) return emptyList<ChatSession>() to null
            parseSessionsJson(json)
        } catch (e: Exception) {
            Log.w("FRIDAY", "STORE: failed to parse import: ${e.javaClass.simpleName}")
            emptyList<ChatSession>() to null
        }
    }

    fun clear(): Boolean = synchronized(lock) {
        var deletionFailed = false
        listOf(file, legacyCacheFile, tmpFile).forEach { target ->
            try {
                if (target.exists() && !target.delete()) {
                    deletionFailed = true
                }
            } catch (_: Exception) {
                deletionFailed = true
            }
        }
        val fileAbsent = try {
            !file.exists()
        } catch (_: Exception) {
            deletionFailed = true
            false
        }
        val legacyCacheAbsent = try {
            !legacyCacheFile.exists()
        } catch (_: Exception) {
            deletionFailed = true
            false
        }
        val tmpAbsent = try {
            !tmpFile.exists()
        } catch (_: Exception) {
            deletionFailed = true
            false
        }
        !deletionFailed && fileAbsent && legacyCacheAbsent && tmpAbsent
    }

    private fun toJson(sessions: List<ChatSession>, activeSessionId: String): JSONObject {
        val normalSessions = sessions.filterNot { it.incognito }
        val arr = JSONArray()
        normalSessions.forEach { s ->
            val msgs = JSONArray()
            s.messages.forEach { m ->
                msgs.put(
                    JSONObject()
                        .put("id", m.id)
                        .put("role", m.role.name)
                        .put("content", m.content)
                        .put("isError", m.isError)
                        .put("timestamp", m.timestamp)
                )
            }
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("title", s.title)
                    .put("createdAt", s.createdAt)
                    .put("updatedAt", s.updatedAt)
                    .put("messages", msgs)
            )
        }
        val resolvedActiveId = normalSessions
            .firstOrNull { it.id == activeSessionId }
            ?.id
            ?: normalSessions.firstOrNull()?.id
            .orEmpty()
        return JSONObject()
            .put("activeSessionId", resolvedActiveId)
            .put("sessions", arr)
    }

    private fun parseSessionsJson(text: String): Pair<List<ChatSession>, String?> {
        val obj = JSONObject(text)
        val activeId = obj.optString("activeSessionId").ifBlank { null }
        val arr = obj.optJSONArray("sessions") ?: JSONArray()
        val sessions = mutableListOf<ChatSession>()
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            if (s.has("incognito") && s.opt("incognito") != false) continue
            val msgsArr = s.optJSONArray("messages") ?: JSONArray()
            val messages = mutableListOf<ChatMessage>()
            for (j in 0 until msgsArr.length()) {
                val m = msgsArr.optJSONObject(j) ?: continue
                val role = runCatching { ChatRole.valueOf(m.optString("role", "ASSISTANT")) }.getOrDefault(ChatRole.ASSISTANT)
                val content = m.optString("content", "").trim()
                if (content.isBlank()) continue
                messages.add(
                    ChatMessage(
                        id = m.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                        role = role,
                        content = content.take(20000),
                        isStreaming = false,
                        isError = m.optBoolean("isError", false),
                        timestamp = m.optLong("timestamp", System.currentTimeMillis()).let { if (it <= 0L) System.currentTimeMillis() else it }
                    )
                )
            }
            val createdAt = s.optLong("createdAt", System.currentTimeMillis()).let { if (it <= 0L) System.currentTimeMillis() else it }
            val updatedAt = s.optLong("updatedAt", createdAt).let { if (it <= 0L) createdAt else it }
            sessions.add(
                ChatSession(
                    id = s.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                    title = s.optString("title", "New session").trim().ifBlank { "New session" }.take(120),
                    messages = messages,
                    createdAt = createdAt,
                    updatedAt = updatedAt,
                    incognito = false
                )
            )
        }
        val resolvedActive = sessions.firstOrNull { it.id == activeId }?.id ?: sessions.firstOrNull()?.id
        return sessions to resolvedActive
    }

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
}
