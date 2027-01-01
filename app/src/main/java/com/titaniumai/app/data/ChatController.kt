package com.titaniumai.app.data

import com.titaniumai.app.ai.AiGateway
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.McpDiscoveryResult
import com.titaniumai.app.ai.McpJsonRpcClient
import com.titaniumai.app.ai.McpSessionManager
import com.titaniumai.app.ai.ToolApprovalDecision
import com.titaniumai.app.ai.ToolApprovalRequest
import com.titaniumai.app.ai.WebSearcher
import com.titaniumai.app.ai.capabilities.ReasoningMode
import com.titaniumai.app.ai.trace.ProcessPhaseResolver
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

class ChatController(
    private val db: ChatStore, private val vault: SecretStore, private val settingsStore: SettingsRepository,
    private val aiClient: AiGateway, private val webSearcher: WebSearcher, private val repoInspector: GitHubRepoInspector,
    mcpClient: McpJsonRpcClient, private val mcpSessionManager: McpSessionManager = McpSessionManager(mcpClient),
    private val commitDrafts: (List<AttachmentItem>) -> List<AttachmentItem> = { it },
    private val cleanupOrphans: (Set<String>) -> Unit = {},
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val notices = NoticeController(scope)
    private val catalog = CatalogManager(db, vault, aiClient, mcpSessionManager, scope, ioDispatcher)
    private val approvals = ToolApprovalCoordinator()
    private val turnExecutor = ChatTurnExecutor(db, vault, aiClient, webSearcher, repoInspector, mcpSessionManager, ioDispatcher, clockMs)
    private val draftStore = ChatDraftStore { paths -> scope.launch(ioDispatcher) { AttachmentProcessor.deleteFiles(paths) } }
    private val sessionManager = ChatSessionManager(db, draftStore, scope, ioDispatcher)

    val sessions: StateFlow<List<ChatSession>> = sessionManager.sessions
    private val _activeSessionId = MutableStateFlow<String?>(null)
    val activeSessionId: StateFlow<String?> = _activeSessionId.asStateFlow()
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()
    val drafts: StateFlow<Map<String, ChatDraft>> = draftStore.drafts
    val customModels: StateFlow<List<ModelSpec>> = catalog.customModels
    val mcpServers: StateFlow<List<McpServerConfig>> = catalog.mcpServers
    val skills: StateFlow<List<SkillItem>> = catalog.skills
    val councils: StateFlow<List<AgentCouncil>> = catalog.councils
    val pendingToolApproval: StateFlow<ToolApprovalRequest?> = approvals.pending
    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()
    val uiNotice: StateFlow<UiNotice?> = notices.uiNotice

    private val generationSeq = AtomicLong(0L)
    private val activeGenerationId = AtomicLong(0L)
    private var activeJob: Job? = null

    init {
        refreshAll(runOrphanCleanup = true)
        scope.launch {
            settingsStore.settings.map { it.activeModelId }.distinctUntilChanged().drop(1)
                .collect { notices.clearForScope(NoticeScope.TURN) }
        }
    }

    fun clearNotice() = notices.clear()
    fun clearNoticesForScope(scope: NoticeScope) = notices.clearForScope(scope)
    fun showNotice(message: String, tone: NoticeTone = NoticeTone.ERROR, scope: NoticeScope = NoticeScope.TURN) = notices.show(message, tone, scope)
    fun draftFor(sessionId: String?): ChatDraft = draftStore.draftFor(sessionId)
    fun updateDraftText(text: String) = draftStore.updateText(_activeSessionId.value, text)
    fun addDraftAttachment(item: AttachmentItem, targetSessionId: String? = _activeSessionId.value) = draftStore.addAttachment(targetSessionId, item)
    fun removeDraftAttachment(item: AttachmentItem) = draftStore.removeAttachment(_activeSessionId.value, item)
    fun selectDraftMcp(serverId: String) = draftStore.addSelectedMcp(_activeSessionId.value, serverId)
    fun removeDraftMcp(serverId: String) = draftStore.removeSelectedMcp(_activeSessionId.value, serverId)
    fun selectDraftSkill(skillId: String) = draftStore.addSelectedSkill(_activeSessionId.value, skillId)
    fun removeDraftSkill(skillId: String) = draftStore.removeSelectedSkill(_activeSessionId.value, skillId)

    fun refreshAll(runOrphanCleanup: Boolean = false) {
        scope.launch {
            sessionManager.refresh(); catalog.refresh()
            if (runOrphanCleanup) withContext(ioDispatcher) { runCatching { cleanupOrphans(db.allReferencedAttachmentPaths()) } }
        }
    }

    fun allModels(): List<ModelSpec> = catalog.allModels()
    fun configuredProviders(): Set<ProviderId> = catalog.configuredProviders()
    fun activeCouncil(): AgentCouncil? = AgentCouncil.findActive(councils.value, settingsStore.settings.value.activeModelId)
    fun activeModel(): ModelSpec = activeCouncil()?.leaderModel(allModels()) ?: DefaultCatalog.resolveModel(allModels(), settingsStore.settings.value.activeModelId)

    fun startNewChat() {
        stopGeneration(); notices.clearForScopes(NoticeScope.TURN, NoticeScope.SESSION)
        if (_activeSessionId.value == null) draftStore.clear(null, deleteDraftFiles = true)
        _activeSessionId.value = null; _messages.value = emptyList()
    }

    fun selectSession(sessionId: String) {
        stopGeneration(); notices.clearForScopes(NoticeScope.TURN, NoticeScope.SESSION)
        _activeSessionId.value = sessionId
        scope.launch {
            val loaded = withContext(ioDispatcher) { db.listMessages(sessionId) }
            if (_activeSessionId.value == sessionId) _messages.value = loaded
        }
    }

    fun togglePinSession(sessionId: String) = sessionManager.togglePin(sessionId)
    fun renameSession(sessionId: String, newTitle: String) = sessionManager.rename(sessionId, newTitle)
    fun commitPendingDelete(sessionId: String) = sessionManager.commitPendingDelete(sessionId)
    fun stageDeleteSession(sessionId: String) = sessionManager.stageDelete(sessionId, _activeSessionId.value == sessionId, _messages.value) {
        stopGeneration(); _activeSessionId.value = null; _messages.value = emptyList()
    }
    fun undoDeleteSession(sessionId: String) {
        var restoredAsActive = false
        val restored = sessionManager.undoDelete(sessionId, _activeSessionId.value) { id, msgs ->
            restoredAsActive = true; _activeSessionId.value = id; _messages.value = msgs
        }
        if (restored && !restoredAsActive) showNotice("Sohbet geri yüklendi", NoticeTone.INFO, NoticeScope.GLOBAL)
    }
    fun deleteSession(sessionId: String) { if (_activeSessionId.value == sessionId) startNewChat(); sessionManager.deleteImmediate(sessionId) }
    fun clearAllChats() { startNewChat(); sessionManager.clearAll() }
    suspend fun searchMatchingSessionIds(query: String): Set<String> = withContext(ioDispatcher) { db.searchSessionIdsByContent(query) }
    suspend fun loadChatsForExport(): List<Pair<ChatSession, List<ChatMessage>>> = withContext(ioDispatcher) {
        val hiddenIds = sessionManager.hiddenSessionIds
        db.listSessions().filterNot { it.id in hiddenIds }.map { it to db.listMessages(it.id) }
    }

    fun stopGeneration() {
        val jobToCancel = activeJob
        activeGenerationId.set(0L); activeJob = null; _isGenerating.value = false
        approvals.cancelPending(); jobToCancel?.cancel()
    }
    fun resolveToolApproval(decision: ToolApprovalDecision) {
        val req = approvals.resolve(decision)
        if (decision == ToolApprovalDecision.TRUST_SERVER && req != null) catalog.trustMcpServer(req.serverId)
    }

    fun sendMessage(prompt: String, attachments: List<AttachmentItem>, selectedMcpIds: List<String> = emptyList(), selectedSkillIds: List<String> = emptyList()) =
        launchSendMessage(prompt, attachments, emptyList(), replaceFromCreatedAt = null, clearDraftKey = _activeSessionId.value, selectedMcpIds = selectedMcpIds, selectedSkillIds = selectedSkillIds)

    private fun launchSendMessage(
        prompt: String, attachments: List<AttachmentItem>, storedToHydrate: List<StoredAttachment>,
        replaceFromCreatedAt: Long?, clearDraftKey: String? = null, shouldClearDraft: Boolean = replaceFromCreatedAt == null,
        selectedMcpIds: List<String> = emptyList(), selectedSkillIds: List<String> = emptyList()
    ) {
        val cleanText = prompt.trim()
        if (cleanText.isEmpty() && attachments.isEmpty() && storedToHydrate.isEmpty()) return
        if (_isGenerating.value) { showNotice("Yanıt üretimi sürüyor. Yeni mesaj göndermeden önce mevcut yanıtı durdurun.", NoticeTone.INFO); return }
        val settings = settingsStore.settings.value
        val available = allModels()
        val council = AgentCouncil.findActive(councils.value, settings.activeModelId)
        val model = council?.leaderModel(available) ?: DefaultCatalog.resolveModel(available, settings.activeModelId)
        val supportsVision = council?.supportsVision(available) ?: model.supportsVision
        val displayLabel = council?.displayChipName ?: model.displayName
        val hasImage = attachments.any { it.isImage } || storedToHydrate.any { it.mimeType.startsWith("image/", ignoreCase = true) }
        if (hasImage && !supportsVision) { showNotice("$displayLabel görsel desteklemiyor. Görsel göndermek için Vision destekli bir model seçin.", NoticeTone.ERROR); return }
        notices.clearForScope(NoticeScope.TURN)
        if (shouldClearDraft) draftStore.clear(clearDraftKey, deleteDraftFiles = false)

        val nowMs = clockMs()
        val existingSession = _activeSessionId.value?.let { sessionManager.findById(it) }
        val sessionToSave = existingSession?.copy(updatedAt = nowMs) ?: ChatSession(
            id = _activeSessionId.value ?: UUID.randomUUID().toString(),
            title = cleanText.ifBlank { attachments.firstOrNull()?.name ?: storedToHydrate.firstOrNull()?.name ?: "Yeni Sohbet" }.take(44),
            updatedAt = nowMs
        )
        val sessionId = sessionToSave.id
        if (_activeSessionId.value == null) { _activeSessionId.value = sessionId; sessionManager.prependOptimistic(sessionToSave) }

        val initialStored = storedToHydrate.ifEmpty { attachments.mapNotNull { it.toStored() } }
        val namesList = if (attachments.isNotEmpty()) attachments.map { it.name } else storedToHydrate.map { it.name }
        val userMsg = ChatMessage(sessionId = sessionId, role = MessageRole.USER, content = cleanText.ifBlank { "Ekli içerikleri incele." }, attachmentNames = namesList, attachments = initialStored, createdAt = nowMs)
        val detectedRepo = repoInspector.detectRepoRef(cleanText)
        val activeMcps = mcpServers.value.filter { it.enabled }
        val initEffort = if (model.reasoningCapabilities.mode == ReasoningMode.NONE) ReasoningEffort.OFF else settings.reasoningEffort
        val assistantMsg = ChatMessage(sessionId = sessionId, role = MessageRole.ASSISTANT, content = "", activePhase = ProcessPhaseResolver.resolve(initEffort, 0, false, false, false, false), modelName = displayLabel, createdAt = nowMs + 1)
        val baseHistory = _messages.value
        _messages.value = baseHistory + userMsg + assistantMsg

        startTrackedGeneration {
            val (persistedUser, refreshedSessions, preloadedForUser) = withContext(ioDispatcher) {
                val committed = if (attachments.isNotEmpty()) commitDrafts(attachments) else emptyList()
                val finalUser = userMsg.copy(attachments = if (committed.isNotEmpty()) committed.mapNotNull { it.toStored() } else initialStored)
                if (replaceFromCreatedAt != null) db.replaceMessagesFrom(sessionId, replaceFromCreatedAt, finalUser, sessionToSave)
                else db.saveTurnStart(sessionToSave, finalUser)
                Triple(finalUser, sessionManager.loadVisibleSessionsRaw(), committed.ifEmpty { storedToHydrate.mapNotNull { AttachmentProcessor.hydrate(it) } })
            }
            if (persistedUser != userMsg) updateMessageInList(persistedUser)
            sessionManager.setSessions(refreshedSessions)
            turnExecutor.executeTurn(
                TurnExecutionRequest(
                    model = model, settings = settings, activeSkills = skills.value.filter { it.enabled }, activeMcpServers = activeMcps,
                    historyForModel = baseHistory + persistedUser, targetAssistant = assistantMsg,
                    preloadedAttachments = if (preloadedForUser.isEmpty()) emptyMap() else mapOf(persistedUser.id to preloadedForUser),
                    detectedRepo = detectedRepo, isContinuation = false, explicitMcpIds = selectedMcpIds, explicitSkillIds = selectedSkillIds,
                    activeCouncil = council, availableModels = available,
                    onUpdate = { snap -> scope.launch { updateMessageInList(snap) } },
                    onDiscard = { msgId -> scope.launch { removeMessageFromList(msgId) } },
                    onNotice = { msg, tone, nScope -> scope.launch { showNotice(msg, tone, nScope) } },
                    onApprovalRequired = { req -> approvals.request(req) }
                )
            )
            catalog.refreshMcpServers()
        }
    }

    fun continueInterrupted(messageId: String) {
        if (_isGenerating.value) { showNotice("Yanıt üretimi sürüyor. Devam etmeden önce mevcut yanıtı durdurun.", NoticeTone.INFO); return }
        val list = _messages.value
        val idx = list.indexOfFirst { it.id == messageId && it.role == MessageRole.ASSISTANT }
        if (idx < 0) return
        notices.clearForScope(NoticeScope.TURN)
        val partialMsg = list[idx]; val preceding = list.take(idx)
        val detectedRepo = preceding.asReversed().firstNotNullOfOrNull { if (it.role == MessageRole.USER) repoInspector.detectRepoRef(it.content) else null }
        val lastUser = preceding.lastOrNull { it.role == MessageRole.USER }
        val settings = settingsStore.settings.value; val available = allModels()
        val model = activeCouncil()?.leaderModel(available) ?: DefaultCatalog.resolveModel(available, settings.activeModelId)
        val initEffort = if (model.reasoningCapabilities.mode == ReasoningMode.NONE) ReasoningEffort.OFF else settings.reasoningEffort
        val initPhase = ProcessPhaseResolver.resolve(initEffort, 0, partialMsg.thinking.isNotBlank(), partialMsg.traceSteps.isNotEmpty() || partialMsg.searchTrace.isNotBlank(), false, false)
        val resuming = partialMsg.copy(activePhase = initPhase, isInterrupted = false, isTruncated = false, isError = false, errorMessage = "")
        updateMessageInList(resuming)
        val promptText = if (partialMsg.isTruncated) "Önceki yanıt maksimum uzunluk sınırına ulaştığı için kesildi. Tekrar etmeden kaldığın yerden doğrudan devam et." else "Önceki yanıt yarıda kesildi. Tekrar etmeden kaldığın yerden doğrudan devam et."
        val historyForModel = list.take(idx + 1) + ChatMessage(sessionId = partialMsg.sessionId, role = MessageRole.USER, content = promptText, createdAt = clockMs())
        startTrackedGeneration {
            val preloaded = if (lastUser != null && lastUser.attachments.isNotEmpty()) {
                withContext(ioDispatcher) { lastUser.attachments.mapNotNull { AttachmentProcessor.hydrate(it) }.takeIf { it.isNotEmpty() }?.let { mapOf(lastUser.id to it) }.orEmpty() }
            } else emptyMap()
            turnExecutor.executeTurn(
                TurnExecutionRequest(
                    model = model, settings = settings, activeSkills = skills.value.filter { it.enabled }, activeMcpServers = mcpServers.value.filter { it.enabled },
                    historyForModel = historyForModel, targetAssistant = resuming, preloadedAttachments = preloaded, detectedRepo = detectedRepo,
                    isContinuation = true, availableModels = available,
                    onUpdate = { snap -> scope.launch { updateMessageInList(snap) } },
                    onNotice = { msg, tone, nScope -> scope.launch { showNotice(msg, tone, nScope) } }, onApprovalRequired = { req -> approvals.request(req) }
                )
            )
        }
    }

    fun editAndResend(messageId: String, updatedText: String) {
        val clean = updatedText.trim(); if (clean.isEmpty()) return
        if (_isGenerating.value) { showNotice("Yanıt üretimi sürerken mesaj düzenlenemez.", NoticeTone.INFO); return }
        val list = _messages.value; val idx = list.indexOfFirst { it.id == messageId && it.role == MessageRole.USER }; if (idx < 0) return
        _messages.value = list.take(idx)
        launchSendMessage(clean, emptyList(), list[idx].attachments, replaceFromCreatedAt = list[idx].createdAt)
    }

    fun regenerateLast() {
        if (_isGenerating.value) { showNotice("Yanıt üretimi sürerken yeniden üretim başlatılamaz.", NoticeTone.INFO); return }
        val list = _messages.value; val lastUser = list.lastOrNull { it.role == MessageRole.USER } ?: return
        _messages.value = list.dropLastWhile { it.role == MessageRole.ASSISTANT }.dropLast(1)
        launchSendMessage(lastUser.content, emptyList(), lastUser.attachments, replaceFromCreatedAt = lastUser.createdAt)
    }

    fun deleteMessage(messageId: String): Boolean {
        if (_isGenerating.value) { showNotice("Yanıt üretimi sürerken mesaj silinemez", NoticeTone.WARNING); return false }
        val target = _messages.value.firstOrNull { it.id == messageId } ?: return false
        _messages.value = _messages.value.filterNot { it.id == messageId }
        scope.launch { withContext(ioDispatcher) { AttachmentProcessor.deleteFiles(target.attachments.map { it.filePath }); db.deleteMessage(messageId) } }
        return true
    }

    suspend fun syncProviderModels(provider: ProviderId): Result<Int> = catalog.syncProviderModels(provider)
    fun addCustomModel(model: ModelSpec) = catalog.addCustomModel(model)
    fun deleteCustomModel(provider: ProviderId, modelId: String) {
        val activeKey = settingsStore.settings.value.activeModelId
        if (activeKey == "${provider.name}:$modelId" || activeKey == modelId) settingsStore.update { it.copy(activeModelId = DefaultCatalog.defaultModelForProvider(provider).uniqueKey) }
        catalog.deleteCustomModel(provider, modelId)
    }
    fun upsertCouncil(council: AgentCouncil) = catalog.upsertCouncil(council)
    fun selectCouncil(councilId: String) = settingsStore.update { it.copy(activeModelId = "${AgentCouncil.COUNCIL_KEY_PREFIX}$councilId") }
    fun deleteCouncil(id: String) {
        if (AgentCouncil.extractCouncilId(settingsStore.settings.value.activeModelId) == id) {
            settingsStore.update { it.copy(activeModelId = DefaultCatalog.models.first().uniqueKey) }
        }
        catalog.deleteCouncil(id)
    }
    fun upsertMcpServer(server: McpServerConfig, bearerToken: String? = null) = catalog.upsertMcpServer(server, bearerToken)
    fun deleteMcpServer(id: String) = catalog.deleteMcpServer(id)
    fun getMcpToken(serverId: String): String = vault.getMcpToken(serverId)
    fun hasMcpToken(serverId: String): Boolean = vault.hasMcpToken(serverId)
    fun saveMcpToken(serverId: String, token: String) = catalog.saveMcpToken(serverId, token)
    suspend fun discoverMcpServer(server: McpServerConfig, tokenOverride: String? = null): McpDiscoveryResult = catalog.discoverMcpServer(server, tokenOverride, forceRefresh = true)
    fun upsertSkill(skill: SkillItem) = catalog.upsertSkill(skill)
    fun deleteSkill(id: String) = catalog.deleteSkill(id)

    private fun startTrackedGeneration(block: suspend () -> Unit) {
        val myId = generationSeq.incrementAndGet(); activeGenerationId.set(myId); _isGenerating.value = true
        val job = scope.launch {
            try { block() } finally { if (activeGenerationId.compareAndSet(myId, 0L)) { activeJob = null; _isGenerating.value = false } }
        }
        if (activeGenerationId.get() == myId) activeJob = job
    }
    private fun updateMessageInList(updated: ChatMessage) { _messages.value = _messages.value.map { if (it.id == updated.id) updated else it } }
    private fun removeMessageFromList(messageId: String) { _messages.value = _messages.value.filterNot { it.id == messageId } }
}
