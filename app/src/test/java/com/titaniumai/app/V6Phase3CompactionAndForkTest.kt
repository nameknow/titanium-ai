package com.titaniumai.app

import com.titaniumai.app.ai.AiError
import com.titaniumai.app.ai.AiGateway
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.McpJsonRpcClient
import com.titaniumai.app.ai.ProtocolStreamResult
import com.titaniumai.app.ai.SessionCompactor
import com.titaniumai.app.ai.StreamChunk
import com.titaniumai.app.ai.TokenUsage
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolTurnRecord
import com.titaniumai.app.ai.WebSearcher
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class V6Phase3CompactionAndForkTest {

    private class InMemoryStore : ChatStore {
        val sessions = linkedMapOf<String, ChatSession>()
        val messages = mutableListOf<ChatMessage>()
        override fun listSessions() = sessions.values.sortedByDescending { it.updatedAt }
        override fun searchSessionIdsByContent(rawQuery: String) = emptySet<String>()
        override fun upsertSession(session: ChatSession) { sessions[session.id] = session }
        override fun deleteSession(sessionId: String) { sessions.remove(sessionId); messages.removeAll { it.sessionId == sessionId } }
        override fun clearAllChats() { sessions.clear(); messages.clear() }
        override fun listMessages(sessionId: String) = messages.filter { it.sessionId == sessionId }.sortedBy { it.createdAt }
        override fun upsertMessage(msg: ChatMessage) { messages.removeAll { it.id == msg.id }; messages.add(msg) }
        override fun deleteMessage(messageId: String) { messages.removeAll { it.id == messageId } }
        override fun deleteMessagesFrom(sessionId: String, fromCreatedAt: Long) { messages.removeAll { it.sessionId == sessionId && it.createdAt >= fromCreatedAt } }
        override fun saveTurnStart(session: ChatSession?, userMessage: ChatMessage) { if (session != null) upsertSession(session); upsertMessage(userMessage) }
        override fun replaceMessagesFrom(sessionId: String, fromCreatedAt: Long, newUserMessage: ChatMessage, updatedSession: ChatSession?) = Unit
        override fun listMcpServers() = emptyList<McpServerConfig>()
        override fun upsertMcpServer(server: McpServerConfig) = Unit
        override fun deleteMcpServer(id: String) = Unit
        override fun listSkills() = emptyList<SkillItem>()
        override fun upsertSkill(skill: SkillItem) = Unit
        override fun deleteSkill(id: String) = Unit
        override fun listCustomModels() = emptyList<ModelSpec>()
        override fun upsertCustomModel(model: ModelSpec) = Unit
        override fun deleteCustomModel(provider: ProviderId, modelId: String) = Unit
    }

    private val stubSecrets = object : SecretStore {
        override fun getApiKey(provider: ProviderId) = "test-key"
        override fun getBaseUrl(provider: ProviderId) = provider.defaultBaseUrl
        override fun getGitHubToken() = ""
        override fun getMcpToken(serverId: String) = ""
        override fun hasMcpToken(serverId: String) = false
        override fun saveMcpToken(serverId: String, token: String) = Unit
        override fun deleteMcpToken(serverId: String) = Unit
    }

    private val stubSettings = object : SettingsRepository {
        private val state = MutableStateFlow(AppSettings(mcpSkillsEnabled = false, webSearchEnabled = false))
        override val settings: StateFlow<AppSettings> = state.asStateFlow()
        override fun update(transform: (AppSettings) -> AppSettings) { state.value = transform(state.value) }
    }

    @Test
    fun sessionCompactorProducesStructuredSummaryAndPreservesHistoryOnError() = runTest {
        val model = ModelSpec(id = "gpt-5", displayName = "GPT-5", provider = ProviderId.OPENAI, contextWindow = 4096)
        val session = ChatSession(id = "s1", title = "Mimari", updatedAt = 1000L)
        val msgs = listOf(
            ChatMessage(id = "m1", sessionId = "s1", role = MessageRole.USER, content = "Karar 1: SQLite kullan.", createdAt = 100L),
            ChatMessage(id = "m2", sessionId = "s1", role = MessageRole.ASSISTANT, content = "Onaylandı.", createdAt = 200L),
            ChatMessage(id = "m3", sessionId = "s1", role = MessageRole.USER, content = "Kısıt: Tek modül.", createdAt = 300L),
            ChatMessage(id = "m4", sessionId = "s1", role = MessageRole.ASSISTANT, content = "Not edildi.", createdAt = 400L)
        )

        val okGateway = object : AiGateway {
            override suspend fun streamReply(
                model: ModelSpec, history: List<ChatMessage>, systemPrompt: String, effort: ReasoningEffort,
                attachmentsByMessageId: Map<String, List<AttachmentItem>>, tools: List<ToolDefinition>,
                toolTurns: List<ToolTurnRecord>, onChunk: (StreamChunk) -> Unit
            ) = ProtocolStreamResult("1. Alınan Kararlar: SQLite kullanılacak.", "")
            override suspend fun fetchAvailableModels(provider: ProviderId) = emptyList<ModelSpec>()
        }

        val success = SessionCompactor.compactSession(okGateway, model, session, msgs, keepRecentCount = 2)
        assertTrue(success.isSuccess)
        assertEquals(200L, success.getOrThrow().cutoffCreatedAt)
        assertTrue(success.getOrThrow().summaryText.contains("SQLite"))

        val failingGateway = object : AiGateway {
            override suspend fun streamReply(
                model: ModelSpec, history: List<ChatMessage>, systemPrompt: String, effort: ReasoningEffort,
                attachmentsByMessageId: Map<String, List<AttachmentItem>>, tools: List<ToolDefinition>,
                toolTurns: List<ToolTurnRecord>, onChunk: (StreamChunk) -> Unit
            ): ProtocolStreamResult = throw AiError.RateLimitError(retryAfterSeconds = 20)
            override suspend fun fetchAvailableModels(provider: ProviderId) = emptyList<ModelSpec>()
        }

        val failed = SessionCompactor.compactSession(failingGateway, model, session, msgs, keepRecentCount = 2)
        assertTrue(failed.isFailure)
    }

    @Test
    fun forkSessionFromMessageClonesSubsetPreservesProjectAndLeavesOriginalIntact() = runTest {
        val store = InMemoryStore()
        val orig = ChatSession(id = "orig", title = "Ana Analiz", updatedAt = 1000L, projectId = "proj-1")
        store.upsertSession(orig)
        store.upsertMessage(ChatMessage(id = "u1", sessionId = "orig", role = MessageRole.USER, content = "Adım 1", createdAt = 100L))
        store.upsertMessage(ChatMessage(id = "a1", sessionId = "orig", role = MessageRole.ASSISTANT, content = "Yanıt 1", createdAt = 200L))
        store.upsertMessage(ChatMessage(id = "u2", sessionId = "orig", role = MessageRole.USER, content = "Adım 2", createdAt = 300L))
        store.upsertMessage(ChatMessage(id = "a2", sessionId = "orig", role = MessageRole.ASSISTANT, content = "Yanıt 2", createdAt = 400L))

        val gateway = object : AiGateway {
            override suspend fun streamReply(
                model: ModelSpec, history: List<ChatMessage>, systemPrompt: String, effort: ReasoningEffort,
                attachmentsByMessageId: Map<String, List<AttachmentItem>>, tools: List<ToolDefinition>,
                toolTurns: List<ToolTurnRecord>, onChunk: (StreamChunk) -> Unit
            ) = ProtocolStreamResult("ok", "", usage = TokenUsage(10, 5))
            override suspend fun fetchAvailableModels(provider: ProviderId) = emptyList<ModelSpec>()
        }

        val dispatcher = StandardTestDispatcher(testScheduler)
        val controller = ChatController(
            db = store, vault = stubSecrets, settingsStore = stubSettings,
            aiClient = gateway, webSearcher = WebSearcher(stubSecrets),
            repoInspector = GitHubRepoInspector { "" }, mcpClient = McpJsonRpcClient(),
            mainDispatcher = dispatcher, ioDispatcher = dispatcher, clockMs = { 9_000L }
        )
        advanceUntilIdle()
        controller.selectSession("orig")
        advanceUntilIdle()

        controller.forkSessionFromMessage("a1")
        advanceUntilIdle()

        val forkedId = controller.activeSessionId.value!!
        assertNotEquals("orig", forkedId)
        assertEquals("proj-1", controller.activeProjectId.value)
        assertEquals(2, controller.messages.value.size)
        assertEquals(listOf("Adım 1", "Yanıt 1"), controller.messages.value.map { it.content })
        assertEquals(4, store.listMessages("orig").size)
        assertTrue(store.sessions[forkedId]!!.title.contains("(Dal)"))
    }

    @Test
    fun contextBreakdownFlagsNearLimitAtEightyPercent() {
        val model = ModelSpec(id = "tiny", displayName = "Tiny", provider = ProviderId.OPENAI, contextWindow = 1024)
        val heavyMessages = listOf(
            ChatMessage(id = "m1", sessionId = "s1", role = MessageRole.USER, content = "a".repeat(3_600), createdAt = 10L)
        )
        val breakdown = SessionCompactor.computeBreakdown(
            settings = AppSettings(),
            model = model,
            activeMcpServers = emptyList(),
            activeProject = null,
            activeProjectNotes = emptyList(),
            activeMemories = emptyList(),
            session = null,
            messages = heavyMessages
        )
        assertTrue(breakdown.isNearLimit)
        assertTrue(breakdown.fillPercent >= 80)
        assertFalse(breakdown.hasCompactedSummary)
    }
}
