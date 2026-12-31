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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

class ChatController(
    private val db: ChatStore,
    private val vault: SecretStore,
    private val settingsStore: SettingsRepository,
    private val aiClient: AiGateway,
    private val webSearcher: WebSearcher,
    private val repoInspector: GitHubRepoInspector,
    mcpClient: McpJsonRpcClient,
    private val mcpSessionManager: McpSessionManager = McpSessionManager(mcpClient),
    private val commitDrafts: (List<AttachmentItem>) -> List<AttachmentItem> = { it },
    private val cleanupOrphans: (Set<String>) -> Unit = {},
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val catalog = CatalogManager(db, vault, aiClient, mcpSessionManager, scope, ioDispatcher)
    private val approvals = ToolApprovalCoordinator()
    private val turnExecutor = ChatTurnExecutor(
        db, vault, aiClient, webSearcher, repoInspector, mcpSessionManager, ioDispatcher, clockMs
    )

    private val _sessions = MutableStateFlow<List<ChatSession>>(emptyList())
    val sessions: StateFlow<List<ChatSession>> = _sessions.asStateFlow()

    private val _activeSessionId = MutableStateFlow<String?>(null)
    val activeSessionId: StateFlow<String?> = _activeSessionId.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    val customModels: StateFlow<List<ModelSpec>> = catalog.customModels
    val mcpServers: StateFlow<List<McpServerConfig>> = catalog.mcpServers
    val skills: StateFlow<List<SkillItem>> = catalog.skills
    val pendingToolApproval: StateFlow<ToolApprovalRequest?> = approvals.pending

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private val generationSeq = AtomicLong(0L)
    private val activeGenerationId = AtomicLong(0L)
    private var activeJob: Job? = null

    init {
        refreshAll(runOrphanCleanup = true)
    }

    fun clearNotice() { _notice.value = null }
    fun showNotice(message: String) { _notice.value = message }

    fun refreshAll(runOrphanCleanup: Boolean = false) {
        scope.launch {
            _sessions.value = withContext(ioDispatcher) { db.listSessions() }
            catalog.refresh()
            if (runOrphanCleanup) {
                withContext(ioDispatcher) {
                    try { cleanupOrphans(db.allReferencedAttachmentPaths()) } catch (_: Throwable) {}
                }
            }
        }
    }

    fun allModels(): List<ModelSpec> = catalog.allModels()
    fun activeModel(): ModelSpec = DefaultCatalog.resolveModel(allModels(), settingsStore.settings.value.activeModelId)

    fun startNewChat() {
        stopGeneration()
        _activeSessionId.value = null
        _messages.value = emptyList()
    }

    fun selectSession(sessionId: String) {
        stopGeneration()
        _activeSessionId.value = sessionId
        scope.launch { _messages.value = withContext(ioDispatcher) { db.listMessages(sessionId) } }
    }

    fun deleteSession(sessionId: String) {
        if (_activeSessionId.value == sessionId) startNewChat()
        scope.launch {
            withContext(ioDispatcher) { db.deleteSession(sessionId) }
            _sessions.value = withContext(ioDispatcher) { db.listSessions() }
        }
    }

    fun clearAllChats() {
        startNewChat()
        scope.launch {
            withContext(ioDispatcher) { db.clearAllChats() }
            _sessions.value = emptyList()
        }
    }

    suspend fun searchMatchingSessionIds(query: String): Set<String> =
        withContext(ioDispatcher) { db.searchSessionIdsByContent(query) }

    suspend fun loadChatsForExport(): List<Pair<ChatSession, List<ChatMessage>>> =
        withContext(ioDispatcher) { db.listSessions().map { it to db.listMessages(it.id) } }

    fun stopGeneration() {
        val jobToCancel = activeJob
        activeGenerationId.set(0L)
        activeJob = null
        _isGenerating.value = false
        approvals.cancelPending()
        jobToCancel?.cancel()
    }

    fun resolveToolApproval(decision: ToolApprovalDecision) {
        val req = approvals.resolve(decision)
        if (decision == ToolApprovalDecision.TRUST_SERVER && req != null) {
            catalog.trustMcpServer(req.serverId)
        }
    }

    fun sendMessage(prompt: String, attachments: List<AttachmentItem>) {
        launchSendMessage(prompt, attachments, emptyList(), replaceFromCreatedAt = null)
    }

    private fun launchSendMessage(
        prompt: String,
        attachments: List<AttachmentItem>,
        storedToHydrate: List<StoredAttachment>,
        replaceFromCreatedAt: Long?
    ) {
        val cleanText = prompt.trim()
        if (cleanText.isEmpty() && attachments.isEmpty() && storedToHydrate.isEmpty()) return
        if (_isGenerating.value) {
            _notice.value = "Yanıt üretimi sürüyor. Yeni mesaj göndermeden önce mevcut yanıtı durdurun."
            return
        }

        val settings = settingsStore.settings.value
        val model = activeModel()
        val hasImage = attachments.any { it.isImage } ||
            storedToHydrate.any { it.mimeType.startsWith("image/", ignoreCase = true) }
        if (hasImage && !model.supportsVision) {
            _notice.value = "${model.displayName} görsel desteklemiyor. Görsel göndermek için Vision destekli bir model seçin."
            return
        }

        val nowMs = clockMs()
        val existingSession = _activeSessionId.value?.let { sid -> _sessions.value.firstOrNull { it.id == sid } }
        val sessionToSave = existingSession?.copy(updatedAt = nowMs) ?: ChatSession(
            id = _activeSessionId.value ?: UUID.randomUUID().toString(),
            title = cleanText.ifBlank {
                attachments.firstOrNull()?.name ?: storedToHydrate.firstOrNull()?.name ?: "Yeni Sohbet"
            }.take(44),
            updatedAt = nowMs
        )
        val sessionId = sessionToSave.id
        if (_activeSessionId.value == null) {
            _activeSessionId.value = sessionId
            _sessions.value = listOf(sessionToSave) + _sessions.value
        }

        val initialStored = storedToHydrate.ifEmpty { attachments.mapNotNull { it.toStored() } }
        val namesList = if (attachments.isNotEmpty()) attachments.map { it.name } else storedToHydrate.map { it.name }
        val userMsg = ChatMessage(
            sessionId = sessionId,
            role = MessageRole.USER,
            content = cleanText.ifBlank { "Ekli içerikleri incele." },
            attachmentNames = namesList,
            attachments = initialStored,
            createdAt = nowMs
        )
        val detectedRepo = repoInspector.detectRepoRef(cleanText)
        val activeMcps = if (settings.mcpSkillsEnabled) mcpServers.value.filter { it.enabled } else emptyList()
        val needsResearch = settings.webSearchEnabled || detectedRepo != null || activeMcps.isNotEmpty()
        val assistantMsg = ChatMessage(
            sessionId = sessionId,
            role = MessageRole.ASSISTANT,
            content = "",
            activePhase = if (needsResearch) ProcessPhase.SEARCHING else ProcessPhase.THINKING,
            modelName = model.displayName,
            createdAt = nowMs + 1
        )

        val baseHistory = _messages.value
        _messages.value = baseHistory + userMsg + assistantMsg

        startTrackedGeneration {
            val (persistedUser, refreshedSessions, preloadedForUser) = withContext(ioDispatcher) {
                val committed = if (attachments.isNotEmpty()) commitDrafts(attachments) else emptyList()
                val finalStored = if (committed.isNotEmpty()) committed.mapNotNull { it.toStored() } else initialStored
                val finalUser = userMsg.copy(attachments = finalStored)
                if (replaceFromCreatedAt != null) {
                    db.replaceMessagesFrom(sessionId, replaceFromCreatedAt, finalUser, sessionToSave)
                } else {
                    db.saveTurnStart(sessionToSave, finalUser)
                }
                val hydrated = committed.ifEmpty { storedToHydrate.mapNotNull { AttachmentProcessor.hydrate(it) } }
                Triple(finalUser, db.listSessions(), hydrated)
            }
            if (persistedUser != userMsg) updateMessageInList(persistedUser)
            _sessions.value = refreshedSessions

            turnExecutor.executeTurn(
                model = model,
                settings = settings,
                activeSkills = skills.value.filter { it.enabled },
                activeMcpServers = activeMcps,
                historyForModel = baseHistory + persistedUser,
                targetAssistant = assistantMsg,
                preloadedAttachments = if (preloadedForUser.isEmpty()) emptyMap() else mapOf(persistedUser.id to preloadedForUser),
                detectedRepo = detectedRepo,
                isContinuation = false,
                onUpdate = { snap -> scope.launch { updateMessageInList(snap) } },
                onDiscard = { msgId -> scope.launch { removeMessageFromList(msgId) } },
                onNotice = { msg -> scope.launch { _notice.value = msg } },
                onApprovalRequired = { req -> approvals.request(req) }
            )
            catalog.refreshMcpServers()
        }
    }

    fun continueInterrupted(messageId: String) {
        if (_isGenerating.value) {
            _notice.value = "Yanıt üretimi sürüyor. Devam etmeden önce mevcut yanıtı durdurun."
            return
        }
        val list = _messages.value
        val idx = list.indexOfFirst { it.id == messageId && it.role == MessageRole.ASSISTANT }
        if (idx < 0) return
        val partialMsg = list[idx]
        val resuming = partialMsg.copy(
            activePhase = ProcessPhase.THINKING, isInterrupted = false, isTruncated = false, isError = false, errorMessage = ""
        )
        updateMessageInList(resuming)
        val promptText = if (partialMsg.isTruncated) {
            "Önceki yanıt maksimum uzunluk sınırına ulaştığı için kesildi. Tekrar etmeden kaldığın yerden doğrudan devam et."
        } else {
            "Önceki yanıt yarıda kesildi. Tekrar etmeden kaldığın yerden doğrudan devam et."
        }
        val historyForModel = list.take(idx + 1) + ChatMessage(sessionId = partialMsg.sessionId, role = MessageRole.USER, content = promptText, createdAt = clockMs())
        val settings = settingsStore.settings.value
        val model = activeModel()

        startTrackedGeneration {
            turnExecutor.executeTurn(
                model = model,
                settings = settings,
                activeSkills = skills.value.filter { it.enabled },
                activeMcpServers = emptyList(),
                historyForModel = historyForModel,
                targetAssistant = resuming,
                preloadedAttachments = emptyMap(),
                detectedRepo = null,
                isContinuation = true,
                onUpdate = { snap -> scope.launch { updateMessageInList(snap) } }
            )
        }
    }

    fun editAndResend(messageId: String, updatedText: String) {
        val clean = updatedText.trim()
        if (clean.isEmpty()) return
        if (_isGenerating.value) { _notice.value = "Yanıt üretimi sürerken mesaj düzenlenemez."; return }
        val list = _messages.value
        val idx = list.indexOfFirst { it.id == messageId && it.role == MessageRole.USER }
        if (idx < 0) return
        val target = list[idx]
        _messages.value = list.take(idx)
        launchSendMessage(clean, emptyList(), target.attachments, replaceFromCreatedAt = target.createdAt)
    }

    fun regenerateLast() {
        if (_isGenerating.value) { _notice.value = "Yanıt üretimi sürerken yeniden üretim başlatılamaz."; return }
        val list = _messages.value
        val lastUser = list.lastOrNull { it.role == MessageRole.USER } ?: return
        _messages.value = list.dropLastWhile { it.role == MessageRole.ASSISTANT }.dropLast(1)
        launchSendMessage(lastUser.content, emptyList(), lastUser.attachments, replaceFromCreatedAt = lastUser.createdAt)
    }

    fun deleteMessage(messageId: String) {
        if (_isGenerating.value) return
        val target = _messages.value.firstOrNull { it.id == messageId } ?: return
        _messages.value = _messages.value.filterNot { it.id == messageId }
        scope.launch {
            withContext(ioDispatcher) {
                AttachmentProcessor.deleteFiles(target.attachments.map { it.filePath })
                db.deleteMessage(messageId)
            }
        }
    }

    suspend fun syncProviderModels(provider: ProviderId): Result<Int> = catalog.syncProviderModels(provider)
    fun addCustomModel(model: ModelSpec) = catalog.addCustomModel(model)
    fun deleteCustomModel(provider: ProviderId, modelId: String) = catalog.deleteCustomModel(provider, modelId)
    fun upsertMcpServer(server: McpServerConfig, bearerToken: String? = null) = catalog.upsertMcpServer(server, bearerToken)
    fun deleteMcpServer(id: String) = catalog.deleteMcpServer(id)
    fun getMcpToken(serverId: String): String = vault.getMcpToken(serverId)
    fun hasMcpToken(serverId: String): Boolean = vault.hasMcpToken(serverId)
    fun saveMcpToken(serverId: String, token: String) = catalog.saveMcpToken(serverId, token)
    suspend fun discoverMcpServer(server: McpServerConfig, tokenOverride: String? = null): McpDiscoveryResult =
        catalog.discoverMcpServer(server, tokenOverride, forceRefresh = true)
    fun upsertSkill(skill: SkillItem) = catalog.upsertSkill(skill)
    fun deleteSkill(id: String) = catalog.deleteSkill(id)

    private fun startTrackedGeneration(block: suspend () -> Unit) {
        val myId = generationSeq.incrementAndGet()
        activeGenerationId.set(myId)
        _isGenerating.value = true
        val job = scope.launch {
            try {
                block()
            } finally {
                if (activeGenerationId.compareAndSet(myId, 0L)) {
                    activeJob = null
                    _isGenerating.value = false
                }
            }
        }
        if (activeGenerationId.get() == myId) activeJob = job
    }

    private fun updateMessageInList(updated: ChatMessage) {
        _messages.value = _messages.value.map { if (it.id == updated.id) updated else it }
    }

    private fun removeMessageFromList(messageId: String) {
        _messages.value = _messages.value.filterNot { it.id == messageId }
    }
}
