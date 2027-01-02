package com.titaniumai.app

import com.titaniumai.app.ai.AiGateway
import com.titaniumai.app.ai.ContextWindowManager
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.McpJsonRpcClient
import com.titaniumai.app.ai.ProtocolStreamResult
import com.titaniumai.app.ai.StreamChunk
import com.titaniumai.app.ai.TokenUsage
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolTurnRecord
import com.titaniumai.app.ai.WebSearcher
import com.titaniumai.app.ai.prompt.MemoryContextBuilder
import com.titaniumai.app.ai.prompt.ProjectContextBuilder
import com.titaniumai.app.data.AppSettings
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.ChatSession
import com.titaniumai.app.data.ChatStore
import com.titaniumai.app.data.McpServerConfig
import com.titaniumai.app.data.MemoryCategory
import com.titaniumai.app.data.MemoryItem
import com.titaniumai.app.data.MemoryStore
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProjectItem
import com.titaniumai.app.data.ProjectNote
import com.titaniumai.app.data.ProjectStore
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
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class V6Phase2ProjectAndMemoryContextTest {

    private class FakeProjectStore : ProjectStore {
        val projects = linkedMapOf<String, ProjectItem>()
        val notes = linkedMapOf<String, ProjectNote>()
        override fun listProjects(): List<ProjectItem> = projects.values.sortedByDescending { it.updatedAt }
        override fun getProject(projectId: String): ProjectItem? = projects[projectId]
        override fun upsertProject(project: ProjectItem) { projects[project.id] = project }
        override fun deleteProject(projectId: String) {
            projects.remove(projectId)
            notes.entries.removeAll { it.value.projectId == projectId }
        }
        override fun listNotes(projectId: String): List<ProjectNote> =
            notes.values.filter { it.projectId == projectId }.sortedBy { it.sortOrder }
        override fun upsertNote(note: ProjectNote) { notes[note.id] = note }
        override fun deleteNote(noteId: String) { notes.remove(noteId) }
        override fun countNotesByProject(): Map<String, Int> =
            notes.values.groupingBy { it.projectId }.eachCount()
    }

    private class FakeMemoryStore : MemoryStore {
        val items = linkedMapOf<String, MemoryItem>()
        override fun listMemories(): List<MemoryItem> = items.values.sortedByDescending { it.updatedAt }
        override fun listEnabledMemories(): List<MemoryItem> =
            items.values.filter { it.enabled }.sortedBy { it.createdAt }
        override fun upsertMemory(memory: MemoryItem) { items[memory.id] = memory }
        override fun deleteMemory(memoryId: String) { items.remove(memoryId) }
    }

    @Test
    fun projectContextBuilderEnforcesDeterministicOrderAnd2500TokenCap() {
        val project = ProjectItem(
            id = "p1",
            name = "Mimari Stüdyo",
            instruction = "Karşıt argümanları mutlaka belirt."
        )
        val notes = listOf(
            ProjectNote(id = "n2", projectId = "p1", title = "İkinci", content = "Kısıt B", enabled = true, sortOrder = 2, createdAt = 20L),
            ProjectNote(id = "n1", projectId = "p1", title = "Birinci", content = "Kısıt A", enabled = true, sortOrder = 1, createdAt = 10L),
            ProjectNote(id = "n3", projectId = "p1", title = "Kapalı", content = "Dahil edilmemeli", enabled = false, sortOrder = 0, createdAt = 5L)
        )

        val built = ProjectContextBuilder.build(project, notes)
        assertTrue(built.contains("[Aktif Proje: Mimari Stüdyo]"))
        assertTrue(built.indexOf("Birinci") < built.indexOf("İkinci"))
        assertFalse(built.contains("Kapalı"))

        // Token cap test with huge notes
        val hugeNotes = (1..40).map { i ->
            ProjectNote(id = "h$i", projectId = "p1", title = "Not $i", content = "Mimari detay ".repeat(60), enabled = true, sortOrder = i)
        }
        val capped = ProjectContextBuilder.build(project, hugeNotes)
        assertTrue(
            "Project context must stay <= 2500 tokens, got ${ContextWindowManager.estimateTokens(capped)}",
            ContextWindowManager.estimateTokens(capped) <= ProjectContextBuilder.MAX_PROJECT_CONTEXT_TOKENS + 20
        )
    }

    @Test
    fun memoryContextBuilderOrdersDeterministicallyAndCapsAt600Tokens() {
        val memories = listOf(
            MemoryItem(id = "m2", category = MemoryCategory.PRINCIPLES, content = "Kısa ve net cevap ver.", enabled = true, createdAt = 20L),
            MemoryItem(id = "m1", category = MemoryCategory.WORK_STYLE, content = "Önce riskleri listele.", enabled = true, createdAt = 10L),
            MemoryItem(id = "m3", category = MemoryCategory.PROJECTS, content = "Pasif madde", enabled = false, createdAt = 5L)
        )
        val built = MemoryContextBuilder.build(memories)
        assertTrue(built.indexOf("Önce riskleri listele.") < built.indexOf("Kısa ve net cevap ver."))
        assertFalse(built.contains("Pasif madde"))

        val many = (1..50).map { i ->
            MemoryItem(id = "x$i", category = MemoryCategory.PRINCIPLES, content = "Önemli mimari çalışma kuralı numara $i ve detayları.", enabled = true, createdAt = i.toLong())
        }
        val capped = MemoryContextBuilder.build(many)
        assertTrue(
            "Memory context must stay <= 600 tokens, got ${ContextWindowManager.estimateTokens(capped)}",
            ContextWindowManager.estimateTokens(capped) <= MemoryContextBuilder.MAX_MEMORY_CONTEXT_TOKENS
        )
    }

    @Test
    fun fourLayerContextPrefixFlowsIntoAiGatewayInDeterministicOrder() = runTest {
        val store = object : ChatStore {
            val sessions = linkedMapOf<String, ChatSession>()
            val messages = mutableListOf<ChatMessage>()
            override fun listSessions() = sessions.values.toList()
            override fun searchSessionIdsByContent(rawQuery: String) = emptySet<String>()
            override fun upsertSession(session: ChatSession) { sessions[session.id] = session }
            override fun deleteSession(sessionId: String) { sessions.remove(sessionId) }
            override fun clearAllChats() { sessions.clear(); messages.clear() }
            override fun listMessages(sessionId: String) = messages.filter { it.sessionId == sessionId }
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
        val projectStore = FakeProjectStore().apply {
            upsertProject(ProjectItem(id = "p1", name = "Atlas", instruction = "Her adımda varsayım listele."))
            upsertNote(ProjectNote(id = "n1", projectId = "p1", title = "Kısıt", content = "Offline öncelikli.", enabled = true))
        }
        val memoryStore = FakeMemoryStore().apply {
            upsertMemory(MemoryItem(id = "mem1", category = MemoryCategory.WORK_STYLE, content = "Türkçe ve öz yaz.", enabled = true))
        }
        var capturedSystem = ""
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
                capturedSystem = systemPrompt
                onChunk(StreamChunk(textDelta = "Hazır"))
                return ProtocolStreamResult("Hazır", "", usage = TokenUsage(50, 10))
            }
            override suspend fun fetchAvailableModels(provider: ProviderId) = emptyList<ModelSpec>()
        }
        val secrets = object : SecretStore {
            override fun getApiKey(provider: ProviderId) = "key"
            override fun getBaseUrl(provider: ProviderId) = provider.defaultBaseUrl
            override fun getGitHubToken() = ""
            override fun getMcpToken(serverId: String) = ""
            override fun hasMcpToken(serverId: String) = false
            override fun saveMcpToken(serverId: String, token: String) = Unit
            override fun deleteMcpToken(serverId: String) = Unit
        }
        val settingsRepo = object : SettingsRepository {
            private val state = MutableStateFlow(AppSettings(systemPrompt = "ÇEKİRDEK_SİSTEM", mcpSkillsEnabled = false, webSearchEnabled = false))
            override val settings: StateFlow<AppSettings> = state.asStateFlow()
            override fun update(transform: (AppSettings) -> AppSettings) { state.value = transform(state.value) }
        }
        val dispatcher = StandardTestDispatcher(testScheduler)
        val controller = ChatController(
            db = store,
            vault = secrets,
            settingsStore = settingsRepo,
            aiClient = gateway,
            webSearcher = WebSearcher(secrets),
            repoInspector = GitHubRepoInspector { "" },
            mcpClient = McpJsonRpcClient(),
            projectStore = projectStore,
            memoryStore = memoryStore,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher
        )
        advanceUntilIdle()

        controller.startNewChat(projectId = "p1")
        controller.sendMessage("Planı incele", emptyList())
        advanceUntilIdle()

        val idxCore = capturedSystem.indexOf("ÇEKİRDEK_SİSTEM")
        val idxProject = capturedSystem.indexOf("[Aktif Proje: Atlas]")
        val idxMemory = capturedSystem.indexOf("[Yerel Kişisel Hafıza")
        assertTrue("Layer 1 < Layer 2 < Layer 3 must hold", idxCore in 0 until idxProject && idxProject < idxMemory)
        assertTrue(capturedSystem.contains("Offline öncelikli."))
        assertTrue(capturedSystem.contains("Türkçe ve öz yaz."))
    }
}
