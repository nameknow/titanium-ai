package com.titaniumai.app

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.titaniumai.app.ai.AiGateway
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.McpJsonRpcClient
import com.titaniumai.app.ai.ProtocolStreamResult
import com.titaniumai.app.ai.StreamChunk
import com.titaniumai.app.ai.TokenUsage
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolTurnRecord
import com.titaniumai.app.ai.WebSearcher
import com.titaniumai.app.components.PendingUndoTracker
import com.titaniumai.app.components.TitaniumFeedbackController
import com.titaniumai.app.data.AppSettings
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.ChatSession
import com.titaniumai.app.data.ChatStore
import com.titaniumai.app.data.McpServerConfig
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.NoticeTone
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.ReasoningEffort
import com.titaniumai.app.data.SecretStore
import com.titaniumai.app.data.SettingsRepository
import com.titaniumai.app.data.SkillItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class UndoAndSessionRaceTest {

    private class FakeChatStore(
        private val onListMessages: ((String) -> List<ChatMessage>)? = null
    ) : ChatStore {
        val sessions = linkedMapOf<String, ChatSession>()
        val messages = mutableListOf<ChatMessage>()
        override fun listSessions(): List<ChatSession> = sessions.values.sortedByDescending { it.updatedAt }
        override fun searchSessionIdsByContent(rawQuery: String): Set<String> = emptySet()
        override fun upsertSession(session: ChatSession) { sessions[session.id] = session }
        override fun deleteSession(sessionId: String) { sessions.remove(sessionId); messages.removeAll { it.sessionId == sessionId } }
        override fun clearAllChats() { sessions.clear(); messages.clear() }
        override fun listMessages(sessionId: String): List<ChatMessage> =
            onListMessages?.invoke(sessionId) ?: messages.filter { it.sessionId == sessionId }.sortedBy { it.createdAt }
        override fun upsertMessage(msg: ChatMessage) { messages.removeAll { it.id == msg.id }; messages.add(msg) }
        override fun deleteMessage(messageId: String) { messages.removeAll { it.id == messageId } }
        override fun deleteMessagesFrom(sessionId: String, fromCreatedAt: Long) { messages.removeAll { it.sessionId == sessionId && it.createdAt >= fromCreatedAt } }
        override fun saveTurnStart(session: ChatSession?, userMessage: ChatMessage) { if (session != null) upsertSession(session); upsertMessage(userMessage) }
        override fun replaceMessagesFrom(sessionId: String, fromCreatedAt: Long, newUserMessage: ChatMessage, updatedSession: ChatSession?) {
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

    private class FakeSettingsRepo : SettingsRepository {
        private val state = MutableStateFlow(AppSettings(webSearchEnabled = false))
        override val settings: StateFlow<AppSettings> = state.asStateFlow()
        override fun update(transform: (AppSettings) -> AppSettings) { state.value = transform(state.value) }
    }

    private fun makeController(
        store: ChatStore,
        gateway: AiGateway,
        mainDispatcher: CoroutineDispatcher,
        ioDispatcher: CoroutineDispatcher
    ): ChatController {
        val secrets = FakeSecretStore()
        return ChatController(
            db = store, vault = secrets, settingsStore = FakeSettingsRepo(),
            aiClient = gateway, webSearcher = WebSearcher(secrets),
            repoInspector = GitHubRepoInspector { "" }, mcpClient = McpJsonRpcClient(),
            mainDispatcher = mainDispatcher, ioDispatcher = ioDispatcher
        )
    }

    private fun idleGateway(gate: CompletableDeferred<Unit>? = null) = object : AiGateway {
        override suspend fun streamReply(
            model: ModelSpec, history: List<ChatMessage>, systemPrompt: String, effort: ReasoningEffort,
            attachmentsByMessageId: Map<String, List<AttachmentItem>>, tools: List<ToolDefinition>,
            toolTurns: List<ToolTurnRecord>, onChunk: (StreamChunk) -> Unit
        ): ProtocolStreamResult {
            gate?.await()
            return ProtocolStreamResult("ok", "", usage = TokenUsage(1, 1))
        }
        override suspend fun fetchAvailableModels(provider: ProviderId): List<ModelSpec> = emptyList()
    }

    @Test
    fun showInfoDoesNotPrematurelyCommitPendingUndoAndRestoresUndoSnackbar() = runTest {
        val hostState = SnackbarHostState()
        val tracker = PendingUndoTracker(this) { testScheduler.currentTime }
        val feedback = TitaniumFeedbackController(
            hostState, this,
            object : HapticFeedback { override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit },
            tracker
        )
        var undone1 = false
        var committed1 = false

        feedback.showUndo("Sohbet silindi", durationMs = 5_000L, onUndo = { undone1 = true }, onTimeoutOrDismiss = { committed1 = true })
        runCurrent()
        assertEquals("Sohbet silindi", hostState.currentSnackbarData?.visuals?.message)

        feedback.showInfo("Panoya kopyalandı")
        runCurrent()
        assertFalse("showInfo must NOT commit pending undo", committed1)
        assertEquals(1, tracker.pendingCount())
        assertEquals("Panoya kopyalandı", hostState.currentSnackbarData?.visuals?.message)

        hostState.currentSnackbarData?.dismiss()
        runCurrent()
        assertEquals("Sohbet silindi", hostState.currentSnackbarData?.visuals?.message)
        assertEquals("Geri Al", hostState.currentSnackbarData?.visuals?.actionLabel)

        hostState.currentSnackbarData?.performAction()
        runCurrent()
        assertTrue(undone1)
        assertFalse(committed1)

        var committed2 = false
        feedback.showUndo("İkinci sohbet silindi", durationMs = 5_000L, onUndo = {}, onTimeoutOrDismiss = { committed2 = true })
        advanceTimeBy(4_900L)
        runCurrent()
        assertFalse(committed2)
        advanceTimeBy(200L)
        runCurrent()
        assertTrue(committed2)
    }

    @Test
    fun undoRestoreAfterSwitchingToSessionBKeepsBActiveAndRestoresADraft() = runTest {
        val store = FakeChatStore()
        store.upsertSession(ChatSession("a", "Sohbet A", 2000L))
        store.upsertSession(ChatSession("b", "Sohbet B", 1000L))
        store.upsertMessage(ChatMessage("ma", "a", MessageRole.USER, "Merhaba A", createdAt = 2001L))
        store.upsertMessage(ChatMessage("mb", "b", MessageRole.USER, "Merhaba B", createdAt = 1001L))
        val dispatcher = StandardTestDispatcher(testScheduler)
        val controller = makeController(store, idleGateway(), dispatcher, dispatcher)
        advanceUntilIdle()

        controller.selectSession("a")
        advanceUntilIdle()
        controller.updateDraftText("Taslak A")
        controller.addDraftAttachment(AttachmentItem("not.txt", "text/plain", textContent = "abc"))

        controller.stageDeleteSession("a")
        controller.selectSession("b")
        advanceUntilIdle()
        assertEquals("b", controller.activeSessionId.value)

        controller.undoDeleteSession("a")
        assertEquals("b", controller.activeSessionId.value)
        assertTrue(controller.sessions.value.any { it.id == "a" })
        assertEquals("Taslak A", controller.draftFor("a").text)
        assertEquals(listOf("not.txt"), controller.draftFor("a").attachments.map { it.name })
        assertEquals("Sohbet geri yüklendi", controller.uiNotice.value?.message)
    }

    @Test
    fun slowSelectSessionADoesNotOverwriteNewerSessionBMessages() = runTest {
        val aStarted = CountDownLatch(1)
        val releaseA = CountDownLatch(1)
        val bLoaded = CountDownLatch(1)
        val msgA = ChatMessage("ma", "a", MessageRole.USER, "Mesaj A", createdAt = 10L)
        val msgB = ChatMessage("mb", "b", MessageRole.USER, "Mesaj B", createdAt = 20L)
        val store = FakeChatStore { sid ->
            when (sid) {
                "a" -> {
                    aStarted.countDown()
                    releaseA.await(5, TimeUnit.SECONDS)
                    listOf(msgA)
                }
                "b" -> listOf(msgB).also { bLoaded.countDown() }
                else -> emptyList()
            }
        }
        val executor = Executors.newFixedThreadPool(2)
        val ioDispatcher = executor.asCoroutineDispatcher()
        val mainDispatcher = StandardTestDispatcher(testScheduler)
        try {
            val controller = makeController(store, idleGateway(), mainDispatcher, ioDispatcher)
            controller.selectSession("a")
            runCurrent()
            assertTrue(aStarted.await(3, TimeUnit.SECONDS))

            controller.selectSession("b")
            runCurrent()
            assertTrue(bLoaded.await(3, TimeUnit.SECONDS))
            Thread.sleep(50)
            runCurrent()
            assertEquals("b", controller.activeSessionId.value)
            assertEquals(listOf("mb"), controller.messages.value.map { it.id })

            releaseA.countDown()
            Thread.sleep(80)
            runCurrent()
            assertEquals("b", controller.activeSessionId.value)
            assertEquals(listOf("mb"), controller.messages.value.map { it.id })
        } finally {
            releaseA.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun deleteMessageDuringGenerationReturnsFalseAndEmitsWarning() = runTest {
        val gate = CompletableDeferred<Unit>()
        val store = FakeChatStore()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val controller = makeController(store, idleGateway(gate), dispatcher, dispatcher)
        advanceUntilIdle()

        controller.sendMessage("Uzun soru", emptyList())
        runCurrent()
        assertTrue(controller.isGenerating.value)
        val userMsgId = controller.messages.value.first { it.role == MessageRole.USER }.id

        val deleted = controller.deleteMessage(userMsgId)
        assertFalse(deleted)
        assertTrue(controller.messages.value.any { it.id == userMsgId })
        assertEquals(NoticeTone.WARNING, controller.uiNotice.value?.tone)
        assertEquals("Yanıt üretimi sürerken mesaj silinemez", controller.uiNotice.value?.message)

        gate.complete(Unit)
        advanceUntilIdle()
    }
}
