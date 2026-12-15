package com.friday.assistant.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal fun interface ChatFileReplacer {
    fun replace(source: File, target: File): Boolean
}

private fun replaceFileAtomically(source: File, target: File): Boolean {
    return try {
        Files.move(
            source.toPath(),
            target.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE
        )
        true
    } catch (_: Exception) {
        replaceWithFallback(source, target)
    }
}

private fun replaceWithFallback(source: File, target: File): Boolean {
    return try {
        Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        true
    } catch (_: Exception) {
        runCatching { source.delete() }
        false
    }
}

internal class ChatPersistenceOrder {
    private val lock = Any()
    private var nextClearId = 0L
    private var latestClearId: Long? = null
    private val pendingClears = mutableMapOf<Long, CompletableDeferred<Unit>>()

    fun beginClear(): Long = synchronized(lock) {
        val clearId = ++nextClearId
        latestClearId = clearId
        pendingClears[clearId] = CompletableDeferred()
        clearId
    }

    fun latestClearId(): Long? = synchronized(lock) { latestClearId }

    /**
     * A save captures the latest clear id when it is requested. If another
     * clear starts later, that newer clear must win even when the older save
     * reaches the filesystem first.
     */
    fun isSaveSuperseded(capturedClearId: Long?): Boolean =
        synchronized(lock) { latestClearId != capturedClearId }

    fun completeClear(clearId: Long) {
        val completion = synchronized(lock) { pendingClears.remove(clearId) }
        completion?.complete(Unit)
    }

    suspend fun awaitClear(clearId: Long?) {
        if (clearId == null) return
        val completion = synchronized(lock) { pendingClears[clearId] } ?: return
        completion.await()
    }
}

data class ChatStoreLoadResult(
    val sessions: List<ChatSession>,
    val activeSessionId: String?,
    val requiresPersistence: Boolean,
    val persistencePoint: Long? = null
)

class ChatStore(filesDir: File, cacheDir: File) {
    private val filesDirectory = filesDir
    private val file = File(filesDir, CHAT_FILE_NAME)
    private val legacyCacheFile = File(cacheDir, CHAT_FILE_NAME)
    private val tmpFile = File(filesDir, "$TEMP_FILE_PREFIX${UUID.randomUUID()}")
    private var fileReplacer: ChatFileReplacer = ChatFileReplacer { source, target ->
        replaceFileAtomically(source, target)
    }
    private val state = sharedStateFor(file)
    private val lock = state.lock
    internal val persistenceOrder = state.persistenceOrder
    internal val persistenceCoordinator = state.persistenceCoordinator

    constructor(context: Context) : this(context.filesDir, context.cacheDir)

    internal constructor(
        filesDir: File,
        cacheDir: File,
        fileReplacer: ChatFileReplacer
    ) : this(filesDir, cacheDir) {
        this.fileReplacer = fileReplacer
    }

    fun load(): ChatStoreLoadResult = runBlocking {
        persistenceCoordinator.runLoad { persistencePoint ->
            loadUncoordinated(persistencePoint)
        }
    }

    private fun loadUncoordinated(persistencePoint: Long?): ChatStoreLoadResult {
        val source = synchronized(lock) {
            when {
                file.exists() -> file
                legacyCacheFile.exists() -> legacyCacheFile
                else -> null
            }
        } ?: return ChatStoreLoadResult(
            sessions = emptyList(),
            activeSessionId = null,
            requiresPersistence = false,
            persistencePoint = persistencePoint
        )
        return try {
            val text = synchronized(lock) { source.readText() }
            val parsed = parseSessionsJson(text)
            val recovered = GenerationInterruptionPolicy.interruptSessions(parsed.first)
            val recoveredInterruptedMessage = recovered != parsed.first
            val shouldMigrateLegacyCache = source == legacyCacheFile && recovered.isNotEmpty()
            ChatStoreLoadResult(
                sessions = recovered,
                activeSessionId = parsed.second,
                requiresPersistence = recoveredInterruptedMessage || shouldMigrateLegacyCache,
                persistencePoint = persistencePoint
            )
        } catch (e: Exception) {
            Log.w("FRIDAY", "STORE: failed to load chats: ${e.javaClass.simpleName}")
            ChatStoreLoadResult(
                sessions = emptyList(),
                activeSessionId = null,
                requiresPersistence = false,
                persistencePoint = persistencePoint
            )
        }
    }

    fun save(sessions: List<ChatSession>, activeSessionId: String): Boolean = synchronized(lock) {
        try {
            val obj = toJson(sessions, activeSessionId)
            tmpFile.writeText(obj.toString())
            if (!replaceAtomically(tmpFile, file)) {
                runCatching { tmpFile.delete() }
                false
            } else {
                true
            }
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
            val parsed = parseSessionsJson(json)
            GenerationInterruptionPolicy.interruptSessions(parsed.first) to parsed.second
        } catch (e: Exception) {
            Log.w("FRIDAY", "STORE: failed to parse import: ${e.javaClass.simpleName}")
            emptyList<ChatSession>() to null
        }
    }

    fun clear(): Boolean = synchronized(lock) {
        deleteFiles(
            (listOf(file, legacyCacheFile) + temporaryFiles())
                .distinctBy { it.absolutePath }
        )
    }

    /**
     * Atomically replaces the live snapshot with an empty one before removing
     * legacy and temporary files. This leaves a durable cleared state without
     * introducing a separate tombstone store.
     */
    fun clearAndPersistEmptyState(): Boolean = synchronized(lock) {
        if (!save(emptyList(), "")) return false
        val cleanupSucceeded = deleteFiles(
            (listOf(legacyCacheFile) + temporaryFiles())
                .distinctBy { it.absolutePath }
        )
        if (!cleanupSucceeded) {
            runCatching {
                Log.w("FRIDAY", "STORE: durable clear succeeded but legacy cleanup failed")
            }
        }
        true
    }

    private fun deleteFiles(targets: List<File>): Boolean {
        var deletionFailed = false
        targets.forEach { target ->
            try {
                if (target.exists() && !target.delete()) {
                    deletionFailed = true
                }
            } catch (_: Exception) {
                deletionFailed = true
            }
        }
        val allTargetsAbsent = targets.all { target ->
            try {
                !target.exists()
            } catch (_: Exception) {
                deletionFailed = true
                false
            }
        }
        return !deletionFailed && allTargetsAbsent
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
                        .put("isStreaming", m.isStreaming)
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
                val isStreaming = m.optBoolean("isStreaming", false)
                val rawContent = m.optString("content", "")
                val content = if (isStreaming) rawContent else rawContent.trim()
                if (content.isBlank() && !isStreaming) continue
                val persistedContent = if (
                    isStreaming || content.endsWith(GenerationInterruptionPolicy.INTERRUPTED_NOTICE)
                ) {
                    content
                } else {
                    content.take(20000)
                }
                messages.add(
                    ChatMessage(
                        id = m.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                        role = role,
                        content = persistedContent,
                        isStreaming = isStreaming,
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

    private fun replaceAtomically(tmp: File, target: File): Boolean =
        fileReplacer.replace(tmp, target)

    private fun temporaryFiles(): List<File> {
        val listed = filesDirectory.listFiles { candidate ->
            candidate.name == LEGACY_TEMP_FILE_NAME || candidate.name.startsWith(TEMP_FILE_PREFIX)
        }?.toList().orEmpty()
        return (listed + tmpFile).distinctBy { it.absolutePath }
    }

    companion object {
        private const val CHAT_FILE_NAME = "friday_chats.json"
        private const val LEGACY_TEMP_FILE_NAME = "friday_chats.json.tmp"
        private const val TEMP_FILE_PREFIX = "friday_chats.json.tmp."

        private class SharedState {
            val lock = Any()
            val persistenceOrder = ChatPersistenceOrder()
            val persistenceCoordinator = ChatPersistenceCoordinator(persistenceOrder)
        }

        private val sharedStates = ConcurrentHashMap<String, SharedState>()

        private fun sharedStateFor(file: File): SharedState {
            val key = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }
            return sharedStates.computeIfAbsent(key) { SharedState() }
        }
    }
}
