package com.titaniumai.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.titaniumai.app.ai.JsonSafe
import kotlinx.serialization.encodeToString

class ChatDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        ChatDatabaseSchema.createAllTables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        ChatDatabaseSchema.migrate(db, oldVersion)
    }

    fun listSessions(): List<ChatSession> {
        val result = mutableListOf<ChatSession>()
        readableDatabase.rawQuery(
            "SELECT id, title, updated_at, is_pinned FROM sessions ORDER BY is_pinned DESC, updated_at DESC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    ChatSession(
                        id = cursor.getString(0),
                        title = cursor.getString(1),
                        updatedAt = cursor.getLong(2),
                        isPinned = cursor.getInt(3) == 1
                    )
                )
            }
        }
        return result
    }

    fun searchSessionIdsByContent(rawQuery: String): Set<String> {
        val clean = rawQuery.trim()
        if (clean.isEmpty()) return emptySet()
        val ftsTokens = clean.split(Regex("\\s+"))
            .map { it.replace(Regex("[^\\p{L}\\p{N}_-]"), "") }
            .filter { it.isNotBlank() }
        val result = mutableSetOf<String>()
        if (ftsTokens.isNotEmpty()) {
            val matchExpr = ftsTokens.joinToString(" AND ") { "\"$it\"*" }
            runCatching {
                readableDatabase.rawQuery(
                    "SELECT DISTINCT session_id FROM messages_fts WHERE messages_fts MATCH ?",
                    arrayOf(matchExpr)
                ).use { c ->
                    while (c.moveToNext()) result.add(c.getString(0))
                }
            }
        }
        if (result.isEmpty()) {
            readableDatabase.rawQuery(
                "SELECT DISTINCT session_id FROM messages WHERE content LIKE ? COLLATE NOCASE",
                arrayOf("%$clean%")
            ).use { c ->
                while (c.moveToNext()) result.add(c.getString(0))
            }
        }
        return result
    }

    fun upsertSession(session: ChatSession) {
        val values = ContentValues().apply {
            put("id", session.id)
            put("title", session.title)
            put("updated_at", session.updatedAt)
            put("is_pinned", if (session.isPinned) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("sessions", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteSession(sessionId: String) {
        val paths = listMessages(sessionId).flatMap { it.attachments }.map { it.filePath }
        AttachmentProcessor.deleteFiles(paths)
        writableDatabase.delete("messages", "session_id = ?", arrayOf(sessionId))
        runCatching { writableDatabase.delete("messages_fts", "session_id = ?", arrayOf(sessionId)) }
        writableDatabase.delete("sessions", "id = ?", arrayOf(sessionId))
    }

    fun clearAllChats() {
        val allSessions = listSessions()
        val paths = allSessions.flatMap { listMessages(it.id) }.flatMap { it.attachments }.map { it.filePath }
        AttachmentProcessor.deleteFiles(paths)
        writableDatabase.delete("messages", null, null)
        runCatching { writableDatabase.delete("messages_fts", null, null) }
        writableDatabase.delete("sessions", null, null)
    }

    fun listMessages(sessionId: String): List<ChatMessage> {
        val result = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            """
            SELECT id, session_id, role, content, thinking, search_trace,
                   thinking_seconds, search_sources, attachments, attachment_paths,
                   model_name, created_at, is_error, is_interrupted, error_message,
                   input_tokens, output_tokens, context_optimized
            FROM messages WHERE session_id = ? ORDER BY created_at ASC
            """.trimIndent(),
            arrayOf(sessionId)
        ).use { c ->
            while (c.moveToNext()) {
                val rawNames = c.getString(8)
                val storedList = decodeStoredAttachments(c.getString(9))
                result.add(
                    ChatMessage(
                        id = c.getString(0),
                        sessionId = c.getString(1),
                        role = runCatching { MessageRole.valueOf(c.getString(2)) }.getOrDefault(MessageRole.ASSISTANT),
                        content = c.getString(3),
                        thinking = c.getString(4),
                        searchTrace = c.getString(5),
                        thinkingSeconds = c.getInt(6),
                        searchSourceCount = c.getInt(7),
                        attachmentNames = if (rawNames.isBlank()) storedList.map { it.name } else rawNames.split("||"),
                        attachments = storedList,
                        modelName = c.getString(10),
                        createdAt = c.getLong(11),
                        isError = c.getInt(12) == 1,
                        isInterrupted = c.getInt(13) == 1,
                        errorMessage = c.getString(14),
                        inputTokens = c.getInt(15),
                        outputTokens = c.getInt(16),
                        contextOptimized = c.getInt(17) == 1
                    )
                )
            }
        }
        return result
    }

    fun upsertMessage(msg: ChatMessage) {
        val values = ContentValues().apply {
            put("id", msg.id)
            put("session_id", msg.sessionId)
            put("role", msg.role.name)
            put("content", msg.content)
            put("thinking", msg.thinking)
            put("search_trace", msg.searchTrace)
            put("thinking_seconds", msg.thinkingSeconds)
            put("search_sources", msg.searchSourceCount)
            put("attachments", msg.attachmentNames.joinToString("||"))
            put("attachment_paths", encodeStoredAttachments(msg.attachments))
            put("model_name", msg.modelName)
            put("created_at", msg.createdAt)
            put("is_error", if (msg.isError) 1 else 0)
            put("is_interrupted", if (msg.isInterrupted) 1 else 0)
            put("error_message", msg.errorMessage)
            put("input_tokens", msg.inputTokens)
            put("output_tokens", msg.outputTokens)
            put("context_optimized", if (msg.contextOptimized) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("messages", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        syncFtsRow(msg.id, msg.sessionId, msg.content)
    }

    fun deleteMessage(messageId: String) {
        writableDatabase.delete("messages", "id = ?", arrayOf(messageId))
        runCatching { writableDatabase.delete("messages_fts", "message_id = ?", arrayOf(messageId)) }
    }

    fun deleteMessagesFrom(sessionId: String, fromCreatedAt: Long) {
        writableDatabase.delete(
            "messages",
            "session_id = ? AND created_at >= ?",
            arrayOf(sessionId, fromCreatedAt.toString())
        )
        runCatching {
            writableDatabase.execSQL(
                "DELETE FROM messages_fts WHERE session_id = ? AND message_id NOT IN (SELECT id FROM messages WHERE session_id = ?)",
                arrayOf(sessionId, sessionId)
            )
        }
    }

    private fun syncFtsRow(messageId: String, sessionId: String, content: String) {
        runCatching {
            writableDatabase.delete("messages_fts", "message_id = ?", arrayOf(messageId))
            val fts = ContentValues().apply {
                put("message_id", messageId)
                put("session_id", sessionId)
                put("content", content)
            }
            writableDatabase.insert("messages_fts", null, fts)
        }
    }

    fun listMcpServers(): List<McpServerConfig> {
        val list = mutableListOf<McpServerConfig>()
        readableDatabase.rawQuery("SELECT id, name, endpoint_url, enabled, tool_count FROM mcp_servers", null).use { c ->
            while (c.moveToNext()) {
                list.add(McpServerConfig(c.getString(0), c.getString(1), c.getString(2), c.getInt(3) == 1, c.getInt(4)))
            }
        }
        return list
    }

    fun upsertMcpServer(server: McpServerConfig) {
        val values = ContentValues().apply {
            put("id", server.id)
            put("name", server.name)
            put("endpoint_url", server.endpointUrl)
            put("enabled", if (server.enabled) 1 else 0)
            put("tool_count", server.discoveredToolCount)
        }
        writableDatabase.insertWithOnConflict("mcp_servers", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteMcpServer(id: String) {
        writableDatabase.delete("mcp_servers", "id = ?", arrayOf(id))
    }

    fun listSkills(): List<SkillItem> {
        val list = mutableListOf<SkillItem>()
        readableDatabase.rawQuery("SELECT id, name, instruction, enabled FROM skills", null).use { c ->
            while (c.moveToNext()) {
                list.add(SkillItem(c.getString(0), c.getString(1), c.getString(2), c.getInt(3) == 1))
            }
        }
        return list
    }

    fun upsertSkill(skill: SkillItem) {
        val values = ContentValues().apply {
            put("id", skill.id)
            put("name", skill.name)
            put("instruction", skill.instruction)
            put("enabled", if (skill.enabled) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("skills", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteSkill(id: String) {
        writableDatabase.delete("skills", "id = ?", arrayOf(id))
    }

    fun listCustomModels(): List<ModelSpec> {
        val list = mutableListOf<ModelSpec>()
        readableDatabase.rawQuery(
            "SELECT id, display_name, provider, supports_reasoning, supports_vision, context_window FROM custom_models",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val prov = runCatching { ProviderId.valueOf(c.getString(2)) }.getOrDefault(ProviderId.CUSTOM)
                list.add(
                    ModelSpec(
                        id = c.getString(0),
                        displayName = c.getString(1),
                        provider = prov,
                        supportsReasoning = c.getInt(3) == 1,
                        supportsVision = c.getInt(4) == 1,
                        isCustom = true,
                        contextWindow = c.getInt(5).takeIf { it > 0 } ?: 128_000
                    )
                )
            }
        }
        return list
    }

    fun upsertCustomModel(model: ModelSpec) {
        val values = ContentValues().apply {
            put("id", model.id)
            put("display_name", model.displayName)
            put("provider", model.provider.name)
            put("supports_reasoning", if (model.supportsReasoning) 1 else 0)
            put("supports_vision", if (model.supportsVision) 1 else 0)
            put("context_window", model.contextWindow)
        }
        writableDatabase.insertWithOnConflict("custom_models", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteCustomModel(id: String) {
        writableDatabase.delete("custom_models", "id = ?", arrayOf(id))
    }

    private fun encodeStoredAttachments(list: List<StoredAttachment>): String =
        if (list.isEmpty()) "" else runCatching { JsonSafe.json.encodeToString(list) }.getOrDefault("")

    private fun decodeStoredAttachments(raw: String): List<StoredAttachment> =
        if (raw.isBlank()) emptyList()
        else runCatching { JsonSafe.json.decodeFromString<List<StoredAttachment>>(raw) }.getOrDefault(emptyList())

    companion object {
        private const val DB_NAME = "titanium_ai.db"
        private const val DB_VERSION = 3
    }
}
