package com.titaniumai.app.data

import com.titaniumai.app.ai.AiGateway
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.McpDiscoveryResult
import com.titaniumai.app.ai.McpJsonRpcClient
import com.titaniumai.app.ai.McpSessionManager
import com.titaniumai.app.ai.ToolApprovalDecision
import com.titaniumai.app.ai.ToolApprovalRequest
import com.titaniumai.app.ai.WebSearcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ChatController(
    private val db: ChatStore,
    private val vault: SecretStore,
    private val settingsStore: SettingsRepository,
    aiClient: AiGateway,
    webSearcher: WebSearcher,
    repoInspector: GitHubRepoInspector,
    mcpClient: McpJsonRpcClient,
    mcpSessionManager: McpSessionManager = McpSessionManager(mcpClient),
    commitDrafts: (List<AttachmentItem>) -> List<AttachmentItem> = { it },
    private val cleanupOrphans: (Set<String>) -> Unit = {},
    saveGeneratedImage: ((String, String, ByteArray) -> StoredAttachment?)? = null,
    onActiveGenerationCountChanged: (Int) -> Unit = {},
    projectStore: ProjectStore? = null,
    memoryStore: MemoryStore? = null,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val notices = NoticeController(scope)
    private val catalog = CatalogManager(db, vault, aiClient, mcpSessionManager, scope, ioDispatcher)
    private val approvals = ToolApprovalCoordinator()
    private val generationTracker = SessionGenerationTracker(scope, onActiveGenerationCountChanged)
    private val workspaceState = WorkspaceStateManager(projectStore, memoryStore, scope, ioDispatcher)
    private val turnExecutor = ChatTurnExecutor(
        db, vault, aiClient, webSearcher, repoInspector, mcpSessionManager,
        saveGeneratedImage, ioDispatcher, clockMs
    )
    private val draftStore = ChatDraftStore { paths ->
        scope.launch(ioDispatcher) { AttachmentProcessor.deleteFiles(paths) }
    }
    private val sessionManager = ChatSessionManager(db, draftStore, scope, ioDispatcher)

    val sessions: StateFlow<List<ChatSession>> = sessionManager.sessions
    private val _activeSessionId = MutableStateFlow<String?>(null)
    val activeSessionId: StateFlow<String?> = _activeSessionId.asStateFlow()
    private val _activeProjectId = MutableStateFlow<String?>(null)
    val activeProjectId: StateFlow<String?> = _activeProjectId.asStateFlow()
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()
    val drafts: StateFlow<Map<String, ChatDraft>> = draftStore.drafts
    val customModels: StateFlow<List<ModelSpec>> = catalog.customModels
    val mcpServers: StateFlow<List<McpServerConfig>> = catalog.mcpServers
    val skills: StateFlow<List<SkillItem>> = catalog.skills
    val projects: StateFlow<List<ProjectItem>> = workspaceState.projects
    val noteCountsByProject: StateFlow<Map<String, Int>> = workspaceState.noteCountsByProject
    val notesByProject: StateFlow<Map<String, List<ProjectNote>>> = workspaceState.notesByProject
    val memories: StateFlow<List<MemoryItem>> = workspaceState.memories
    val pendingToolApproval: StateFlow<ToolApprovalRequest?> = approvals.pending
    val isGenerating: StateFlow<Boolean> = generationTracker.isGenerating
    val generatingSessionIds: StateFlow<Set<String>> = generationTracker.generatingSessionIds
    val uiNotice: StateFlow<UiNotice?> = notices.uiNotice

    private val turnDispatcher = ChatTurnDispatcher(
        db = db, settingsStore = settingsStore, repoInspector = repoInspector,
        catalog = catalog, approvals = approvals, turnExecutor = turnExecutor,
        draftStore = draftStore, sessionManager = sessionManager,
        generationTracker = generationTracker, workspaceState = workspaceState,
        commitDrafts = commitDrafts, scope = scope, ioDispatcher = ioDispatcher, clockMs = clockMs,
        getActiveSessionId = { _activeSessionId.value }, setActiveSessionId = { _activeSessionId.value = it },
        getPendingProjectId = { _activeProjectId.value },
        getMessages = { _messages.value }, setMessages = { _messages.value = it },
        clearTurnNotices = { notices.clearForScope(NoticeScope.TURN) },
        showNotice = { msg, tone, nScope -> notices.show(msg, tone, nScope) }
    )

    private val sessionOps = ChatSessionOperations(
        db, settingsStore, aiClient, catalog, sessionManager, workspaceState,
        scope, ioDispatcher, clockMs,
        { _activeSessionId.value }, { _activeProjectId.value },
        { _messages.value }, { generationTracker.isGenerating.value },
        { forked, cloned ->
            _activeSessionId.value = forked.id
            _activeProjectId.value = forked.projectId
            _messages.value = cloned
            generationTracker.syncForActiveSession(forked.id)
        },
        { msg, tone, nScope -> notices.show(msg, tone, nScope) }
    )
    val isCompacting: StateFlow<Boolean> = sessionOps.isCompacting

    init {
        refreshAll(runOrphanCleanup = true)
        scope.launch {
            settingsStore.settings.map { it.activeModelId }.distinctUntilChanged().drop(1)
                .collect { notices.clearForScope(NoticeScope.TURN) }
        }
    }

    fun clearNotice() = notices.clear()
    fun clearNoticesForScope(scope: NoticeScope) = notices.clearForScope(scope)
    fun showNotice(message: String, tone: NoticeTone = NoticeTone.ERROR, scope: NoticeScope = NoticeScope.TURN) =
        notices.show(message, tone, scope)

    fun draftFor(sessionId: String?): ChatDraft = draftStore.draftFor(sessionId)
    fun updateDraftText(text: String) = draftStore.updateText(_activeSessionId.value, text)
    fun addDraftAttachment(item: AttachmentItem, targetSessionId: String? = _activeSessionId.value) =
        draftStore.addAttachment(targetSessionId, item)

    fun removeDraftAttachment(item: AttachmentItem) = draftStore.removeAttachment(_activeSessionId.value, item)
    fun selectDraftMcp(serverId: String) = draftStore.addSelectedMcp(_activeSessionId.value, serverId)
    fun removeDraftMcp(serverId: String) = draftStore.removeSelectedMcp(_activeSessionId.value, serverId)
    fun selectDraftSkill(skillId: String) = draftStore.addSelectedSkill(_activeSessionId.value, skillId)
    fun removeDraftSkill(skillId: String) = draftStore.removeSelectedSkill(_activeSessionId.value, skillId)

    fun refreshAll(runOrphanCleanup: Boolean = false) {
        scope.launch {
            sessionManager.refresh()
            catalog.refresh()
            workspaceState.refresh()
            if (runOrphanCleanup) {
                withContext(ioDispatcher) {
                    runCatching { cleanupOrphans(db.allReferencedAttachmentPaths()) }.getOrNull()
                }
            }
        }
    }

    fun allModels(): List<ModelSpec> = catalog.allModels()
    fun configuredProviders(): Set<ProviderId> = catalog.configuredProviders()
    fun activeModel(): ModelSpec = DefaultCatalog.resolveModel(allModels(), settingsStore.settings.value.activeModelId)

    fun startNewChat(projectId: String? = null) {
        notices.clearForScopes(NoticeScope.TURN, NoticeScope.SESSION)
        if (_activeSessionId.value == null) draftStore.clear(null, deleteDraftFiles = true)
        _activeSessionId.value = null
        _activeProjectId.value = projectId
        _messages.value = emptyList()
        generationTracker.syncForActiveSession(null)
    }

    fun selectSession(sessionId: String) {
        notices.clearForScopes(NoticeScope.TURN, NoticeScope.SESSION)
        _activeSessionId.value = sessionId
        _activeProjectId.value = sessionManager.findById(sessionId)?.projectId
        generationTracker.syncForActiveSession(sessionId)
        val live = generationTracker.liveMessagesFor(sessionId)
        if (live != null) {
            _messages.value = live
            return
        }
        scope.launch {
            val loaded = withContext(ioDispatcher) { db.listMessages(sessionId) }
            if (_activeSessionId.value == sessionId && !generationTracker.hasLiveMessages(sessionId)) {
                _messages.value = loaded
            }
        }
    }

    fun togglePinSession(sessionId: String) = sessionManager.togglePin(sessionId)
    fun renameSession(sessionId: String, newTitle: String) = sessionManager.rename(sessionId, newTitle)
    fun commitPendingDelete(sessionId: String) = sessionManager.commitPendingDelete(sessionId)

    fun stageDeleteSession(sessionId: String) =
        sessionManager.stageDelete(sessionId, _activeSessionId.value == sessionId, _messages.value) {
            stopGeneration(sessionId)
            _activeSessionId.value = null
            _messages.value = emptyList()
            generationTracker.syncForActiveSession(null)
        }

    fun undoDeleteSession(sessionId: String) {
        var restoredAsActive = false
        val restored = sessionManager.undoDelete(sessionId, _activeSessionId.value) { id, msgs ->
            restoredAsActive = true
            _activeSessionId.value = id
            _messages.value = msgs
            generationTracker.syncForActiveSession(id)
        }
        if (restored && !restoredAsActive) showNotice("Sohbet geri yüklendi", NoticeTone.INFO, NoticeScope.GLOBAL)
    }

    fun deleteSession(sessionId: String) {
        stopGeneration(sessionId)
        if (_activeSessionId.value == sessionId) startNewChat()
        sessionManager.deleteImmediate(sessionId)
    }

    fun clearAllChats() {
        generationTracker.stopAll(_activeSessionId.value) { approvals.cancelPending() }
        startNewChat()
        sessionManager.clearAll()
    }

    suspend fun searchMatchingSessionIds(query: String): Set<String> =
        withContext(ioDispatcher) { db.searchSessionIdsByContent(query) }

    suspend fun loadChatsForExport(): List<Pair<ChatSession, List<ChatMessage>>> = withContext(ioDispatcher) {
        val hiddenIds = sessionManager.hiddenSessionIds
        db.listSessions().filterNot { it.id in hiddenIds }.map { it to db.listMessages(it.id) }
    }

    fun stopGeneration(sessionId: String? = _activeSessionId.value) {
        generationTracker.stop(sessionId, _activeSessionId.value) { approvals.cancelPending() }
    }

    fun resolveToolApproval(decision: ToolApprovalDecision) {
        val req = approvals.resolve(decision)
        if (decision == ToolApprovalDecision.TRUST_SERVER && req != null && req.allowTrustServer) {
            catalog.trustMcpServer(req.serverId)
        }
    }

    fun sendMessage(
        prompt: String,
        attachments: List<AttachmentItem>,
        selectedMcpIds: List<String> = emptyList(),
        selectedSkillIds: List<String> = emptyList()
    ) = turnDispatcher.launchSendMessage(
        prompt, attachments, emptyList(), null, null, _activeSessionId.value,
        selectedMcpIds = selectedMcpIds, selectedSkillIds = selectedSkillIds
    )

    fun continueInterrupted(messageId: String) = turnDispatcher.continueInterrupted(messageId)

    fun editAndResend(messageId: String, updatedText: String) {
        val clean = updatedText.trim()
        if (clean.isEmpty()) return
        if (isGenerating.value) {
            showNotice("Yanıt üretimi sürerken mesaj düzenlenemez.", NoticeTone.INFO)
            return
        }
        val list = _messages.value
        val idx = list.indexOfFirst { it.id == messageId && it.role == MessageRole.USER }
        if (idx < 0) return
        _messages.value = list.take(idx)
        turnDispatcher.launchSendMessage(clean, emptyList(), list[idx].attachments, list[idx].createdAt, list)
    }

    fun regenerateLast() {
        if (isGenerating.value) {
            showNotice("Yanıt üretimi sürerken yeniden üretim başlatılamaz.", NoticeTone.INFO)
            return
        }
        val list = _messages.value
        val lastUser = list.lastOrNull { it.role == MessageRole.USER } ?: return
        _messages.value = list.dropLastWhile { it.role == MessageRole.ASSISTANT }.dropLast(1)
        turnDispatcher.launchSendMessage(lastUser.content, emptyList(), lastUser.attachments, lastUser.createdAt, list)
    }

    fun deleteMessage(messageId: String): Boolean {
        if (isGenerating.value) {
            showNotice("Yanıt üretimi sürerken mesaj silinemez", NoticeTone.WARNING)
            return false
        }
        val target = _messages.value.firstOrNull { it.id == messageId } ?: return false
        _messages.value = _messages.value.filterNot { it.id == messageId }
        scope.launch {
            withContext(ioDispatcher) {
                AttachmentProcessor.deleteFiles(target.attachments.map { it.filePath })
                db.deleteMessage(messageId)
            }
        }
        return true
    }

    suspend fun syncProviderModels(provider: ProviderId): Result<Int> = catalog.syncProviderModels(provider)
    fun addCustomModel(model: ModelSpec) = catalog.addCustomModel(model)
    fun deleteCustomModel(provider: ProviderId, modelId: String) {
        val activeKey = settingsStore.settings.value.activeModelId
        if (activeKey == "${provider.name}:$modelId" || activeKey == modelId) {
            settingsStore.update { it.copy(activeModelId = DefaultCatalog.defaultModelForProvider(provider).uniqueKey) }
        }
        catalog.deleteCustomModel(provider, modelId)
    }

    fun upsertMcpServer(server: McpServerConfig, bearerToken: String? = null) = catalog.upsertMcpServer(server, bearerToken)
    fun deleteMcpServer(id: String) = catalog.deleteMcpServer(id)
    fun getMcpToken(serverId: String): String = vault.getMcpToken(serverId)
    fun hasMcpToken(serverId: String): Boolean = vault.hasMcpToken(serverId)
    fun saveMcpToken(serverId: String, token: String) = catalog.saveMcpToken(serverId, token)
    suspend fun discoverMcpServer(server: McpServerConfig, tokenOverride: String? = null): McpDiscoveryResult =
        catalog.discoverMcpServer(server, tokenOverride, forceRefresh = true)

    fun upsertSkill(skill: SkillItem) = catalog.upsertSkill(skill)
    fun deleteSkill(id: String) = catalog.deleteSkill(id)

    fun bindActiveSessionToProject(projectId: String?) {
        _activeProjectId.value = projectId
        val sessionId = _activeSessionId.value ?: return
        val existing = sessionManager.findById(sessionId) ?: return
        val updated = existing.copy(projectId = projectId)
        scope.launch {
            withContext(ioDispatcher) { db.upsertSession(updated) }
            sessionManager.refresh()
        }
    }

    fun loadProjectNotes(projectId: String) = workspaceState.loadNotesForProject(projectId)
    fun upsertProject(project: ProjectItem) = workspaceState.upsertProject(project)
    fun deleteProject(projectId: String) {
        if (_activeProjectId.value == projectId) _activeProjectId.value = null
        workspaceState.deleteProject(projectId) { scope.launch { sessionManager.refresh() } }
    }

    fun upsertProjectNote(note: ProjectNote) = workspaceState.upsertProjectNote(note)
    fun deleteProjectNote(projectId: String, noteId: String) = workspaceState.deleteProjectNote(projectId, noteId)
    fun upsertMemory(memory: MemoryItem) = workspaceState.upsertMemory(memory)
    fun deleteMemory(memoryId: String) = workspaceState.deleteMemory(memoryId)

    fun saveMessageAsProjectNote(projectId: String, title: String, content: String) =
        workspaceState.saveNoteFromMessage(projectId, title, content, clockMs())

    fun saveMessageToMemory(category: MemoryCategory, content: String) =
        workspaceState.saveMemoryFromMessage(category, content, _activeSessionId.value, clockMs())

    fun computeActiveContextBreakdown() = sessionOps.computeBreakdown()
    fun compactActiveSession() = sessionOps.compactActiveSession()
    fun forkSessionFromMessage(messageId: String) = sessionOps.forkFromMessage(messageId)
}
