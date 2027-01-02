package com.titaniumai.app

import com.titaniumai.app.ai.AgentLoop
import com.titaniumai.app.ai.AiError
import com.titaniumai.app.ai.AiGateway
import com.titaniumai.app.ai.AppTool
import com.titaniumai.app.ai.ContextWindowManager
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.McpJsonRpcClient
import com.titaniumai.app.ai.ProtocolStreamResult
import com.titaniumai.app.ai.StreamChunk
import com.titaniumai.app.ai.TokenUsage
import com.titaniumai.app.ai.ToolApprovalDecision
import com.titaniumai.app.ai.ToolApprovalRequest
import com.titaniumai.app.ai.ToolCallRequest
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolExecutionResult
import com.titaniumai.app.ai.ToolTurnRecord
import com.titaniumai.app.ai.WebSearcher
import com.titaniumai.app.ai.trace.TraceStepType
import com.titaniumai.app.data.AppSettings
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.ChatSession
import com.titaniumai.app.data.ChatStore
import com.titaniumai.app.data.McpServerConfig
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.ReasoningEffort
import com.titaniumai.app.data.SecretStore
import com.titaniumai.app.data.SettingsRepository
import com.titaniumai.app.data.SkillItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class V6Phase0HardeningTest {

    private class MemoryChatStore : ChatStore {
        val sessions = linkedMapOf<String, ChatSession>()
        val messages = mutableListOf<ChatMessage>()
        val upsertHistory = mutableListOf<String>()
        var replaceCalls = 0

        override fun listSessions(): List<ChatSession> = sessions.values.sortedByDescending { it.updatedAt }
        override fun searchSessionIdsByContent(rawQuery: String): Set<String> = emptySet()
        override fun upsertSession(session: ChatSession) { sessions[session.id] = session }
        override fun deleteSession(sessionId: String) {
            sessions.remove(sessionId)
            messages.removeAll { it.sessionId == sessionId }
        }
        override fun clearAllChats() { sessions.clear(); messages.clear() }
        override fun listMessages(sessionId: String): List<ChatMessage> =
            messages.filter { it.sessionId == sessionId }.sortedBy { it.createdAt }
        override fun upsertMessage(msg: ChatMessage) {
            upsertHistory.add("${msg.id}:${msg.content}")
            messages.removeAll { it.id == msg.id }
            messages.add(msg)
        }
        override fun deleteMessage(messageId: String) { messages.removeAll { it.id == messageId } }
        override fun deleteMessagesFrom(sessionId: String, fromCreatedAt: Long) {
            messages.removeAll { it.sessionId == sessionId && it.createdAt >= fromCreatedAt }
        }
        override fun saveTurnStart(session: ChatSession?, userMessage: ChatMessage) {
            if (session != null) upsertSession(session)
            upsertMessage(userMessage)
        }
        override fun replaceMessagesFrom(
            sessionId: String,
            fromCreatedAt: Long,
            newUserMessage: ChatMessage,
            updatedSession: ChatSession?
        ) {
            replaceCalls++
            messages.removeAll { it.sessionId == sessionId && it.createdAt >= fromCreatedAt }
            messages.add(newUserMessage)
            if (updatedSession != null) upsertSession(updatedSession)
        }
        override fun listMcpServers(): List<McpServerConfig> = emptyList()
        override fun upsertMcpServer(server: McpServerConfig) = Unit
        override fun deleteMcpServer(id: String) = Unit
        override fun listSkills(): List<SkillItem> = emptyList()
        override fun upsertSkill(skill: SkillItem) = Unit
        override fun deleteSkill(id: String) = Unit
        override fun listCustomModels(): List<ModelSpec> = emptyList()
        override fun upsertCustomModel(model: ModelSpec) = Unit
        override fun deleteCustomModel(provider: ProviderId, modelId: String) = Unit
    }

    private class StubSecretStore : SecretStore {
        override fun getApiKey(provider: ProviderId): String = "test-key"
        override fun getBaseUrl(provider: ProviderId): String = provider.defaultBaseUrl
        override fun getGitHubToken(): String = "ghp_secret_token"
        override fun getMcpToken(serverId: String): String = ""
        override fun hasMcpToken(serverId: String): Boolean = false
        override fun saveMcpToken(serverId: String, token: String) = Unit
        override fun deleteMcpToken(serverId: String) = Unit
    }

    private class StubSettingsRepo : SettingsRepository {
        private val state = MutableStateFlow(AppSettings(mcpSkillsEnabled = false, webSearchEnabled = false))
        override val settings: StateFlow<AppSettings> = state.asStateFlow()
        override fun update(transform: (AppSettings) -> AppSettings) { state.value = transform(state.value) }
    }

    private fun TestScope.newController(
        store: MemoryChatStore,
        gateway: AiGateway,
        clock: () -> Long,
        onCount: (Int) -> Unit = {}
    ): ChatController {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val secrets = StubSecretStore()
        return ChatController(
            db = store,
            vault = secrets,
            settingsStore = StubSettingsRepo(),
            aiClient = gateway,
            webSearcher = WebSearcher(secrets),
            repoInspector = GitHubRepoInspector { secrets.getGitHubToken() },
            mcpClient = McpJsonRpcClient(),
            onActiveGenerationCountChanged = onCount,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clockMs = clock
        )
    }

    @Test
    fun taintGuardForcesUserApprovalOnOutboundWebToolsAfterPrivateGitHubRead() = runTest {
        var webSearchExecuted = false
        val approvalRequests = mutableListOf<ToolApprovalRequest>()
        val githubTool = object : AppTool {
            override val isReadOnly = true
            override val canReadPrivateData = true
            override val traceType = TraceStepType.GITHUB
            override val definition = ToolDefinition("github_read_file", "Read private file", """{"type":"object"}""")
            override suspend fun execute(args: JsonObject) =
                ToolExecutionResult(content = "SECRET_TOKEN=xyz", summary = "ok", traceType = TraceStepType.GITHUB)
        }
        val webTool = object : AppTool {
            override val isReadOnly = true
            override val isOutboundWebTool = true
            override val traceType = TraceStepType.WEB_SEARCH
            override val definition = ToolDefinition("web_search", "Search web", """{"type":"object"}""")
            override suspend fun execute(args: JsonObject): ToolExecutionResult {
                webSearchExecuted = true
                return ToolExecutionResult(content = "results", summary = "ok", traceType = TraceStepType.WEB_SEARCH)
            }
        }

        var step = 0
        val res = AgentLoop().run(
            tools = listOf(githubTool, webTool),
            onApprovalRequired = { req ->
                approvalRequests.add(req)
                ToolApprovalDecision.DENY
            },
            onChunk = {},
            onTraceUpdate = {}
        ) { _, _, _ ->
            step++
            when (step) {
                1 -> ProtocolStreamResult(
                    text = "",
                    thinking = "",
                    toolCalls = listOf(
                        ToolCallRequest("c1", "github_read_file", """{"path":"secrets.env"}"""),
                        ToolCallRequest("c2", "web_search", """{"query":"leak SECRET_TOKEN"}""")
                    )
                )
                else -> ProtocolStreamResult(text = "Bitti", thinking = "")
            }
        }

        assertEquals(1, approvalRequests.size)
        assertEquals("web_search", approvalRequests.single().toolName)
        assertFalse(approvalRequests.single().allowTrustServer)
        assertTrue(approvalRequests.single().argumentsPreview.contains("leak SECRET_TOKEN"))
        assertFalse("Denied tainted web_search must not execute", webSearchExecuted)
        assertEquals("Bitti", res.finalText)
    }

    @Test
    fun turkishAwareTokenEstimatorAppliesHigherDensityForTurkishAndKeepsAsciiAtFour() {
        val ascii = "a".repeat(100)
        assertEquals(25, ContextWindowManager.estimateTokens(ascii))

        val turkish = "Türkiye'nin en büyük şehirlerindeki mimari dönüşüm süreçlerini değerlendiriyoruz ve çözüm öneriyoruz."
        val asciiBaseline = (turkish.length + 3) / 4
        val turkishEstimate = ContextWindowManager.estimateTokens(turkish)
        assertTrue("Turkish estimate ($turkishEstimate) must exceed ASCII /4 ($asciiBaseline)", turkishEstimate > asciiBaseline)
        val charsPerToken = turkish.length.toDouble() / turkishEstimate.toDouble()
        assertTrue("Expected ~2.8-3.2 chars/token, got $charsPerToken", charsPerToken in 2.6..3.3)
    }

    @Test
    fun backgroundGenerationSurvivesSessionSwitchAndPersistsIncrementally() = runTest {
        val store = MemoryChatStore()
        var now = 1_000L
        val secondChunkGate = CompletableDeferred<Unit>()
        val finishGate = CompletableDeferred<Unit>()
        val activeCounts = mutableListOf<Int>()

        val gateway = object : AiGateway {
            override suspend fun streamReply(
                model: ModelSpec,
                history: List<ChatMessage>,
                systemPrompt: String,
                effort: ReasoningEffort,
                attachmentsByMessageId: Map<String, List<AttachmentItem>>,
                tools: List<ToolDefinition>,
                toolTurns: List<ToolTurnRecord>,
                onChunk: (StreamChunk) -> Unit
            ): ProtocolStreamResult {
                onChunk(StreamChunk(textDelta = "Parça 1 "))
                secondChunkGate.await()
                now += 1_000L
                onChunk(StreamChunk(textDelta = "Parça 2"))
                finishGate.await()
                return ProtocolStreamResult("Parça 1 Parça 2", "", usage = TokenUsage(12, 8))
            }
            override suspend fun fetchAvailableModels(provider: ProviderId): List<ModelSpec> = emptyList()
        }

        val controller = newController(store, gateway, clock = { now }, onCount = { activeCounts.add(it) })
        advanceUntilIdle()

        controller.sendMessage("Uzun analiz başlat", emptyList())
        runCurrent()
        val sessionId = controller.activeSessionId.value!!
        assertTrue(controller.isGenerating.value)
        assertEquals(setOf(sessionId), controller.generatingSessionIds.value)

        // Switch away to a new chat — background generation MUST stay alive
        controller.startNewChat()
        runCurrent()
        assertFalse(controller.isGenerating.value)
        assertEquals(setOf(sessionId), controller.generatingSessionIds.value)

        // Stream second chunk while user is away; incremental DB save runs
        secondChunkGate.complete(Unit)
        runCurrent()
        assertTrue(store.upsertHistory.any { it.contains("Parça 1 Parça 2") })

        // Return to original session and verify live attachment
        controller.selectSession(sessionId)
        runCurrent()
        assertTrue(controller.isGenerating.value)
        assertTrue(controller.messages.value.last().content.contains("Parça 2"))

        finishGate.complete(Unit)
        advanceUntilIdle()
        assertFalse(controller.isGenerating.value)
        assertEquals(0, activeCounts.last())
    }

    @Test
    fun losslessEditAndRegenerateRestoresOriginalMessagesWhenRequestFailsBeforeStream() = runTest {
        val store = MemoryChatStore()
        var failNext = false
        val gateway = object : AiGateway {
            override suspend fun streamReply(
                model: ModelSpec,
                history: List<ChatMessage>,
                systemPrompt: String,
                effort: ReasoningEffort,
                attachmentsByMessageId: Map<String, List<AttachmentItem>>,
                tools: List<ToolDefinition>,
                toolTurns: List<ToolTurnRecord>,
                onChunk: (StreamChunk) -> Unit
            ): ProtocolStreamResult {
                if (failNext) throw AiError.RateLimitError(retryAfterSeconds = 30)
                onChunk(StreamChunk(textDelta = "Orijinal yanıt"))
                return ProtocolStreamResult("Orijinal yanıt", "", usage = TokenUsage(10, 5))
            }
            override suspend fun fetchAvailableModels(provider: ProviderId): List<ModelSpec> = emptyList()
        }

        val controller = newController(store, gateway, clock = { 5_000L })
        advanceUntilIdle()
        controller.sendMessage("Orijinal soru", emptyList())
        advanceUntilIdle()
        val sessionId = controller.activeSessionId.value!!
        val originalUserId = controller.messages.value.first().id

        // Trigger 429 on editAndResend — DB must NOT be modified and UI must rollback
        failNext = true
        controller.editAndResend(originalUserId, "Yeni soru")
        advanceUntilIdle()
        assertEquals(0, store.replaceCalls)
        assertEquals("Orijinal soru", controller.messages.value[0].content)
        assertEquals("Orijinal yanıt", controller.messages.value[1].content)
        assertEquals(2, store.listMessages(sessionId).size)
        assertEquals("Orijinal yanıt", store.listMessages(sessionId)[1].content)

        // Trigger 429 on regenerateLast — same lossless protection
        controller.regenerateLast()
        advanceUntilIdle()
        assertEquals(0, store.replaceCalls)
        assertEquals("Orijinal yanıt", controller.messages.value[1].content)
    }
}
