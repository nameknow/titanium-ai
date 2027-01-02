package com.titaniumai.app.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase

internal object ChatDatabaseSchema {
    fun createAllTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE sessions (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                updated_at INTEGER NOT NULL,
                is_pinned INTEGER NOT NULL DEFAULT 0,
                project_id TEXT,
                summary_text TEXT NOT NULL DEFAULT '',
                summary_cutoff_created_at INTEGER NOT NULL DEFAULT 0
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
                attachment_paths TEXT NOT NULL DEFAULT '',
                model_name TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                is_error INTEGER NOT NULL DEFAULT 0,
                is_interrupted INTEGER NOT NULL DEFAULT 0,
                is_truncated INTEGER NOT NULL DEFAULT 0,
                error_message TEXT NOT NULL DEFAULT '',
                input_tokens INTEGER NOT NULL DEFAULT 0,
                output_tokens INTEGER NOT NULL DEFAULT 0,
                context_optimized INTEGER NOT NULL DEFAULT 0,
                context_dropped_count INTEGER NOT NULL DEFAULT 0,
                cached_input_tokens INTEGER NOT NULL DEFAULT 0,
                thinking_forced INTEGER NOT NULL DEFAULT 0,
                trace_steps_json TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE mcp_servers (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                endpoint_url TEXT NOT NULL,
                enabled INTEGER NOT NULL DEFAULT 1,
                tool_count INTEGER NOT NULL DEFAULT 0,
                trust_mode TEXT NOT NULL DEFAULT 'ASK_ALWAYS'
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
                provider TEXT NOT NULL,
                model_id TEXT NOT NULL,
                display_name TEXT NOT NULL,
                supports_reasoning INTEGER NOT NULL DEFAULT 1,
                supports_vision INTEGER NOT NULL DEFAULT 1,
                context_window INTEGER NOT NULL DEFAULT 128000,
                reasoning_mode TEXT NOT NULL DEFAULT '',
                category TEXT NOT NULL DEFAULT 'CHAT',
                PRIMARY KEY (provider, model_id)
            )
            """.trimIndent()
        )
        createV3IndexesAndFts(db)
        createV9ProjectAndMemoryTables(db)
        seedDefaultSkills(db)
    }

    fun migrate(db: SQLiteDatabase, oldVersion: Int) {
        if (oldVersion < 2) {
            seedDefaultSkills(db)
        }
        if (oldVersion < 3) {
            addColumnIfMissing(db, "messages", "attachment_paths", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, "messages", "is_interrupted", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, "messages", "error_message", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, "messages", "input_tokens", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, "messages", "output_tokens", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, "messages", "context_optimized", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, "mcp_servers", "tool_count", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, "custom_models", "context_window", "INTEGER NOT NULL DEFAULT 128000")
            createV3IndexesAndFts(db)
            rebuildFtsIndex(db)
        }
        if (oldVersion < 4) {
            addColumnIfMissing(db, "messages", "is_truncated", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, "messages", "context_dropped_count", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, "mcp_servers", "trust_mode", "TEXT NOT NULL DEFAULT 'ASK_ALWAYS'")
            migrateCustomModelsToCompositeKey(db)
            createV3IndexesAndFts(db)
            rebuildFtsIndex(db)
        }
        if (oldVersion < 5) {
            addColumnIfMissing(db, "messages", "cached_input_tokens", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, "messages", "thinking_forced", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, "custom_models", "reasoning_mode", "TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 6) {
            addColumnIfMissing(db, "messages", "trace_steps_json", "TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 8) {
            addColumnIfMissing(db, "custom_models", "category", "TEXT NOT NULL DEFAULT 'CHAT'")
            db.execSQL("DROP TABLE IF EXISTS councils")
        }
        if (oldVersion < 9) {
            addColumnIfMissing(db, "sessions", "project_id", "TEXT")
            addColumnIfMissing(db, "sessions", "summary_text", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, "sessions", "summary_cutoff_created_at", "INTEGER NOT NULL DEFAULT 0")
            createV9ProjectAndMemoryTables(db)
        }
    }

    private fun createV9ProjectAndMemoryTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS projects (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                description TEXT NOT NULL DEFAULT '',
                instruction TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS project_notes (
                id TEXT PRIMARY KEY,
                project_id TEXT NOT NULL,
                title TEXT NOT NULL,
                content TEXT NOT NULL,
                enabled INTEGER NOT NULL DEFAULT 1,
                sort_order INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS memories (
                id TEXT PRIMARY KEY,
                category TEXT NOT NULL,
                content TEXT NOT NULL,
                enabled INTEGER NOT NULL DEFAULT 1,
                source_session_id TEXT,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_project_notes_project ON project_notes(project_id, sort_order)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_sessions_project ON sessions(project_id, updated_at)")
    }


    private fun migrateCustomModelsToCompositeKey(db: SQLiteDatabase) {
        if (hasColumn(db, "custom_models", "model_id")) return
        db.execSQL(
            """
            CREATE TABLE custom_models_v4 (
                provider TEXT NOT NULL,
                model_id TEXT NOT NULL,
                display_name TEXT NOT NULL,
                supports_reasoning INTEGER NOT NULL DEFAULT 1,
                supports_vision INTEGER NOT NULL DEFAULT 1,
                context_window INTEGER NOT NULL DEFAULT 128000,
                PRIMARY KEY (provider, model_id)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT OR REPLACE INTO custom_models_v4 (
                provider, model_id, display_name, supports_reasoning, supports_vision, context_window
            )
            SELECT provider, id, display_name, supports_reasoning, supports_vision, context_window
            FROM custom_models
            """.trimIndent()
        )
        db.execSQL("DROP TABLE custom_models")
        db.execSQL("ALTER TABLE custom_models_v4 RENAME TO custom_models")
    }

    private fun createV3IndexesAndFts(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_messages_session ON messages(session_id, created_at)")
        val fts5Created = runCatching {
            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS messages_fts USING fts5(
                    message_id UNINDEXED,
                    session_id UNINDEXED,
                    content
                )
                """.trimIndent()
            )
        }.isSuccess
        if (!fts5Created) {
            runCatching {
                db.execSQL(
                    """
                    CREATE VIRTUAL TABLE IF NOT EXISTS messages_fts USING fts4(
                        message_id,
                        session_id,
                        content,
                        notindexed=message_id,
                        notindexed=session_id
                    )
                    """.trimIndent()
                )
            }.getOrNull()
        }
    }

    private fun rebuildFtsIndex(db: SQLiteDatabase) {
        runCatching {
            db.execSQL("DELETE FROM messages_fts")
            db.execSQL(
                "INSERT INTO messages_fts(message_id, session_id, content) SELECT id, session_id, content FROM messages"
            )
        }.getOrNull()
    }

    private fun hasColumn(db: SQLiteDatabase, table: String, column: String): Boolean =
        db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            var found = false
            while (c.moveToNext()) {
                if (c.getString(1).equals(column, ignoreCase = true)) {
                    found = true
                    break
                }
            }
            found
        }

    private fun addColumnIfMissing(db: SQLiteDatabase, table: String, column: String, definition: String) {
        if (!hasColumn(db, table, column)) {
            db.execSQL("ALTER TABLE $table ADD COLUMN $column $definition")
        }
    }

    private fun seedDefaultSkills(db: SQLiteDatabase) {
        DefaultSkillsCatalog.presets.forEach { skill ->
            val values = ContentValues().apply {
                put("id", skill.id)
                put("name", skill.name)
                put("instruction", skill.instruction)
                put("enabled", if (skill.enabled) 1 else 0)
            }
            db.insertWithOnConflict("skills", null, values, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }
}
