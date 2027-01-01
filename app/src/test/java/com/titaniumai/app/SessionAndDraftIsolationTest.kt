package com.titaniumai.app

import com.titaniumai.app.ai.AiGateway
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.McpJsonRpcClient
import com.titaniumai.app.ai.ProtocolStreamResult
import com.titaniumai.app.ai.StreamChunk
import com.titaniumai.app.ai.TokenUsage
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolTurnRecord
import com.titaniumai.app.ai.WebSearcher
import com.titaniumai.app.data.AppSettings
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.ChatDatabase
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.ChatSession
import com.titaniumai.app.data.DefaultCatalog
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.NoticeTone
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.ReasoningEffort
import com.titaniumai.app.data.SecretStore
import com.titaniumai.app.data.SettingsRepository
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SessionAndDraftIsolationTest {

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

    private fun TestScope.createFixture(
        dbName: String,
        settings: AppSettings = AppSettings(mcpSkillsEnabled = false, webSearchEnabled = false),
        gateway: AiGateway = object : AiGateway {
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
                onChunk(StreamChunk(textDelta = "tamam"))
                return ProtocolStreamResult("tamam", "", usage = TokenUsage(5, 5))
            }

            override suspend fun fetchAvailableModels(provider: ProviderId): List<ModelSpec> = emptyList()
        }
    ): Triple<ChatDatabase, FakeSettingsRepo, ChatController> {
        val ctx = RuntimeEnvironment.getApplication()
        ctx.deleteDatabase(dbName)
        val db = ChatDatabase(ctx, dbName)
        val secrets = FakeSecretStore()
        val settingsRepo = FakeSettingsRepo(settings)
        val dispatcher = StandardTestDispatcher(testScheduler)
        val controller = ChatController(
            db = db,
            vault = secrets,
            settingsStore = settingsRepo,
            aiClient = gateway,
            webSearcher = WebSearcher(secrets),
            repoInspector = GitHubRepoInspector { "" },
            mcpClient = McpJsonRpcClient(),
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher
        )
        return Triple(db, settingsRepo, controller)
    }

    @Test
    fun pinAndRenamePersistInSqliteAndSortPinnedFirst() = runTest {
        val (db, _, controller) = createFixture("pin_rename_test.db")
        try {
            val s1 = ChatSession(id = "s-old", title = "Eski", updatedAt = 1000L)
            val s2 = ChatSession(id = "s-new", title = "Yeni", updatedAt = 5000L)
            db.upsertSession(s1)
            db.upsertSession(s2)
            controller.refreshAll()
            advanceUntilIdle()

            assertEquals(listOf("s-new", "s-old"), controller.sessions.value.map { it.id })

            controller.togglePinSession("s-old")
            advanceUntilIdle()
            controller.renameSession("s-old", "  Sabit Başlık  ")
            advanceUntilIdle()

            val fromDb = db.listSessions()
            assertEquals(listOf("s-old", "s-new"), fromDb.map { it.id })
            assertTrue(fromDb[0].isPinned)
            assertEquals("Sabit Başlık", fromDb[0].title)
        } finally {
            db.close()
        }
    }

    @Test
    fun stagedDeleteUndoRestoresSessionAndMessagesWhileCommitRemovesIt() = runTest {
        val (db, _, controller) = createFixture("undo_delete_test.db")
        try {
            val s1 = ChatSession(id = "s1", title = "Önemli", updatedAt = 2000L)
            val m1 = ChatMessage(id = "m1", sessionId = "s1", role = MessageRole.USER, content = "Merhaba", createdAt = 2001L)
            db.upsertSession(s1)
            db.upsertMessage(m1)
            controller.refreshAll()
            advanceUntilIdle()

            controller.selectSession("s1")
            advanceUntilIdle()
            assertEquals(1, controller.messages.value.size)

            controller.stageDeleteSession("s1")
            assertTrue(controller.sessions.value.isEmpty())
            assertTrue(controller.messages.value.isEmpty())
            assertEquals(1, db.listSessions().size)

            controller.undoDeleteSession("s1")
            assertEquals(listOf("s1"), controller.sessions.value.map { it.id })
            assertEquals("s1", controller.activeSessionId.value)
            assertEquals(listOf("m1"), controller.messages.value.map { it.id })

            controller.stageDeleteSession("s1")
            controller.commitPendingDelete("s1")
            advanceUntilIdle()
            assertTrue(db.listSessions().isEmpty())
            assertTrue(db.listMessages("s1").isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun draftsAndAttachmentsStayIsolatedPerSessionAndClearOnSend() = runTest {
        val (db, _, controller) = createFixture("draft_isolation_test.db")
        try {
            db.upsertSession(ChatSession(id = "a", title = "Sohbet A", updatedAt = 1000L))
            db.upsertSession(ChatSession(id = "b", title = "Sohbet B", updatedAt = 2000L))
            controller.refreshAll()
            advanceUntilIdle()

            val fileA = AttachmentItem(name = "a.txt", mimeType = "text/plain", textContent = "alpha")
            controller.selectSession("a")
            advanceUntilIdle()
            controller.updateDraftText("Taslak A")
            controller.addDraftAttachment(fileA)

            controller.selectSession("b")
            advanceUntilIdle()
            assertEquals("", controller.draftFor("b").text)
            assertTrue(controller.draftFor("b").attachments.isEmpty())

            controller.updateDraftText("Taslak B")
            controller.selectSession("a")
            advanceUntilIdle()
            assertEquals("Taslak A", controller.draftFor("a").text)
            assertEquals(listOf("a.txt"), controller.draftFor("a").attachments.map { it.name })

            controller.sendMessage(controller.draftFor("a").text, controller.draftFor("a").attachments)
            advanceUntilIdle()
            assertEquals("", controller.draftFor("a").text)
            assertTrue(controller.draftFor("a").attachments.isEmpty())
            assertEquals("Taslak B", controller.draftFor("b").text)
        } finally {
            db.close()
        }
    }

    @Test
    fun deletingActiveCustomModelFallsBackAndBusyNoticeUsesInfoTone() = runTest {
        val gate = CompletableDeferred<Unit>()
        val custom = ModelSpec("custom-x", "Custom X", ProviderId.OPENAI, isCustom = true)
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
                gate.await()
                return ProtocolStreamResult("ok", "", usage = TokenUsage(1, 1))
            }

            override suspend fun fetchAvailableModels(provider: ProviderId): List<ModelSpec> = emptyList()
        }
        val (db, settingsRepo, controller) = createFixture(
            dbName = "model_fallback_notice_test.db",
            settings = AppSettings(activeModelId = custom.uniqueKey, mcpSkillsEnabled = false, webSearchEnabled = false),
            gateway = gateway
        )
        try {
            db.upsertCustomModel(custom)
            controller.refreshAll()
            advanceUntilIdle()

            controller.deleteCustomModel(ProviderId.OPENAI, "custom-x")
            advanceUntilIdle()
            val expectedFallback = DefaultCatalog.defaultModelForProvider(ProviderId.OPENAI).uniqueKey
            assertEquals(expectedFallback, settingsRepo.settings.value.activeModelId)
            assertFalse(controller.customModels.value.any { it.uniqueKey == custom.uniqueKey })

            controller.sendMessage("Birinci", emptyList())
            runCurrent()
            controller.sendMessage("İkinci", emptyList())
            assertNotNull(controller.uiNotice.value?.message)
            assertEquals(NoticeTone.INFO, controller.uiNotice.value?.tone)

            gate.complete(Unit)
            advanceUntilIdle()
        } finally {
            db.close()
        }
    }
}
