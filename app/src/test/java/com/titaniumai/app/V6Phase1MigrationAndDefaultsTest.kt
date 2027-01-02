package com.titaniumai.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.titaniumai.app.ai.WebSearchOptions
import com.titaniumai.app.ai.prompt.StaticPromptBuilder
import com.titaniumai.app.data.AppSettings
import com.titaniumai.app.data.ChatDatabase
import com.titaniumai.app.data.ChatSession
import com.titaniumai.app.data.MemoryCategory
import com.titaniumai.app.data.MemoryItem
import com.titaniumai.app.data.MemoryRepository
import com.titaniumai.app.data.ProjectItem
import com.titaniumai.app.data.ProjectNote
import com.titaniumai.app.data.ProjectRepository
import com.titaniumai.app.data.ReasoningEffort
import com.titaniumai.app.data.WebSearchMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V6Phase1MigrationAndDefaultsTest {

    private class LegacyV7Helper(context: Context, name: String) : SQLiteOpenHelper(context, name, null, 7) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE sessions (id TEXT PRIMARY KEY, title TEXT NOT NULL, updated_at INTEGER NOT NULL, is_pinned INTEGER NOT NULL DEFAULT 0)")
            db.execSQL(
                "CREATE TABLE messages (id TEXT PRIMARY KEY, session_id TEXT NOT NULL, role TEXT NOT NULL, content TEXT NOT NULL, " +
                    "thinking TEXT NOT NULL DEFAULT '', search_trace TEXT NOT NULL DEFAULT '', thinking_seconds INTEGER NOT NULL DEFAULT 0, " +
                    "search_sources INTEGER NOT NULL DEFAULT 0, attachments TEXT NOT NULL DEFAULT '', attachment_paths TEXT NOT NULL DEFAULT '', " +
                    "model_name TEXT NOT NULL DEFAULT '', created_at INTEGER NOT NULL, is_error INTEGER NOT NULL DEFAULT 0, " +
                    "is_interrupted INTEGER NOT NULL DEFAULT 0, is_truncated INTEGER NOT NULL DEFAULT 0, error_message TEXT NOT NULL DEFAULT '', " +
                    "input_tokens INTEGER NOT NULL DEFAULT 0, output_tokens INTEGER NOT NULL DEFAULT 0, context_optimized INTEGER NOT NULL DEFAULT 0, " +
                    "context_dropped_count INTEGER NOT NULL DEFAULT 0, cached_input_tokens INTEGER NOT NULL DEFAULT 0, " +
                    "thinking_forced INTEGER NOT NULL DEFAULT 0, trace_steps_json TEXT NOT NULL DEFAULT '')"
            )
            db.execSQL("CREATE TABLE mcp_servers (id TEXT PRIMARY KEY, name TEXT NOT NULL, endpoint_url TEXT NOT NULL, enabled INTEGER NOT NULL DEFAULT 1, tool_count INTEGER NOT NULL DEFAULT 0, trust_mode TEXT NOT NULL DEFAULT 'ASK_ALWAYS')")
            db.execSQL("CREATE TABLE skills (id TEXT PRIMARY KEY, name TEXT NOT NULL, instruction TEXT NOT NULL, enabled INTEGER NOT NULL DEFAULT 1)")
            db.execSQL("CREATE TABLE custom_models (provider TEXT NOT NULL, model_id TEXT NOT NULL, display_name TEXT NOT NULL, supports_reasoning INTEGER NOT NULL DEFAULT 1, supports_vision INTEGER NOT NULL DEFAULT 1, context_window INTEGER NOT NULL DEFAULT 128000, reasoning_mode TEXT NOT NULL DEFAULT '', PRIMARY KEY (provider, model_id))")
            db.execSQL("INSERT INTO sessions(id, title, updated_at, is_pinned) VALUES('s7', 'V7 Mimari Sohbeti', 7000, 1)")
            db.execSQL("INSERT INTO messages(id, session_id, role, content, created_at) VALUES('m7', 's7', 'USER', 'Kayıpsız geçiş testi', 7001)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    @Test
    fun defaultSettingsEnablePassiveDeepWebSearchAndEffortOff() {
        val defaults = AppSettings()
        assertTrue(defaults.webSearchEnabled)
        assertEquals(WebSearchMode.DEEP, defaults.webSearchMode)
        assertEquals(WebSearchMode.DEEP, defaults.effectiveWebSearchMode)
        assertEquals(ReasoningEffort.OFF, defaults.reasoningEffort)
    }

    @Test
    fun staticPromptAndWebSearchToolEnforcePassiveWebPermissionGuidance() {
        val prompt = StaticPromptBuilder.build("Temel sistem.")
        assertTrue(prompt.contains("pasif bir izindir", ignoreCase = true))
        assertTrue(prompt.contains("sıfır arama", ignoreCase = true))
        assertTrue(WebSearchOptions.TOOL_DESCRIPTION.contains("PASİF İZİN"))
    }

    @Test
    fun migratesV7ToV9LosslesslyAndSupportsProjectAndMemoryRepositories() {
        val ctx = RuntimeEnvironment.getApplication()
        val dbName = "migration_v7_v9_test.db"
        ctx.deleteDatabase(dbName)
        LegacyV7Helper(ctx, dbName).use { it.writableDatabase }

        ChatDatabase(ctx, dbName).use { db ->
            val existingSessions = db.listSessions()
            assertEquals(1, existingSessions.size)
            assertEquals("V7 Mimari Sohbeti", existingSessions.single().title)
            assertNull(existingSessions.single().projectId)
            assertEquals("", existingSessions.single().summaryText)
            assertEquals(0L, existingSessions.single().summaryCutoffCreatedAt)
            assertEquals("Kayıpsız geçiş testi", db.listMessages("s7").single().content)

            val projectRepo = ProjectRepository(db)
            val memoryRepo = MemoryRepository(db)

            val project = ProjectItem(
                id = "p1",
                name = "Titanium v6",
                description = "Uzun oturum mimarisi",
                instruction = "Eleştirel ve öz konuş.",
                createdAt = 8000L,
                updatedAt = 8000L
            )
            projectRepo.upsertProject(project)
            assertEquals(1, projectRepo.listProjects().size)
            assertEquals("Titanium v6", projectRepo.getProject("p1")?.name)

            val note = ProjectNote(
                id = "n1",
                projectId = "p1",
                title = "Mimari Kısıt",
                content = "Tek Gradle modülü korunmalı.",
                enabled = true,
                sortOrder = 0,
                createdAt = 8010L,
                updatedAt = 8010L
            )
            projectRepo.upsertNote(note)
            assertEquals(1, projectRepo.listNotes("p1").size)
            assertEquals(mapOf("p1" to 1), projectRepo.countNotesByProject())

            // Bind session to project and store summary
            db.upsertSession(
                ChatSession(
                    id = "s7",
                    title = "V7 Mimari Sohbeti",
                    updatedAt = 8020L,
                    isPinned = true,
                    projectId = "p1",
                    summaryText = "Alınan karar: SQLite korunuyor.",
                    summaryCutoffCreatedAt = 7001L
                )
            )
            val updatedSession = db.listSessions().single()
            assertEquals("p1", updatedSession.projectId)
            assertEquals("Alınan karar: SQLite korunuyor.", updatedSession.summaryText)
            assertEquals(7001L, updatedSession.summaryCutoffCreatedAt)

            // Memory CRUD
            val mem = MemoryItem(
                id = "mem1",
                category = MemoryCategory.PRINCIPLES,
                content = "Cevaplarda gereksiz giriş yapma.",
                enabled = true,
                sourceSessionId = "s7",
                createdAt = 8030L,
                updatedAt = 8030L
            )
            memoryRepo.upsertMemory(mem)
            assertEquals(1, memoryRepo.listMemories().size)
            assertEquals(MemoryCategory.PRINCIPLES, memoryRepo.listEnabledMemories().single().category)

            // Deleting project clears notes and detaches sessions without deleting chats
            projectRepo.deleteProject("p1")
            assertTrue(projectRepo.listProjects().isEmpty())
            assertTrue(projectRepo.listNotes("p1").isEmpty())
            assertNull(db.listSessions().single().projectId)
            assertEquals("Kayıpsız geçiş testi", db.listMessages("s7").single().content)
        }
    }
}
