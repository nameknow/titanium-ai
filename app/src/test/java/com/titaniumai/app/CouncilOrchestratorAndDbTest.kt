package com.titaniumai.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.titaniumai.app.ai.AiError
import com.titaniumai.app.ai.AiGateway
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.McpJsonRpcClient
import com.titaniumai.app.ai.ProtocolStreamResult
import com.titaniumai.app.ai.StreamChunk
import com.titaniumai.app.ai.StreamOptions
import com.titaniumai.app.ai.TokenUsage
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolTurnRecord
import com.titaniumai.app.ai.WebSearcher
import com.titaniumai.app.data.AgentCouncil
import com.titaniumai.app.data.AppSettings
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.ChatDatabase
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.CouncilStrategy
import com.titaniumai.app.data.DefaultCatalog
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.ReasoningEffort
import com.titaniumai.app.data.SecretStore
import com.titaniumai.app.data.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CouncilOrchestratorAndDbTest {

    private class LegacyV6Helper(context: Context, name: String) : SQLiteOpenHelper(context, name, null, 6) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE sessions (id TEXT PRIMARY KEY, title TEXT NOT NULL, updated_at INTEGER NOT NULL, is_pinned INTEGER NOT NULL DEFAULT 0)")
            db.execSQL(
                "CREATE TABLE messages (id TEXT PRIMARY KEY, session_id TEXT NOT NULL, role TEXT NOT NULL, content TEXT NOT NULL, " +
                    "thinking TEXT NOT NULL DEFAULT '', search_trace TEXT NOT NULL DEFAULT '', thinking_seconds INTEGER NOT NULL DEFAULT 0, " +
                    "search_sources INTEGER NOT NULL DEFAULT 0, attachments TEXT NOT NULL DEFAULT '', attachment_paths TEXT NOT NULL DEFAULT '', " +
                    "model_name TEXT NOT NULL DEFAULT '', created_at INTEGER NOT NULL, is_error INTEGER NOT NULL DEFAULT 0, " +
                    "is_interrupted INTEGER NOT NULL DEFAULT 0, is_truncated INTEGER NOT NULL DEFAULT 0, error_message TEXT NOT NULL DEFAULT '', " +
                    "input_tokens INTEGER NOT NULL DEFAULT 0, output_tokens INTEGER NOT NULL DEFAULT 0, context_optimized INTEGER NOT NULL DEFAULT 0, " +
                    "context_dropped_count INTEGER NOT NULL DEFAULT 0, cached_input_tokens INTEGER NOT NULL DEFAULT 0, thinking_forced INTEGER NOT NULL DEFAULT 0, " +
                    "trace_steps_json TEXT NOT NULL DEFAULT '')"
            )
            db.execSQL("CREATE TABLE mcp_servers (id TEXT PRIMARY KEY, name TEXT NOT NULL, endpoint_url TEXT NOT NULL, enabled INTEGER NOT NULL DEFAULT 1, tool_count INTEGER NOT NULL DEFAULT 0, trust_mode TEXT NOT NULL DEFAULT 'ASK_ALWAYS')")
            db.execSQL("CREATE TABLE skills (id TEXT PRIMARY KEY, name TEXT NOT NULL, instruction TEXT NOT NULL, enabled INTEGER NOT NULL DEFAULT 1)")
            db.execSQL("CREATE TABLE custom_models (provider TEXT NOT NULL, model_id TEXT NOT NULL, display_name TEXT NOT NULL, supports_reasoning INTEGER NOT NULL DEFAULT 1, supports_vision INTEGER NOT NULL DEFAULT 1, context_window INTEGER NOT NULL DEFAULT 128000, reasoning_mode TEXT NOT NULL DEFAULT '', PRIMARY KEY (provider, model_id))")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    private class FakeSettings(initial: AppSettings) : SettingsRepository {
        private val flow = MutableStateFlow(initial)
        override val settings: StateFlow<AppSettings> = flow.asStateFlow()
        override fun update(transform: (AppSettings) -> AppSettings) { flow.value = transform(flow.value) }
    }

    private val testSecrets = object : SecretStore {
        override fun getApiKey(provider: ProviderId) = "test-key"
        override fun getBaseUrl(provider: ProviderId) = provider.defaultBaseUrl
        override fun getGitHubToken() = ""
        override fun getMcpToken(serverId: String) = ""
        override fun hasMcpToken(serverId: String) = false
        override fun saveMcpToken(serverId: String, token: String) = Unit
        override fun deleteMcpToken(serverId: String) = Unit
    }

    private fun testCouncil(strategy: CouncilStrategy) = AgentCouncil(
        id = "c1",
        name = "Test Ekip",
        strategy = strategy,
        routerModelKey = "GEMINI:gemini-3.5-flash-lite",
        researcherModelKey = "GEMINI:gemini-3.8-flash",
        specialistModelKey = "OPENAI:gpt-6.2-sol",
        synthesizerModelKey = "ANTHROPIC:claude-sonnet-5-6",
        criticEnabled = false,
        createdAt = 100L,
        updatedAt = 200L
    )

    @Test
    fun migratesV6ToV7SupportsCouncilCrudAndFallsBackWhenDeletingActiveCouncil() = runTest {
        val ctx = RuntimeEnvironment.getApplication()
        val dbName = "migration_v6_v7_council_test.db"
        ctx.deleteDatabase(dbName)
        LegacyV6Helper(ctx, dbName).use { it.writableDatabase }

        ChatDatabase(ctx, dbName).use { db ->
            val council = testCouncil(CouncilStrategy.SMART_ROUTE)
            db.upsertCouncil(council)
            val loaded = db.listCouncils().single()
            assertEquals("Orkestra (Test Ekip)", loaded.displayChipName)
            assertEquals("COUNCIL:c1", loaded.activeSelectionKey)

            val settings = FakeSettings(AppSettings(activeModelId = loaded.activeSelectionKey, mcpSkillsEnabled = false))
            val dispatcher = StandardTestDispatcher(testScheduler)
            val dummyGateway = object : AiGateway {
                override suspend fun streamReply(
                    model: ModelSpec, history: List<ChatMessage>, systemPrompt: String, effort: ReasoningEffort,
                    attachmentsByMessageId: Map<String, List<AttachmentItem>>, tools: List<ToolDefinition>,
                    toolTurns: List<ToolTurnRecord>, onChunk: (StreamChunk) -> Unit
                ) = ProtocolStreamResult("", "")
                override suspend fun fetchAvailableModels(provider: ProviderId) = emptyList<ModelSpec>()
            }
            val controller = ChatController(
                db = db, vault = testSecrets, settingsStore = settings, aiClient = dummyGateway,
                webSearcher = WebSearcher(testSecrets, ioDispatcher = dispatcher), repoInspector = GitHubRepoInspector { "" },
                mcpClient = McpJsonRpcClient(), mainDispatcher = dispatcher, ioDispatcher = dispatcher, clockMs = { 1000L }
            )
            advanceUntilIdle()
            assertEquals("c1", controller.activeCouncil()?.id)

            controller.deleteCouncil("c1")
            advanceUntilIdle()
            assertTrue(db.listCouncils().isEmpty())
            assertFalse(AgentCouncil.isCouncilKey(settings.settings.value.activeModelId))
            assertEquals(DefaultCatalog.models.first().uniqueKey, settings.settings.value.activeModelId)
        }
    }

    @Test
    fun smartRouteSimpleChatCallsOnlyRouterOnce() = runTest {
        val ctx = RuntimeEnvironment.getApplication()
        val dbName = "council_smart_route_test.db"
        ctx.deleteDatabase(dbName)
        val calledModels = mutableListOf<String>()
        val gateway = object : AiGateway {
            override suspend fun streamReply(
                model: ModelSpec, history: List<ChatMessage>, systemPrompt: String, effort: ReasoningEffort,
                attachmentsByMessageId: Map<String, List<AttachmentItem>>, tools: List<ToolDefinition>,
                toolTurns: List<ToolTurnRecord>, onChunk: (StreamChunk) -> Unit
            ): ProtocolStreamResult = error("Expected 9-arg")
            override suspend fun streamReply(
                model: ModelSpec, history: List<ChatMessage>, systemPrompt: String, effort: ReasoningEffort,
                attachmentsByMessageId: Map<String, List<AttachmentItem>>, tools: List<ToolDefinition>,
                toolTurns: List<ToolTurnRecord>, options: StreamOptions, onChunk: (StreamChunk) -> Unit
            ): ProtocolStreamResult {
                calledModels.add(model.uniqueKey)
                onChunk(StreamChunk(textDelta = "Merhaba!"))
                return ProtocolStreamResult("Merhaba!", "", usage = TokenUsage(25, 10, 5))
            }
            override suspend fun fetchAvailableModels(provider: ProviderId) = emptyList<ModelSpec>()
        }

        ChatDatabase(ctx, dbName).use { db ->
            val council = testCouncil(CouncilStrategy.SMART_ROUTE)
            db.upsertCouncil(council)
            val dispatcher = StandardTestDispatcher(testScheduler)
            val settings = FakeSettings(AppSettings(activeModelId = council.activeSelectionKey, mcpSkillsEnabled = false))
            val controller = ChatController(
                db = db, vault = testSecrets, settingsStore = settings, aiClient = gateway,
                webSearcher = WebSearcher(testSecrets, ioDispatcher = dispatcher), repoInspector = GitHubRepoInspector { "" },
                mcpClient = McpJsonRpcClient(), mainDispatcher = dispatcher, ioDispatcher = dispatcher, clockMs = { 1000L }
            )
            advanceUntilIdle()
            controller.sendMessage("Merhaba", emptyList())
            advanceUntilIdle()

            assertEquals(listOf("GEMINI:gemini-3.5-flash-lite"), calledModels)
            val msg = controller.messages.value.last { it.role == MessageRole.ASSISTANT }
            assertEquals("Orkestra (Test Ekip)", msg.modelName)
            assertEquals(25, msg.inputTokens)
            assertEquals(10, msg.outputTokens)
            assertEquals(5, msg.cachedInputTokens)
        }
    }

    @Test
    fun parallelCouncilRunsConcurrentlySumsUsageAndFallsBackOnSubAgentFailure() = runBlocking(Dispatchers.Default) {
        val ctx = RuntimeEnvironment.getApplication()
        val dbName = "council_parallel_test.db"
        ctx.deleteDatabase(dbName)
        val activeNow = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val called = CopyOnWriteArrayList<String>()

        val gateway = object : AiGateway {
            override suspend fun streamReply(
                model: ModelSpec, history: List<ChatMessage>, systemPrompt: String, effort: ReasoningEffort,
                attachmentsByMessageId: Map<String, List<AttachmentItem>>, tools: List<ToolDefinition>,
                toolTurns: List<ToolTurnRecord>, onChunk: (StreamChunk) -> Unit
            ): ProtocolStreamResult = error("Expected 9-arg")
            override suspend fun streamReply(
                model: ModelSpec, history: List<ChatMessage>, systemPrompt: String, effort: ReasoningEffort,
                attachmentsByMessageId: Map<String, List<AttachmentItem>>, tools: List<ToolDefinition>,
                toolTurns: List<ToolTurnRecord>, options: StreamOptions, onChunk: (StreamChunk) -> Unit
            ): ProtocolStreamResult {
                called.add(model.uniqueKey)
                return when (model.uniqueKey) {
                    "GEMINI:gemini-3.8-flash", "OPENAI:gpt-6.2-sol" -> {
                        val now = activeNow.incrementAndGet()
                        maxConcurrent.updateAndGet { maxOf(it, now) }
                        delay(100)
                        activeNow.decrementAndGet()
                        if (model.uniqueKey == "GEMINI:gemini-3.8-flash") {
                            ProtocolStreamResult("Araştırma notu", "", usage = TokenUsage(100, 40, 10))
                        } else {
                            ProtocolStreamResult("Uzman notu", "", usage = TokenUsage(120, 50, 15))
                        }
                    }
                    else -> {
                        onChunk(StreamChunk(textDelta = "Birleştirilmiş karar"))
                        ProtocolStreamResult("Birleştirilmiş karar", "", usage = TokenUsage(200, 60, 25))
                    }
                }
            }
            override suspend fun fetchAvailableModels(provider: ProviderId) = emptyList<ModelSpec>()
        }

        ChatDatabase(ctx, dbName).use { db ->
            val council = testCouncil(CouncilStrategy.PARALLEL_COUNCIL)
            db.upsertCouncil(council)
            val controller = ChatController(
                db = db, vault = testSecrets,
                settingsStore = FakeSettings(AppSettings(activeModelId = council.activeSelectionKey, mcpSkillsEnabled = false)),
                aiClient = gateway, webSearcher = WebSearcher(testSecrets), repoInspector = GitHubRepoInspector { "" },
                mcpClient = McpJsonRpcClient(), mainDispatcher = Dispatchers.Default, ioDispatcher = Dispatchers.Default, clockMs = { 1000L }
            )
            delay(50)
            controller.sendMessage("Kotlin vs Go mimarisini karşılaştır", emptyList())
            val deadline = System.currentTimeMillis() + 5_000L
            while (controller.isGenerating.value && System.currentTimeMillis() < deadline) delay(20)

            assertTrue("Expected parallel execution, maxConcurrent=${maxConcurrent.get()}", maxConcurrent.get() >= 2)
            assertEquals(3, called.size)
            val msg = controller.messages.value.last { it.role == MessageRole.ASSISTANT }
            assertFalse(msg.isError)
            assertEquals("Birleştirilmiş karar", msg.content)
            assertEquals(420, msg.inputTokens)
            assertEquals(150, msg.outputTokens)
            assertEquals(50, msg.cachedInputTokens)
            assertTrue(msg.traceSteps.size >= 3)
        }

        // Resilience: specialist throws -> synthesizer still succeeds
        val dbName2 = "council_fallback_test.db"
        ctx.deleteDatabase(dbName2)
        val failingGateway = object : AiGateway {
            override suspend fun streamReply(
                model: ModelSpec, history: List<ChatMessage>, systemPrompt: String, effort: ReasoningEffort,
                attachmentsByMessageId: Map<String, List<AttachmentItem>>, tools: List<ToolDefinition>,
                toolTurns: List<ToolTurnRecord>, onChunk: (StreamChunk) -> Unit
            ): ProtocolStreamResult = error("Expected 9-arg")
            override suspend fun streamReply(
                model: ModelSpec, history: List<ChatMessage>, systemPrompt: String, effort: ReasoningEffort,
                attachmentsByMessageId: Map<String, List<AttachmentItem>>, tools: List<ToolDefinition>,
                toolTurns: List<ToolTurnRecord>, options: StreamOptions, onChunk: (StreamChunk) -> Unit
            ): ProtocolStreamResult {
                if (model.uniqueKey == "OPENAI:gpt-6.2-sol") throw AiError.ConfigurationError("Eksik API anahtarı")
                onChunk(StreamChunk(textDelta = "Yedeksiz sentez OK"))
                return ProtocolStreamResult("Yedeksiz sentez OK", "", usage = TokenUsage(80, 20, 0))
            }
            override suspend fun fetchAvailableModels(provider: ProviderId) = emptyList<ModelSpec>()
        }

        ChatDatabase(ctx, dbName2).use { db ->
            val council = testCouncil(CouncilStrategy.PARALLEL_COUNCIL)
            db.upsertCouncil(council)
            val controller = ChatController(
                db = db, vault = testSecrets,
                settingsStore = FakeSettings(AppSettings(activeModelId = council.activeSelectionKey, mcpSkillsEnabled = false)),
                aiClient = failingGateway, webSearcher = WebSearcher(testSecrets), repoInspector = GitHubRepoInspector { "" },
                mcpClient = McpJsonRpcClient(), mainDispatcher = Dispatchers.Default, ioDispatcher = Dispatchers.Default, clockMs = { 1000L }
            )
            delay(50)
            controller.sendMessage("Mimari analizi yap", emptyList())
            val deadline = System.currentTimeMillis() + 5_000L
            while (controller.isGenerating.value && System.currentTimeMillis() < deadline) delay(20)

            val msg = controller.messages.value.last { it.role == MessageRole.ASSISTANT }
            assertFalse(msg.isError)
            assertEquals("Yedeksiz sentez OK", msg.content)
        }
    }
}
