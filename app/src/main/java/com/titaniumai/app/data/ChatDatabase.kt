package com.titaniumai.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class ChatDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE sessions (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                updated_at INTEGER NOT NULL,
                is_pinned INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE messages (
                id TEXT PRIMARY KEY,
                session_id TEXT NOT NULL,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                thinking TEXT NOT NULL DEFAULT '',
                search_trace TEXT NOT NULL DEFAULT '',
                thinking_seconds INTEGER NOT NULL DEFAULT 0,
                search_sources INTEGER NOT NULL DEFAULT 0,
                attachments TEXT NOT NULL DEFAULT '',
                model_name TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                is_error INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE mcp_servers (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                endpoint_url TEXT NOT NULL,
                enabled INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE skills (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                instruction TEXT NOT NULL,
                enabled INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE custom_models (
                id TEXT PRIMARY KEY,
                display_name TEXT NOT NULL,
                provider TEXT NOT NULL,
                supports_reasoning INTEGER NOT NULL DEFAULT 1,
                supports_vision INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )
        seedDefaultSkills(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private fun seedDefaultSkills(db: SQLiteDatabase) {
        val defaults = listOf(
            SkillItem("skill_concise", "Net ve Doğrudan", "Gereksiz giriş cümlesi kullanmadan doğrudan sonuca odaklan.", true),
            SkillItem("skill_code", "Temiz Kod", "Kod örneklerini eksiksiz, modern ve açıklayıcı yaz.", true)
        )
        defaults.forEach { skill ->
            val values = ContentValues().apply {
                put("id", skill.id)
                put("name", skill.name)
                put("instruction", skill.instruction)
                put("enabled", if (skill.enabled) 1 else 0)
            }
            db.insertWithOnConflict("skills", null, values, SQLiteDatabase.CONFLICT_IGNORE)
        }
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
        writableDatabase.delete("messages", "session_id = ?", arrayOf(sessionId))
        writableDatabase.delete("sessions", "id = ?", arrayOf(sessionId))
    }

    fun clearAllChats() {
        writableDatabase.delete("messages", null, null)
        writableDatabase.delete("sessions", null, null)
    }

    fun listMessages(sessionId: String): List<ChatMessage> {
        val result = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            """
            SELECT id, session_id, role, content, thinking, search_trace,
                   thinking_seconds, search_sources, attachments, model_name, created_at, is_error
            FROM messages WHERE session_id = ? ORDER BY created_at ASC
            """.trimIndent(),
            arrayOf(sessionId)
        ).use { c ->
            while (c.moveToNext()) {
                val rawAttachments = c.getString(8)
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
                        attachmentNames = if (rawAttachments.isBlank()) emptyList() else rawAttachments.split("||"),
                        modelName = c.getString(9),
                        createdAt = c.getLong(10),
                        isError = c.getInt(11) == 1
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
            put("model_name", msg.modelName)
            put("created_at", msg.createdAt)
            put("is_error", if (msg.isError) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("messages", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun listMcpServers(): List<McpServerConfig> {
        val list = mutableListOf<McpServerConfig>()
        readableDatabase.rawQuery("SELECT id, name, endpoint_url, enabled FROM mcp_servers", null).use { c ->
            while (c.moveToNext()) {
                list.add(McpServerConfig(c.getString(0), c.getString(1), c.getString(2), c.getInt(3) == 1))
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
            "SELECT id, display_name, provider, supports_reasoning, supports_vision FROM custom_models",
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
                        isCustom = true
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
        }
        writableDatabase.insertWithOnConflict("custom_models", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteCustomModel(id: String) {
        writableDatabase.delete("custom_models", "id = ?", arrayOf(id))
    }

    companion object {
        private const val DB_NAME = "titanium_ai.db"
        private const val DB_VERSION = 1
    }
}
