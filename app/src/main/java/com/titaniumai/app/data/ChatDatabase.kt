package com.titaniumai.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class ChatDatabase(
    context: Context,
    dbName: String = DB_NAME
) : SQLiteOpenHelper(context, dbName, null, DB_VERSION), ChatStore {

    override fun onCreate(db: SQLiteDatabase) {
        ChatDatabaseSchema.createAllTables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        ChatDatabaseSchema.migrate(db, oldVersion)
    }

    override fun listSessions(): List<ChatSession> {
        val result = mutableListOf<ChatSession>()
        readableDatabase.rawQuery(
            """
            SELECT id, title, updated_at, is_pinned, project_id, summary_text, summary_cutoff_created_at
            FROM sessions
            ORDER BY is_pinned DESC, updated_at DESC
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(ChatDatabaseMappers.sessionFromCursor(cursor))
            }
        }
        return result
    }

    override fun searchSessionIdsByContent(rawQuery: String): Set<String> {
        val clean = rawQuery.trim()
        if (clean.isEmpty()) return emptySet()
        val ftsTokens = clean.split(Regex("\\s+"))
            .map { it.replace(Regex("[^\\p{L}\\p{N}_]"), "").lowercase() }
            .filter { it.isNotBlank() }
        val result = mutableSetOf<String>()
        if (ftsTokens.isNotEmpty()) {
            val matchExpr = ftsTokens.joinToString(" AND ") { "$it*" }
            runCatching {
                readableDatabase.rawQuery(
                    "SELECT DISTINCT session_id FROM messages_fts WHERE messages_fts MATCH ?",
                    arrayOf(matchExpr)
                ).use { c ->
                    while (c.moveToNext()) result.add(c.getString(0))
                }
            }.getOrNull()
        }
        if (result.isEmpty()) {
            val like = "%$clean%"
            readableDatabase.rawQuery(
                "SELECT DISTINCT session_id FROM messages WHERE content LIKE ? COLLATE NOCASE",
                arrayOf(like)
            ).use { c ->
                while (c.moveToNext()) result.add(c.getString(0))
            }
        }
        return result
    }

    override fun upsertSession(session: ChatSession) {
        upsertSessionInternal(writableDatabase, session)
    }

    override fun deleteSession(sessionId: String) {
        val candidatePaths = listMessages(sessionId)
            .flatMap { it.attachments }
            .map { it.filePath }
            .filter { it.isNotBlank() }
            .distinct()
        inTransaction { db ->
            db.delete("messages", "session_id = ?", arrayOf(sessionId))
            runCatching { db.delete("messages_fts", "session_id = ?", arrayOf(sessionId)) }.getOrNull()
            db.delete("sessions", "id = ?", arrayOf(sessionId))
        }
        deleteUnreferencedAttachments(candidatePaths)
    }

    override fun clearAllChats() {
        val candidatePaths = listSessions()
            .flatMap { listMessages(it.id) }
            .flatMap { it.attachments }
            .map { it.filePath }
            .filter { it.isNotBlank() }
            .distinct()
        inTransaction { db ->
            db.delete("messages", null, null)
            runCatching { db.delete("messages_fts", null, null) }.getOrNull()
            db.delete("sessions", null, null)
        }
        deleteUnreferencedAttachments(candidatePaths)
    }

    override fun listMessages(sessionId: String): List<ChatMessage> {
        val result = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            """
            SELECT id, session_id, role, content, thinking, search_trace,
                   thinking_seconds, search_sources, attachments, attachment_paths,
                   model_name, created_at, is_error, is_interrupted, is_truncated,
                   error_message, input_tokens, output_tokens, context_optimized,
                   context_dropped_count, cached_input_tokens, thinking_forced,
                   trace_steps_json
            FROM messages WHERE session_id = ? ORDER BY created_at ASC
            """.trimIndent(),
            arrayOf(sessionId)
        ).use { c ->
            while (c.moveToNext()) result.add(ChatDatabaseMappers.messageFromCursor(c))
        }
        return result
    }

    override fun upsertMessage(msg: ChatMessage) = upsertMessageInternal(writableDatabase, msg)

    override fun deleteMessage(messageId: String) {
        val candidatePaths = mutableListOf<String>()
        readableDatabase.rawQuery(
            "SELECT attachment_paths FROM messages WHERE id = ? AND attachment_paths != ''",
            arrayOf(messageId)
        ).use { c ->
            while (c.moveToNext()) {
                ChatDatabaseMappers.decodeStoredAttachments(c.getString(0)).forEach { att ->
                    if (att.filePath.isNotBlank()) candidatePaths.add(att.filePath)
                }
            }
        }
        writableDatabase.delete("messages", "id = ?", arrayOf(messageId))
        runCatching { writableDatabase.delete("messages_fts", "message_id = ?", arrayOf(messageId)) }.getOrNull()
        deleteUnreferencedAttachments(candidatePaths)
    }

    override fun deleteMessagesFrom(sessionId: String, fromCreatedAt: Long) {
        deleteMessagesFromInternal(writableDatabase, sessionId, fromCreatedAt)
    }

    override fun saveTurnStart(session: ChatSession?, userMessage: ChatMessage) = inTransaction { db ->
        if (session != null) upsertSessionInternal(db, session)
        upsertMessageInternal(db, userMessage)
    }

    override fun replaceMessagesFrom(
        sessionId: String,
        fromCreatedAt: Long,
        newUserMessage: ChatMessage,
        updatedSession: ChatSession?
    ) = inTransaction { db ->
        deleteMessagesFromInternal(db, sessionId, fromCreatedAt)
        upsertMessageInternal(db, newUserMessage)
        if (updatedSession != null) upsertSessionInternal(db, updatedSession)
    }

    override fun allReferencedAttachmentPaths(): Set<String> {
        val paths = mutableSetOf<String>()
        readableDatabase.rawQuery("SELECT attachment_paths FROM messages WHERE attachment_paths != ''", null).use { c ->
            while (c.moveToNext()) {
                ChatDatabaseMappers.decodeStoredAttachments(c.getString(0)).forEach { att ->
                    if (att.filePath.isNotBlank()) paths.add(att.filePath)
                }
            }
        }
        return paths
    }

    override fun listMcpServers(): List<McpServerConfig> {
        val list = mutableListOf<McpServerConfig>()
        readableDatabase.rawQuery(
            "SELECT id, name, endpoint_url, enabled, tool_count, trust_mode FROM mcp_servers",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val trust = runCatching { McpTrustMode.valueOf(c.getString(5)) }.getOrDefault(McpTrustMode.ASK_ALWAYS)
                list.add(McpServerConfig(c.getString(0), c.getString(1), c.getString(2), c.getInt(3) == 1, c.getInt(4), trust))
            }
        }
        return list
    }

    override fun upsertMcpServer(server: McpServerConfig) {
        val values = ContentValues().apply {
            put("id", server.id)
            put("name", server.name)
            put("endpoint_url", server.endpointUrl)
            put("enabled", if (server.enabled) 1 else 0)
            put("tool_count", server.discoveredToolCount)
            put("trust_mode", server.trustMode.name)
        }
        writableDatabase.insertWithOnConflict("mcp_servers", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    override fun deleteMcpServer(id: String) {
        writableDatabase.delete("mcp_servers", "id = ?", arrayOf(id))
    }

    override fun listSkills(): List<SkillItem> {
        val list = mutableListOf<SkillItem>()
        readableDatabase.rawQuery("SELECT id, name, instruction, enabled FROM skills", null).use { c ->
            while (c.moveToNext()) {
                list.add(SkillItem(c.getString(0), c.getString(1), c.getString(2), c.getInt(3) == 1))
            }
        }
        return list
    }

    override fun upsertSkill(skill: SkillItem) {
        val values = ContentValues().apply {
            put("id", skill.id)
            put("name", skill.name)
            put("instruction", skill.instruction)
            put("enabled", if (skill.enabled) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("skills", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    override fun deleteSkill(id: String) {
        writableDatabase.delete("skills", "id = ?", arrayOf(id))
    }

    override fun listCustomModels(): List<ModelSpec> {
        val list = mutableListOf<ModelSpec>()
        readableDatabase.rawQuery(
            "SELECT provider, model_id, display_name, supports_reasoning, supports_vision, context_window, reasoning_mode, category FROM custom_models",
            null
        ).use { c ->
            while (c.moveToNext()) list.add(ChatDatabaseMappers.customModelFromCursor(c))
        }
        return list
    }

    override fun upsertCustomModel(model: ModelSpec) {
        writableDatabase.insertWithOnConflict(
            "custom_models",
            null,
            ChatDatabaseMappers.customModelToValues(model),
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    override fun deleteCustomModel(provider: ProviderId, modelId: String) {
        writableDatabase.delete(
            "custom_models",
            "provider = ? AND model_id = ?",
            arrayOf(provider.name, modelId)
        )
    }

    private fun deleteUnreferencedAttachments(candidatePaths: List<String>) {
        if (candidatePaths.isEmpty()) return
        val stillReferenced = allReferencedAttachmentPaths()
        val removable = candidatePaths.filterNot { it in stillReferenced }
        if (removable.isNotEmpty()) {
            AttachmentProcessor.deleteFiles(removable)
        }
    }

    private fun inTransaction(block: (SQLiteDatabase) -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            block(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun upsertSessionInternal(db: SQLiteDatabase, session: ChatSession) {
        db.insertWithOnConflict("sessions", null, ChatDatabaseMappers.sessionToValues(session), SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun upsertMessageInternal(db: SQLiteDatabase, msg: ChatMessage) {
        db.insertWithOnConflict("messages", null, ChatDatabaseMappers.messageToValues(msg), SQLiteDatabase.CONFLICT_REPLACE)
        syncFtsRow(db, msg.id, msg.sessionId, msg.content)
    }

    private fun deleteMessagesFromInternal(db: SQLiteDatabase, sessionId: String, fromCreatedAt: Long) {
        db.delete("messages", "session_id = ? AND created_at >= ?", arrayOf(sessionId, fromCreatedAt.toString()))
        runCatching {
            db.execSQL(
                "DELETE FROM messages_fts WHERE session_id = ? AND message_id NOT IN (SELECT id FROM messages WHERE session_id = ?)",
                arrayOf(sessionId, sessionId)
            )
        }.getOrNull()
    }

    private fun syncFtsRow(db: SQLiteDatabase, messageId: String, sessionId: String, content: String) {
        runCatching {
            db.delete("messages_fts", "message_id = ?", arrayOf(messageId))
            val fts = ContentValues().apply {
                put("message_id", messageId)
                put("session_id", sessionId)
                put("content", content)
            }
            db.insert("messages_fts", null, fts)
        }.getOrNull()
    }

    companion object {
        private const val DB_NAME = "titanium_ai.db"
        const val DB_VERSION = 9
    }
}
