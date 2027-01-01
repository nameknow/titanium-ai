package com.titaniumai.app

import com.sun.net.httpserver.HttpServer
import com.titaniumai.app.ai.AgentLoop
import com.titaniumai.app.ai.AiClient
import com.titaniumai.app.ai.AiError
import com.titaniumai.app.ai.AiGateway
import com.titaniumai.app.ai.AnthropicProtocol
import com.titaniumai.app.ai.ChatProtocol
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.JsonSafe
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.int
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.McpJsonRpcClient
import com.titaniumai.app.ai.OpenAiProtocol
import com.titaniumai.app.ai.ProtocolRequest
import com.titaniumai.app.ai.ProtocolStreamResult
import com.titaniumai.app.ai.StreamChunk
import com.titaniumai.app.ai.StreamOptions
import com.titaniumai.app.ai.TokenUsage
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolTurnRecord
import com.titaniumai.app.ai.WebSearcher
import com.titaniumai.app.ai.capabilities.CapabilityFallbackCache
import com.titaniumai.app.ai.capabilities.ReasoningFallbackOverride
import com.titaniumai.app.ai.capabilities.ReasoningMode
import com.titaniumai.app.ai.capabilities.ReasoningRequestMapper
import com.titaniumai.app.ai.capabilities.StreamOptionsFallbackOverride
import com.titaniumai.app.ai.capabilities.ThinkTagSplitter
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
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class ThinkTagAndEmptyRecoveryTest {

    private class MemoryStore : ChatStore {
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
        override fun replaceMessagesFrom(sessionId: String, fromCreatedAt: Long, newUserMessage: ChatMessage, updatedSession: ChatSession?) {
            messages.removeAll { it.sessionId == sessionId && it.createdAt >= fromCreatedAt }
            messages.add(newUserMessage); if (updatedSession != null) upsertSession(updatedSession)
        }
        override fun listMcpServers() = emptyList<McpServerConfig>(); override fun upsertMcpServer(server: McpServerConfig) = Unit; override fun deleteMcpServer(id: String) = Unit
        override fun listSkills() = emptyList<SkillItem>(); override fun upsertSkill(skill: SkillItem) = Unit; override fun deleteSkill(id: String) = Unit
        override fun listCustomModels() = emptyList<ModelSpec>(); override fun upsertCustomModel(model: ModelSpec) = Unit; override fun deleteCustomModel(provider: ProviderId, modelId: String) = Unit
    }

    private fun fakeSecrets(baseUrl: String = "https://openrouter.ai/api/v1") = object : SecretStore {
        override fun getApiKey(provider: ProviderId) = "sk-test"; override fun getBaseUrl(provider: ProviderId) = baseUrl
        override fun getGitHubToken() = ""; override fun getMcpToken(serverId: String) = ""; override fun hasMcpToken(serverId: String) = false
        override fun saveMcpToken(serverId: String, token: String) = Unit; override fun deleteMcpToken(serverId: String) = Unit
    }

    private class FakeSettings(initial: AppSettings) : SettingsRepository {
        private val flow = MutableStateFlow(initial)
        override val settings: StateFlow<AppSettings> = flow.asStateFlow()
        override fun update(transform: (AppSettings) -> AppSettings) { flow.value = transform(flow.value) }
    }

    private fun userMsg(text: String) = ChatMessage(id = "u1", sessionId = "s1", role = MessageRole.USER, content = text, createdAt = 1L)

    private fun TestScope.controllerFor(store: MemoryStore, gateway: AiGateway): ChatController {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val secrets = fakeSecrets()
        return ChatController(
            db = store, vault = secrets, settingsStore = FakeSettings(AppSettings(mcpSkillsEnabled = false, webSearchEnabled = false)),
            aiClient = gateway, webSearcher = WebSearcher(secrets), repoInspector = GitHubRepoInspector { "" },
            mcpClient = McpJsonRpcClient(), mainDispatcher = dispatcher, ioDispatcher = dispatcher, clockMs = { 1000L }
        )
    }

    @Test
    fun recoversUnclosedThinkBlockWhenNoRegularTextEmittedWhileKeepingClosedThinkIntact() = runBlocking {
        val closed = ThinkTagSplitter()
        val first = closed.process("<think>hidden</think>\n\nFinal")
        val closedTail = closed.flush()
        assertEquals("hidden", first.thinkingDelta + closedTail.thinkingDelta)
        assertEquals("Final", first.textDelta + closedTail.textDelta)
        assertFalse(closedTail.unclosedThinkRecovered)

        val unclosed = ThinkTagSplitter()
        unclosed.process("<think>Cevap burada kaldı")
        val recoveredTail = unclosed.flush()
        assertTrue(recoveredTail.unclosedThinkRecovered)
        assertEquals("Cevap burada kaldı", recoveredTail.textDelta)
        assertEquals("", recoveredTail.thinkingDelta)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { ex ->
            ex.requestBody.readBytes()
            val sse = """data: {"choices":[{"delta":{"content":"<think>Tek parça kurtarılan metin"}}]}""" + "\n\ndata: [DONE]\n\n"
            val bytes = sse.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "text/event-stream")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val res = OpenAiProtocol().stream(
                ProtocolRequest(
                    baseUrl = "http://127.0.0.1:${server.address.port}/v1",
                    apiKey = "k",
                    model = ModelSpec("z-ai/glm-5.3:free", "GLM 5.3", ProviderId.OPENROUTER, supportsReasoning = true),
                    history = listOf(userMsg("Soru")),
                    systemPrompt = "sys",
                    effort = ReasoningEffort.HIGH,
                    attachmentsByMessageId = emptyMap()
                )
            ) {}
            assertEquals("Tek parça kurtarılan metin", res.text)
            assertEquals("", res.thinking)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun openAiNormalizesEmptyReasoningContentReadsReasoningDetailsAndFallsBackOnStreamOptions400() = runBlocking {
        val proto = OpenAiProtocol()
        val deltaFallback = JsonSafe.parse("""{"reasoning_content":"","reasoning":"GLM düşünce"}""").asObj()!!
        assertEquals("GLM düşünce", proto.extractExplicitReasoning(deltaFallback))

        val deltaDetails = JsonSafe.parse(
            """{"reasoning_content":"","reasoning":"","reasoning_details":[{"type":"reasoning.text","text":"Adım 1 "},{"type":"reasoning.summary","summary":"Özet"}]}"""
        ).asObj()!!
        assertEquals("Adım 1 Özet", proto.extractExplicitReasoning(deltaDetails))

        val bodies = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { ex ->
            val req = ex.requestBody.bufferedReader(Charsets.UTF_8).use { it.readText() }
            bodies.add(req)
            if (req.contains("stream_options")) {
                val err = """{"error":{"message":"Unsupported parameter: stream_options"}}""".toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(400, err.size.toLong())
                ex.responseBody.use { it.write(err) }
            } else {
                val sse = """data: {"choices":[{"delta":{"content":"OK"}}]}""" + "\n\ndata: [DONE]\n\n"
                val bytes = sse.toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "text/event-stream")
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
        }
        server.start()
        try {
            val cache = CapabilityFallbackCache()
            val model = ModelSpec("proxy/glm-5.3", "GLM Proxy", ProviderId.OPENROUTER, supportsReasoning = true)
            val client = AiClient(vault = fakeSecrets("http://127.0.0.1:${server.address.port}/v1"), fallbackCache = cache)
            val result = client.streamReply(model, listOf(userMsg("Test")), "sys", ReasoningEffort.OFF, emptyMap()) {}
            assertEquals("OK", result.text)
            assertEquals(2, bodies.size)
            assertTrue(bodies[0].contains("stream_options"))
            assertFalse(bodies[1].contains("stream_options"))
            assertEquals(StreamOptionsFallbackOverride.DROP_STREAM_OPTIONS, cache.streamOptionsOverride(model.uniqueKey))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun agentLoopAndChatControllerRecoverReasoningOnlyEmptyTurnAndPersistRetryableErrorIfStillEmpty() = runTest {
        var recoveryCalls = 0
        val loopRes = AgentLoop().run(
            tools = emptyList(),
            onChunk = {},
            onTraceUpdate = {},
            onRecoveryStep = { _, prevThinking, chunkCb ->
                recoveryCalls++
                assertTrue(prevThinking.contains("Uzun analiz"))
                chunkCb(StreamChunk(textDelta = "Kurtarılan yanıt"))
                ProtocolStreamResult(text = "Kurtarılan yanıt", thinking = "")
            }
        ) { _, _, _ ->
            ProtocolStreamResult(text = "", thinking = "Uzun analiz", usage = TokenUsage(50, 120))
        }
        assertEquals(1, recoveryCalls)
        assertEquals(2, loopRes.stepsExecuted)
        assertTrue(loopRes.recoveryAttempted)
        assertEquals("Kurtarılan yanıt", loopRes.finalText)

        // Subcase A: ChatController recovers on 2nd call with DROP_REASONING and no tools
        val storeA = MemoryStore()
        var callsA = 0
        val gatewayA = object : AiGateway {
            override suspend fun streamReply(
                model: ModelSpec, history: List<ChatMessage>, systemPrompt: String, effort: ReasoningEffort,
                attachmentsByMessageId: Map<String, List<AttachmentItem>>, tools: List<ToolDefinition>,
                toolTurns: List<ToolTurnRecord>, onChunk: (StreamChunk) -> Unit
            ): ProtocolStreamResult = error("Expected 9-arg streamReply")

            override suspend fun streamReply(
                model: ModelSpec, history: List<ChatMessage>, systemPrompt: String, effort: ReasoningEffort,
                attachmentsByMessageId: Map<String, List<AttachmentItem>>, tools: List<ToolDefinition>,
                toolTurns: List<ToolTurnRecord>, options: StreamOptions, onChunk: (StreamChunk) -> Unit
            ): ProtocolStreamResult {
                callsA++
                return if (callsA == 1) {
                    onChunk(StreamChunk(thinkingDelta = "İç analiz"))
                    ProtocolStreamResult(text = "", thinking = "İç analiz", usage = TokenUsage(40, 200))
                } else {
                    assertEquals(ReasoningFallbackOverride.DROP_REASONING, options.reasoningOverride)
                    assertTrue(tools.isEmpty())
                    onChunk(StreamChunk(textDelta = "Net nihai yanıt"))
                    ProtocolStreamResult(text = "Net nihai yanıt", thinking = "", usage = TokenUsage(30, 20))
                }
            }
            override suspend fun fetchAvailableModels(provider: ProviderId) = emptyList<ModelSpec>()
        }
        val ctrlA = controllerFor(storeA, gatewayA)
        ctrlA.sendMessage("Açıkla", emptyList())
        advanceUntilIdle()
        val msgA = storeA.messages.last { it.role == MessageRole.ASSISTANT }
        assertFalse(msgA.isError)
        assertEquals("Net nihai yanıt", msgA.content)
        assertEquals(2, callsA)

        // Subcase B: Both turns empty with thinking -> persist error instead of fake success
        val storeB = MemoryStore()
        val gatewayB = object : AiGateway {
            override suspend fun streamReply(
                model: ModelSpec, history: List<ChatMessage>, systemPrompt: String, effort: ReasoningEffort,
                attachmentsByMessageId: Map<String, List<AttachmentItem>>, tools: List<ToolDefinition>,
                toolTurns: List<ToolTurnRecord>, onChunk: (StreamChunk) -> Unit
            ): ProtocolStreamResult = error("Expected 9-arg streamReply")

            override suspend fun streamReply(
                model: ModelSpec, history: List<ChatMessage>, systemPrompt: String, effort: ReasoningEffort,
                attachmentsByMessageId: Map<String, List<AttachmentItem>>, tools: List<ToolDefinition>,
                toolTurns: List<ToolTurnRecord>, options: StreamOptions, onChunk: (StreamChunk) -> Unit
            ): ProtocolStreamResult {
                onChunk(StreamChunk(thinkingDelta = "Yarım kalan düşünce"))
                return ProtocolStreamResult(text = "", thinking = "Yarım kalan düşünce", usage = TokenUsage(20, 150))
            }
            override suspend fun fetchAvailableModels(provider: ProviderId) = emptyList<ModelSpec>()
        }
        val ctrlB = controllerFor(storeB, gatewayB)
        ctrlB.sendMessage("Açıkla", emptyList())
        advanceUntilIdle()
        val msgB = storeB.messages.last { it.role == MessageRole.ASSISTANT }
        assertTrue(msgB.isError)
        assertNotEquals("Yanıt alınamadı.", msgB.content)
        assertTrue(msgB.errorMessage.contains("iç düşünme"))
    }

    @Test
    fun aiClientThinkingOnlyDoesNotLockFallbackIndependentCountersWorkAndMapperGuardsOffAndAnthropicMaxTokens() = runBlocking {
        val attempts = AtomicInteger(0)
        val fakeProto = object : ChatProtocol {
            override suspend fun stream(request: ProtocolRequest, onChunk: (StreamChunk) -> Unit): ProtocolStreamResult {
                return when (attempts.incrementAndGet()) {
                    1 -> {
                        onChunk(StreamChunk(thinkingDelta = "pre-think"))
                        throw AiError.ApiRequestError(400, "Unsupported parameter: prompt_cache_key")
                    }
                    2 -> throw AiError.ApiRequestError(400, "Unsupported parameter: reasoning")
                    else -> {
                        onChunk(StreamChunk(textDelta = "Başarılı"))
                        ProtocolStreamResult(text = "Başarılı", thinking = "")
                    }
                }
            }
        }
        val model = ModelSpec("openai/glm-test", "GLM", ProviderId.OPENAI, supportsReasoning = true, reasoningMode = ReasoningMode.OPTIONAL)
        val client = AiClient(vault = fakeSecrets(), openAiProtocol = fakeProto)
        val res = client.streamReply(model, listOf(userMsg("hi")), "sys", ReasoningEffort.OFF, emptyMap()) {}
        assertEquals(3, attempts.get())
        assertEquals("Başarılı", res.text)

        val offThrew = runCatching { ReasoningRequestMapper.effortString(ReasoningEffort.OFF) }.exceptionOrNull()
        assertTrue(offThrew is IllegalArgumentException)
        val oaOff = ReasoningRequestMapper.mapOpenAiCompatFields(model, ReasoningEffort.OFF)["reasoning_effort"]?.toString()?.trim('"')
        assertNotEquals("low", oaOff)
        val orModel = model.copy(provider = ProviderId.OPENROUTER)
        val orOff = ReasoningRequestMapper.mapOpenAiCompatFields(orModel, ReasoningEffort.OFF)["reasoning"].asObj()
        assertNotEquals("low", orOff?.get("effort")?.toString()?.trim('"'))

        val legacyClaude = ModelSpec("claude-3-7-sonnet", "C37", ProviderId.ANTHROPIC, supportsReasoning = true, reasoningMode = ReasoningMode.OPTIONAL)
        val highBody = AnthropicProtocol().buildRequestBody(
            ProtocolRequest("https://api.anthropic.com/v1", "k", legacyClaude, listOf(userMsg("hi")), "sys", ReasoningEffort.HIGH, emptyMap())
        )
        assertEquals(4096, highBody.obj("thinking").int("budget_tokens"))
        assertEquals(12288, highBody.int("max_tokens"))
        val offBody = AnthropicProtocol().buildRequestBody(
            ProtocolRequest("https://api.anthropic.com/v1", "k", legacyClaude, listOf(userMsg("hi")), "sys", ReasoningEffort.OFF, emptyMap())
        )
        assertEquals(8192, offBody.int("max_tokens"))
    }
}
