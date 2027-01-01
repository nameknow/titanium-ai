package com.titaniumai.app

import com.titaniumai.app.ai.AiGateway
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.McpJsonRpcClient
import com.titaniumai.app.ai.ProtocolStreamResult
import com.titaniumai.app.ai.StreamChunk
import com.titaniumai.app.ai.StreamOptions
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolTurnRecord
import com.titaniumai.app.ai.WebSearcher
import com.titaniumai.app.ai.trace.ProcessPhaseResolver
import com.titaniumai.app.data.AppSettings
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.ChatSession
import com.titaniumai.app.data.ChatStore
import com.titaniumai.app.data.McpServerConfig
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.NoticeController
import com.titaniumai.app.data.NoticeScope
import com.titaniumai.app.data.NoticeTone
import com.titaniumai.app.data.ProcessPhase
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
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProcessPhaseAndNoticeLifecycleTest {

    private class FakeChatStore : ChatStore {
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
            messages.add(newUserMessage)
            if (updatedSession != null) upsertSession(updatedSession)
        }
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

    private class FakeSecrets : SecretStore {
        override fun getApiKey(provider: ProviderId) = "test-key"
        override fun getBaseUrl(provider: ProviderId) = provider.defaultBaseUrl
        override fun getGitHubToken() = ""
        override fun getMcpToken(serverId: String) = ""
        override fun hasMcpToken(serverId: String) = false
        override fun saveMcpToken(serverId: String, token: String) = Unit
        override fun deleteMcpToken(serverId: String) = Unit
    }

    private class FakeSettings : SettingsRepository {
        private val flow = MutableStateFlow(AppSettings(mcpSkillsEnabled = false, webSearchEnabled = false))
        override val settings: StateFlow<AppSettings> = flow.asStateFlow()
        override fun update(transform: (AppSettings) -> AppSettings) { flow.value = transform(flow.value) }
    }

    @Test
    fun processPhaseNeverFallsBackToRespondingAfterToolAndUnifiesToolsUnderThinking() {
        assertEquals(
            ProcessPhase.SYNTHESIZING,
            ProcessPhaseResolver.resolve(ReasoningEffort.OFF, inFlightToolCount = 0, hasAnyThinking = false, hasAnyToolTrace = true, hasAnyText = false, isFinished = false)
        )
        assertEquals(
            ProcessPhase.THINKING,
            ProcessPhaseResolver.resolve(ReasoningEffort.MEDIUM, inFlightToolCount = 1, hasAnyThinking = false, hasAnyToolTrace = true, hasAnyText = false, isFinished = false)
        )
        assertEquals(
            ProcessPhase.THINKING,
            ProcessPhaseResolver.resolve(ReasoningEffort.OFF, inFlightToolCount = 1, hasAnyThinking = true, hasAnyToolTrace = true, hasAnyText = false, isFinished = false)
        )
        assertEquals(
            ProcessPhase.SEARCHING,
            ProcessPhaseResolver.resolve(ReasoningEffort.OFF, inFlightToolCount = 1, hasAnyThinking = false, hasAnyToolTrace = false, hasAnyText = false, isFinished = false)
        )
        assertEquals(
            ProcessPhase.RESPONDING,
            ProcessPhaseResolver.resolve(ReasoningEffort.OFF, inFlightToolCount = 0, hasAnyThinking = false, hasAnyToolTrace = false, hasAnyText = false, isFinished = false)
        )
        assertEquals(
            ProcessPhase.IDLE,
            ProcessPhaseResolver.resolve(ReasoningEffort.HIGH, inFlightToolCount = 0, hasAnyThinking = true, hasAnyToolTrace = true, hasAnyText = true, isFinished = false)
        )
        assertEquals(
            ProcessPhase.IDLE,
            ProcessPhaseResolver.resolve(ReasoningEffort.OFF, inFlightToolCount = 0, hasAnyThinking = false, hasAnyToolTrace = true, hasAnyText = false, isFinished = true)
        )

        assertFalse(ProcessPhaseResolver.showLiveChevron(ProcessPhase.RESPONDING, 0, false, false))
        assertTrue(ProcessPhaseResolver.showLiveChevron(ProcessPhase.SEARCHING, 1, false, true))
        assertTrue(ProcessPhaseResolver.showLiveChevron(ProcessPhase.SYNTHESIZING, 0, false, true))
        assertTrue(ProcessPhaseResolver.showLiveChevron(ProcessPhase.SYNTHESIZING, 0, true, false))
        assertFalse(ProcessPhaseResolver.showLiveChevron(ProcessPhase.SYNTHESIZING, 0, false, false))
        assertTrue(ProcessPhaseResolver.showLiveChevron(ProcessPhase.THINKING, 0, true, false))
        assertTrue(ProcessPhaseResolver.showLiveChevron(ProcessPhase.IDLE, 0, false, true))
    }

    @Test
    fun noticeControllerAutoDismissesInfoAfterSixSecondsAndKeepsWarningAndError() = runTest {
        val notices = NoticeController(this, infoAutoDismissMs = 6_000L)

        notices.show("Bilgi mesajı", NoticeTone.INFO, NoticeScope.TURN)
        runCurrent()
        assertNotNull(notices.uiNotice.value)
        advanceTimeBy(5_999L)
        runCurrent()
        assertNotNull(notices.uiNotice.value)
        advanceTimeBy(1L)
        runCurrent()
        assertNull(notices.uiNotice.value)

        notices.show("Uyarı mesajı", NoticeTone.WARNING, NoticeScope.TURN)
        advanceTimeBy(30_000L)
        runCurrent()
        assertEquals(NoticeTone.WARNING, notices.uiNotice.value?.tone)
        notices.clearForScope(NoticeScope.TURN)
        assertNull(notices.uiNotice.value)

        notices.show("Oturum hatası", NoticeTone.ERROR, NoticeScope.SESSION)
        notices.clearForScope(NoticeScope.TURN)
        assertNotNull(notices.uiNotice.value)
        notices.clearForScopes(NoticeScope.TURN, NoticeScope.SESSION)
        assertNull(notices.uiNotice.value)
    }

    @Test
    fun chatControllerEmitsWarningTurnNoticeOnFallbackAndClearsOnModelSwitchNewTurnAndSessionChange() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = FakeChatStore()
        val secrets = FakeSecrets()
        val fakeSettings = FakeSettings()
        var turnCount = 0
        val gateway = object : AiGateway {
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
                turnCount++
                if (turnCount == 1) {
                    options.onFallbackNotice("GLM 5.3 düşünme kapatma parametresini desteklemiyor; varsayılan ayar ile devam edildi.")
                }
                onChunk(StreamChunk(textDelta = "Cevap $turnCount"))
                return ProtocolStreamResult(text = "Cevap $turnCount", thinking = "")
            }
            override suspend fun fetchAvailableModels(provider: ProviderId) = emptyList<ModelSpec>()
        }

        val controller = ChatController(
            db = store, vault = secrets, settingsStore = fakeSettings, aiClient = gateway,
            webSearcher = WebSearcher(secrets), repoInspector = GitHubRepoInspector { "" },
            mcpClient = McpJsonRpcClient(), mainDispatcher = dispatcher, ioDispatcher = dispatcher, clockMs = { 1000L }
        )

        // Fallback emits WARNING / TURN notice
        controller.sendMessage("İlk soru", emptyList())
        advanceUntilIdle()
        assertEquals(NoticeTone.WARNING, controller.uiNotice.value?.tone)
        assertEquals(NoticeScope.TURN, controller.uiNotice.value?.scope)

        // Off-screen model switch clears TURN notice automatically via ChatController observer
        fakeSettings.update { it.copy(activeModelId = "OPENAI:gpt-6.3-astra") }
        advanceUntilIdle()
        assertNull(controller.uiNotice.value)

        // New turn clears existing TURN warning
        controller.showNotice("Eski uyarı", NoticeTone.WARNING, NoticeScope.TURN)
        controller.sendMessage("Yeni soru", emptyList())
        assertNull(controller.uiNotice.value)
        advanceUntilIdle()

        // startNewChat clears SESSION notice
        controller.showNotice("Oturum uyarısı", NoticeTone.ERROR, NoticeScope.SESSION)
        controller.startNewChat()
        assertNull(controller.uiNotice.value)

        // selectSession clears SESSION notice; GLOBAL survives TURN clear
        controller.showNotice("Oturum uyarısı 2", NoticeTone.WARNING, NoticeScope.SESSION)
        controller.selectSession("other-session")
        assertNull(controller.uiNotice.value)
        advanceUntilIdle()

        controller.showNotice("Sohbet geri yüklendi", NoticeTone.INFO, NoticeScope.GLOBAL)
        controller.clearNoticesForScope(NoticeScope.TURN)
        assertEquals(NoticeScope.GLOBAL, controller.uiNotice.value?.scope)
    }
}
