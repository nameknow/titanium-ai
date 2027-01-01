package com.titaniumai.app

import com.titaniumai.app.ai.AgentLoop
import com.titaniumai.app.ai.AiGateway
import com.titaniumai.app.ai.AppTool
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.McpJsonRpcClient
import com.titaniumai.app.ai.ProtocolStreamResult
import com.titaniumai.app.ai.StreamChunk
import com.titaniumai.app.ai.TokenUsage
import com.titaniumai.app.ai.ToolCallRequest
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolExecutionResult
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatControllerConcurrencyTest {

    private class FakeChatStore : ChatStore {
        val sessions = linkedMapOf<String, ChatSession>()
        val messages = mutableListOf<ChatMessage>()
        val opLog = mutableListOf<String>()

        override fun listSessions(): List<ChatSession> = sessions.values.sortedByDescending { it.updatedAt }
        override fun searchSessionIdsByContent(rawQuery: String): Set<String> = emptySet()
        override fun upsertSession(session: ChatSession) { sessions[session.id] = session }
        override fun deleteSession(sessionId: String) { sessions.remove(sessionId); messages.removeAll { it.sessionId == sessionId } }
        override fun clearAllChats() { sessions.clear(); messages.clear() }
        override fun listMessages(sessionId: String): List<ChatMessage> = messages.filter { it.sessionId == sessionId }.sortedBy { it.createdAt }
        override fun upsertMessage(msg: ChatMessage) {
            opLog.add("upsert:${msg.id}")
            messages.removeAll { it.id == msg.id }
            messages.add(msg)
        }
        override fun deleteMessage(messageId: String) { messages.removeAll { it.id == messageId } }
        override fun deleteMessagesFrom(sessionId: String, fromCreatedAt: Long) {
            opLog.add("deleteFrom:$fromCreatedAt")
            messages.removeAll { it.sessionId == sessionId && it.createdAt >= fromCreatedAt }
        }
        override fun saveTurnStart(session: ChatSession?, userMessage: ChatMessage) {
            opLog.add("saveTurnStart:${userMessage.id}")
            if (session != null) upsertSession(session)
            upsertMessage(userMessage)
        }
        override fun replaceMessagesFrom(
            sessionId: String,
            fromCreatedAt: Long,
            newUserMessage: ChatMessage,
            updatedSession: ChatSession?
        ) {
            opLog.add("replace:$fromCreatedAt->${newUserMessage.id}")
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

    private class FakeSecretStore : SecretStore {
        override fun getApiKey(provider: ProviderId): String = "test-key"
        override fun getBaseUrl(provider: ProviderId): String = provider.defaultBaseUrl
        override fun getGitHubToken(): String = ""
        override fun getMcpToken(serverId: String): String = ""
        override fun hasMcpToken(serverId: String): Boolean = false
        override fun saveMcpToken(serverId: String, token: String) = Unit
        override fun deleteMcpToken(serverId: String) = Unit
    }

    private class FakeSettingsRepo(initial: AppSettings = AppSettings()) : SettingsRepository {
        private val state = MutableStateFlow(initial)
        override val settings: StateFlow<AppSettings> = state.asStateFlow()
        override fun update(transform: (AppSettings) -> AppSettings) { state.value = transform(state.value) }
    }

    private fun TestScope.buildController(
        store: FakeChatStore,
        gateway: AiGateway,
        clock: () -> Long = { 1000L }
    ): ChatController {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val secrets = FakeSecretStore()
        return ChatController(
            db = store,
            vault = secrets,
            settingsStore = FakeSettingsRepo(AppSettings(mcpSkillsEnabled = false, webSearchEnabled = false)),
            aiClient = gateway,
            webSearcher = WebSearcher(secrets),
            repoInspector = GitHubRepoInspector { secrets.getGitHubToken() },
            mcpClient = McpJsonRpcClient(),
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clockMs = clock
        )
    }

    @Test
    fun stopFollowedImmediatelyBySendDoesNotLetOldFinallyResetNewGeneration() = runTest {
        val store = FakeChatStore()
        val turn1Entered = CompletableDeferred<Unit>()
        val releaseTurn1Finally = CompletableDeferred<Unit>()
        val turn2Entered = CompletableDeferred<Unit>()
        val releaseTurn2 = CompletableDeferred<Unit>()
        var callCount = 0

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
                callCount++
                return if (callCount == 1) {
                    turn1Entered.complete(Unit)
                    try {
                        CompletableDeferred<Unit>().await()
                        ProtocolStreamResult("never", "")
                    } catch (c: CancellationException) {
                        withContext(NonCancellable) { releaseTurn1Finally.await() }
                        throw c
                    }
                } else {
                    turn2Entered.complete(Unit)
                    releaseTurn2.await()
                    onChunk(StreamChunk(textDelta = "İkinci cevap"))
                    ProtocolStreamResult("İkinci cevap", "", usage = TokenUsage(20, 10))
                }
            }

            override suspend fun fetchAvailableModels(provider: ProviderId): List<ModelSpec> = emptyList()
        }

        val controller = buildController(store, gateway)
        advanceUntilIdle()

        controller.sendMessage("Birinci mesaj", emptyList())
        runCurrent()
        turn1Entered.await()
        assertTrue(controller.isGenerating.value)

        // Busy send while Turn 1 is active shows clear notice instead of silently dropping
        controller.sendMessage("Meşgul mesaj", emptyList())
        assertNotNull(controller.uiNotice.value?.message)
        assertTrue(controller.uiNotice.value!!.message.contains("durdurun", ignoreCase = true))

        // Stop Turn 1 and immediately start Turn 2 before Turn 1's finally finishes
        controller.stopGeneration()
        controller.sendMessage("İkinci mesaj", emptyList())
        runCurrent()
        turn2Entered.await()
        assertTrue(controller.isGenerating.value)

        // Now let Turn 1 complete its cancellation cleanup and finally block
        releaseTurn1Finally.complete(Unit)
        runCurrent()
        assertTrue("Old job finally must NOT clear active generation flag", controller.isGenerating.value)

        // Let Turn 2 complete cleanly
        releaseTurn2.complete(Unit)
        advanceUntilIdle()
        assertFalse(controller.isGenerating.value)
        val assistantMsgs = controller.messages.value.filter { it.role == MessageRole.ASSISTANT }
        assertEquals(1, assistantMsgs.size)
        assertEquals("İkinci cevap", assistantMsgs.single().content)
        // Turn 1 had zero tokens before Stop, so it must NOT have been persisted
        assertEquals(1, store.messages.count { it.role == MessageRole.ASSISTANT })
    }

    @Test
    fun editAndResendAndRegenerateExecuteSequentiallyKeepingNewMessages() = runTest {
        val store = FakeChatStore()
        var replyIndex = 0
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
                replyIndex++
                val text = "Yanıt #$replyIndex (${history.last().content})"
                onChunk(StreamChunk(textDelta = text))
                return ProtocolStreamResult(text, "", usage = TokenUsage(10, 5))
            }

            override suspend fun fetchAvailableModels(provider: ProviderId): List<ModelSpec> = emptyList()
        }

        // Fixed clock intentionally reuses createdAt=1000L to catch delete-after-insert race bugs!
        val controller = buildController(store, gateway, clock = { 1000L })
        advanceUntilIdle()

        controller.sendMessage("İlk soru", emptyList())
        advanceUntilIdle()
        val firstUserId = controller.messages.value.first { it.role == MessageRole.USER }.id
        val sessionId = controller.activeSessionId.value!!

        controller.editAndResend(firstUserId, "Düzenlenmiş soru")
        advanceUntilIdle()
        val afterEditDb = store.listMessages(sessionId)
        assertEquals(2, afterEditDb.size)
        assertEquals("Düzenlenmiş soru", afterEditDb[0].content)
        assertEquals("Yanıt #2 (Düzenlenmiş soru)", afterEditDb[1].content)

        controller.regenerateLast()
        advanceUntilIdle()
        val afterRegenDb = store.listMessages(sessionId)
        assertEquals(2, afterRegenDb.size)
        assertEquals("Düzenlenmiş soru", afterRegenDb[0].content)
        assertEquals("Yanıt #3 (Düzenlenmiş soru)", afterRegenDb[1].content)
        assertTrue(store.opLog.any { it.startsWith("replace:1000->") })
    }

    @Test
    fun agentLoopRethrowsCancellationExceptionAndGuardsDuplicateToolCalls() = runTest {
        // 1) CancellationException thrown inside tool.execute must propagate immediately
        val cancellingTool = object : AppTool {
            override val definition = ToolDefinition("cancel_me", "İptal eder", """{"type":"object"}""")
            override suspend fun execute(args: JsonObject): ToolExecutionResult {
                throw CancellationException("Kullanıcı iptal etti")
            }
        }
        val cancelThrown = runCatching {
            AgentLoop().run(
                tools = listOf(cancellingTool),
                onChunk = {},
                onTraceUpdate = {}
            ) { _, _, _ ->
                ProtocolStreamResult("", "", toolCalls = listOf(ToolCallRequest("c1", "cancel_me", "{}")))
            }
        }.exceptionOrNull()
        assertTrue("CancellationException must not be swallowed", cancelThrown is CancellationException)

        // 2) Duplicate (toolName, canonically-equal args) blocked on 2nd call
        var execCount = 0
        val searchTool = object : AppTool {
            override val definition = ToolDefinition("search", "Ara", """{"type":"object"}""")
            override suspend fun execute(args: JsonObject): ToolExecutionResult {
                execCount++
                return ToolExecutionResult(content = "bulundu", summary = "ok")
            }
        }
        var step = 0
        var secondTurnErrorContent = ""
        val result = AgentLoop().run(
            tools = listOf(searchTool),
            onChunk = {},
            onTraceUpdate = {}
        ) { _, turns, _ ->
            step++
            when (step) {
                1 -> ProtocolStreamResult("", "", toolCalls = listOf(ToolCallRequest("c1", "search", """{"b":2,"a":1}""")))
                2 -> ProtocolStreamResult("", "", toolCalls = listOf(ToolCallRequest("c2", "search", """{"a":1,"b":2}""")))
                else -> {
                    secondTurnErrorContent = turns.last().results.single().content
                    assertTrue(turns.last().results.single().isError)
                    ProtocolStreamResult("Tamam", "")
                }
            }
        }
        assertEquals(1, execCount)
        assertTrue(secondTurnErrorContent.contains("zaten çağrıldı"))
        assertEquals("Tamam", result.finalText)
    }
}
