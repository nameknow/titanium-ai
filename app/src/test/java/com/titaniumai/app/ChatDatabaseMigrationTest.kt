package com.titaniumai.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.titaniumai.app.data.ChatDatabase
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.ChatSession
import com.titaniumai.app.data.McpServerConfig
import com.titaniumai.app.data.McpTrustMode
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatDatabaseMigrationTest {

    private class LegacyV2Helper(context: Context, name: String) : SQLiteOpenHelper(context, name, null, 2) {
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
            db.execSQL("INSERT INTO sessions(id, title, updated_at, is_pinned) VALUES('s-legacy', 'Eski Sohbet', 1000, 0)")
            db.execSQL(
                """
                INSERT INTO messages(id, session_id, role, content, created_at)
                VALUES('m-legacy', 's-legacy', 'USER', 'Kuantum şifreleme protokolü notları', 1001)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO mcp_servers(id, name, endpoint_url, enabled)
                VALUES('mcp-1', 'Docs', 'https://mcp.example.com/v1', 1)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO custom_models(id, display_name, provider, supports_reasoning, supports_vision)
                VALUES('openai/gpt-oss-120b', 'GPT-OSS OpenRouter', 'OPENROUTER', 1, 0)
                """.trimIndent()
            )
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    @Test
    fun migratesV2ToV4WithCompositeCustomModelsTrustModeAndFtsRebuild() {
        val ctx = RuntimeEnvironment.getApplication()
        val dbName = "migration_v2_v4_test.db"
        ctx.deleteDatabase(dbName)

        LegacyV2Helper(ctx, dbName).use { legacy ->
            legacy.writableDatabase
        }

        ChatDatabase(ctx, dbName).use { db ->
            // Composite key allows same model_id under two different providers
            db.upsertCustomModel(
                ModelSpec(
                    id = "openai/gpt-oss-120b",
                    displayName = "GPT-OSS Groq",
                    provider = ProviderId.GROQ,
                    supportsReasoning = true,
                    supportsVision = false,
                    isCustom = true,
                    contextWindow = 131_072
                )
            )
            val customModels = db.listCustomModels()
            assertEquals(2, customModels.size)
            assertTrue(customModels.any { it.uniqueKey == "OPENROUTER:openai/gpt-oss-120b" })
            assertTrue(customModels.any { it.uniqueKey == "GROQ:openai/gpt-oss-120b" })

            // Deleting one provider's model leaves the other intact
            db.deleteCustomModel(ProviderId.GROQ, "openai/gpt-oss-120b")
            val remaining = db.listCustomModels()
            assertEquals(1, remaining.size)
            assertEquals("OPENROUTER:openai/gpt-oss-120b", remaining.single().uniqueKey)

            // Migrated MCP server gets safe ASK_ALWAYS default and updates to TRUSTED cleanly
            val migratedServer = db.listMcpServers().single()
            assertEquals(McpTrustMode.ASK_ALWAYS, migratedServer.trustMode)
            db.upsertMcpServer(migratedServer.copy(trustMode = McpTrustMode.TRUSTED, discoveredToolCount = 5))
            val updatedServer = db.listMcpServers().single()
            assertEquals(McpTrustMode.TRUSTED, updatedServer.trustMode)
            assertEquals(5, updatedServer.discoveredToolCount)

            // FTS index rebuilt during v2 -> v3/v4 migration actually exists and finds legacy message content
            val ftsCount = db.readableDatabase.rawQuery("SELECT count(*) FROM messages_fts", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
            assertEquals(1, ftsCount)
            val foundSessions = db.searchSessionIdsByContent("kuantum protokol")
            assertEquals(setOf("s-legacy"), foundSessions)

            // New v4 message columns round-trip accurately
            val truncatedMsg = ChatMessage(
                id = "m-trunc",
                sessionId = "s-legacy",
                role = MessageRole.ASSISTANT,
                content = "Kesilmiş yanıt",
                createdAt = 2000L,
                isTruncated = true,
                contextOptimized = true,
                contextDroppedCount = 6
            )
            db.upsertMessage(truncatedMsg)
            val loaded = db.listMessages("s-legacy").first { it.id == "m-trunc" }
            assertTrue(loaded.isTruncated)
            assertTrue(loaded.contextOptimized)
            assertEquals(6, loaded.contextDroppedCount)
        }
    }

    @Test
    fun fts5SearchAndReplaceMessagesFromTransactionStayConsistent() {
        val ctx = RuntimeEnvironment.getApplication()
        val dbName = "fts_tx_test.db"
        ctx.deleteDatabase(dbName)

        ChatDatabase(ctx, dbName).use { db ->
            val s1 = ChatSession(id = "s1", title = "Mimari", updatedAt = 1000L)
            val s2 = ChatSession(id = "s2", title = "Tarif", updatedAt = 1100L)
            db.upsertSession(s1)
            db.upsertSession(s2)

            val m1 = ChatMessage(id = "m1", sessionId = "s1", role = MessageRole.USER, content = "Kotlin Coroutines iptal mekanizması", createdAt = 1000L)
            val m2 = ChatMessage(id = "m2", sessionId = "s1", role = MessageRole.ASSISTANT, content = "CancellationException asla yutulmamalıdır", createdAt = 1001L)
            val m3 = ChatMessage(id = "m3", sessionId = "s2", role = MessageRole.USER, content = "Mercimek çorbası tarifi", createdAt = 1100L)
            db.upsertMessage(m1)
            db.upsertMessage(m2)
            db.upsertMessage(m3)

            assertEquals(setOf("s1"), db.searchSessionIdsByContent("coroutines"))
            assertEquals(setOf("s1"), db.searchSessionIdsByContent("CancellationException"))
            assertEquals(setOf("s2"), db.searchSessionIdsByContent("mercimek"))

            // Atomic replaceMessagesFrom with identical createdAt must keep the newly inserted user message
            val replacement = ChatMessage(
                id = "m1-edited",
                sessionId = "s1",
                role = MessageRole.USER,
                content = "SQLite transaction bütünlüğü",
                createdAt = 1000L
            )
            db.replaceMessagesFrom(
                sessionId = "s1",
                fromCreatedAt = 1000L,
                newUserMessage = replacement,
                updatedSession = s1.copy(updatedAt = 2000L)
            )
            val afterReplace = db.listMessages("s1")
            assertEquals(1, afterReplace.size)
            assertEquals("m1-edited", afterReplace.single().id)
            assertEquals(setOf("s1"), db.searchSessionIdsByContent("transaction"))
            assertFalse(db.searchSessionIdsByContent("CancellationException").contains("s1"))

            // Adding an MCP server directly on fresh v4 schema preserves default trust mode
            db.upsertMcpServer(McpServerConfig(id = "s-new", name = "GitHub", endpointUrl = "https://example.com/mcp"))
            assertEquals(McpTrustMode.ASK_ALWAYS, db.listMcpServers().single().trustMode)
        }
    }
}
