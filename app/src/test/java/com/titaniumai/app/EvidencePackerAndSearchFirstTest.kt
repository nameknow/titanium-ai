package com.titaniumai.app

import com.titaniumai.app.ai.AiGateway
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.McpJsonRpcClient
import com.titaniumai.app.ai.ProtocolStreamResult
import com.titaniumai.app.ai.StreamChunk
import com.titaniumai.app.ai.StreamOptions
import com.titaniumai.app.ai.ThinkingBlock
import com.titaniumai.app.ai.ToolCallOutput
import com.titaniumai.app.ai.ToolCallRequest
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolTurnRecord
import com.titaniumai.app.ai.WebHttpResponse
import com.titaniumai.app.ai.WebSearchHit
import com.titaniumai.app.ai.WebSearcher
import com.titaniumai.app.ai.agent.ToolTurnCompactor
import com.titaniumai.app.ai.search.EvidencePacker
import com.titaniumai.app.ai.search.QueryIntent
import com.titaniumai.app.ai.search.SearchFirstRunner
import com.titaniumai.app.ai.trace.TraceStepStatus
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
import com.titaniumai.app.data.WebSearchMode
import com.titaniumai.app.data.WebSearchProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class EvidencePackerAndSearchFirstTest {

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

    private val testSecrets = object : SecretStore {
        override fun getApiKey(provider: ProviderId) = "test-key"
        override fun getBaseUrl(provider: ProviderId) = provider.defaultBaseUrl
        override fun getGitHubToken() = ""
        override fun getTavilyApiKey() = "tvly-test"
        override fun getMcpToken(serverId: String) = ""
        override fun hasMcpToken(serverId: String) = false
        override fun saveMcpToken(serverId: String, token: String) = Unit
        override fun deleteMcpToken(serverId: String) = Unit
    }

    private class FakeSettings(initial: AppSettings) : SettingsRepository {
        private val flow = MutableStateFlow(initial)
        override val settings: StateFlow<AppSettings> = flow.asStateFlow()
        override fun update(transform: (AppSettings) -> AppSettings) { flow.value = transform(flow.value) }
    }

    @Test
    fun priceIntentPenalizesOldLaunchNewsPlacesStoresAtPrimacyRecencyAndOmitsTimeRange() {
        val today = LocalDate.of(2027, 1, 1)
        val prompt = "Nvidia RTX 5070 ekran kartı fiyatı ne kadar?"
        assertEquals(QueryIntent.PRICE_SHOPPING, EvidencePacker.classifyIntent(prompt))
        val plan = EvidencePacker.buildSearchPlan(prompt)
        assertTrue(plan.isNotEmpty())
        assertTrue(plan.all { it.options.timeRange == null })

        assertEquals(QueryIntent.NEWS_RECENCY, EvidencePacker.classifyIntent("Bugün son dakika AI duyurusu"))
        assertEquals("week", EvidencePacker.buildSearchPlan("Bugün son dakika AI duyurusu").single().options.timeRange)
        assertEquals(QueryIntent.CODE_DOCS, EvidencePacker.classifyIntent("Kotlin Compose hata çözümü github"))

        val hits = listOf(
            WebSearchHit("RTX 5070 Türkiye fiyatı belli oldu! İşte lansman MSRP", "https://haber.example.com/rtx-lansman", "2025 çıkış fiyatı açıklandı", "2025-03-01"),
            WebSearchHit("RTX 5070 Genel İnceleme", "https://blog.example.com/review", "Performans testi", "2026-11-01"),
            WebSearchHit("En Ucuz RTX 5070 Fiyatları", "https://www.epey.com/ekran-karti/rtx-5070.html", "Canlı fiyat: 29.999 TL en ucuz satıcı kargo bedava", "2026-12-29"),
            WebSearchHit("RTX 5070 Modelleri ve Fiyatı", "https://www.akakce.com/ekran-karti/rtx-5070.html", "Stokta 28.499,00 TL en ucuz seçenek", "2026-12-30")
        )
        val packed = EvidencePacker.pack(prompt, hits, maxResults = 4, today = today)
        assertEquals(4, packed.sources.size)
        // Best two stores (epey/akakce) sit at [1] and last [N]
        assertTrue(packed.sources.first().domain in setOf("epey.com", "akakce.com"))
        assertTrue(packed.sources.last().domain in setOf("epey.com", "akakce.com"))
        assertFalse(packed.sources.first().domain == "haber.example.com")
        assertTrue(packed.formattedContext.contains("[1]"))
        assertTrue(packed.formattedContext.contains("[4]"))
        assertFalse(packed.formattedContext.contains("https://"))
    }

    @Test
    fun fastSearchModeCallsLlmOnceWithEvidencePackAndZeroTools() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = MemoryStore()
        val fakeSearcher = WebSearcher(
            secretStore = testSecrets,
            providerSelector = { WebSearchProvider.TAVILY },
            httpRequester = { _, _, _, _ ->
                WebHttpResponse(
                    200,
                    """{"results":[
                        {"title":"RTX 5070 Epey","url":"https://www.epey.com/ekran-karti/rtx-5070.html","content":"En ucuz 29.999 TL stokta","published_date":"2026-12-29"},
                        {"title":"RTX 5070 Akakçe","url":"https://www.akakce.com/ekran-karti/rtx-5070.html","content":"28.499 TL kargo dahil","published_date":"2026-12-30"}
                    ]}"""
                )
            },
            ioDispatcher = dispatcher
        )
        val fastRes = SearchFirstRunner.run("RTX 5070 fiyat", fakeSearcher, WebSearchProvider.TAVILY)
        assertNull(fastRes.errorMessage)
        assertEquals(TraceStepStatus.COMPLETED, fastRes.traceStep.status)
        assertEquals(TraceStepType.WEB_SEARCH, fastRes.traceStep.type)
        assertTrue(fastRes.evidence.sources.isNotEmpty())

        var llmCalls = 0
        var capturedDynamic = ""
        var capturedToolCount = -1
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
                llmCalls++
                capturedDynamic = options.dynamicTurnContext
                capturedToolCount = tools.size
                onChunk(StreamChunk(textDelta = "RTX 5070 en düşük 28.499 TL [1]."))
                return ProtocolStreamResult("RTX 5070 en düşük 28.499 TL [1].", "")
            }

            override suspend fun fetchAvailableModels(provider: ProviderId) = emptyList<ModelSpec>()
        }

        val controller = ChatController(
            db = store, vault = testSecrets,
            settingsStore = FakeSettings(AppSettings(mcpSkillsEnabled = false).withWebSearchMode(WebSearchMode.FAST)),
            aiClient = gateway, webSearcher = fakeSearcher, repoInspector = GitHubRepoInspector { "" },
            mcpClient = McpJsonRpcClient(), mainDispatcher = dispatcher, ioDispatcher = dispatcher, clockMs = { 1000L }
        )
        controller.sendMessage("RTX 5070 fiyatı ne kadar?", emptyList())
        advanceUntilIdle()

        assertEquals(1, llmCalls)
        assertEquals(0, capturedToolCount)
        assertTrue(capturedDynamic.contains("[1]"))
        val saved = store.messages.last { it.role == MessageRole.ASSISTANT }
        assertEquals(1, saved.traceSteps.size)
        assertTrue(saved.traceSteps.single().sources.isNotEmpty())
        assertTrue(saved.searchSourceCount > 0)
    }

    @Test
    fun toolTurnCompactorCompactsOlderBulkyOutputsAndPreservesLatestStepAndSignatures() {
        val longText1 = "[1] RTX 5070 · 29.999 TL stokta\n" + "dolgu metin ".repeat(600)
        val longText2 = "# Başlık\n2026-12-30 güncel\n" + "detay satırı ".repeat(550)
        val longLatest = "SON ADIM TAM KORUNMALI " + "x".repeat(5_000)

        val turns = listOf(
            ToolTurnRecord(
                assistantThinkingBlocks = listOf(ThinkingBlock.Thinking("t1", "sig1")),
                calls = listOf(ToolCallRequest("c1", "web_search", "{}", thoughtSignature = "gem-sig-1", providerCallId = "p1")),
                results = listOf(ToolCallOutput("c1", "web_search", longText1))
            ),
            ToolTurnRecord(
                calls = listOf(ToolCallRequest("c2", "web_read_page", "{}", thoughtSignature = "gem-sig-2")),
                results = listOf(ToolCallOutput("c2", "web_read_page", longText2))
            ),
            ToolTurnRecord(
                calls = listOf(ToolCallRequest("c3", "web_read_page", "{}")),
                results = listOf(ToolCallOutput("c3", "web_read_page", longLatest))
            )
        )

        val compacted = ToolTurnCompactor.compactForNextStep(turns)
        assertEquals(3, compacted.size)
        assertTrue(compacted[0].results.single().content.length <= 320)
        assertTrue(compacted[0].results.single().content.contains("29.999 TL"))
        assertEquals("gem-sig-1", compacted[0].calls.single().thoughtSignature)
        assertEquals("p1", compacted[0].calls.single().providerCallId)
        assertEquals(listOf(ThinkingBlock.Thinking("t1", "sig1")), compacted[0].assistantThinkingBlocks)
        assertTrue(compacted[1].results.single().content.length <= 320)
        assertTrue(compacted[1].results.single().content.contains("# Başlık"))
        assertEquals(longLatest, compacted[2].results.single().content)
        // Original list remains untouched
        assertEquals(longText1, turns[0].results.single().content)
    }
}
