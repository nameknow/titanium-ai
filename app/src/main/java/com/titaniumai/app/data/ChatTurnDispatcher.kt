package com.titaniumai.app.data

import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.capabilities.ReasoningMode
import com.titaniumai.app.ai.trace.ProcessPhaseResolver
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Coordinates turn setup, deferred lossless commit/rollback for edit/regenerate,
 * and interrupted-reply continuation on behalf of ChatController.
 */
internal class ChatTurnDispatcher(
    private val db: ChatStore,
    private val settingsStore: SettingsRepository,
    private val repoInspector: GitHubRepoInspector,
    private val catalog: CatalogManager,
    private val approvals: ToolApprovalCoordinator,
    private val turnExecutor: ChatTurnExecutor,
    private val draftStore: ChatDraftStore,
    private val sessionManager: ChatSessionManager,
    private val generationTracker: SessionGenerationTracker,
    private val workspaceState: WorkspaceStateManager,
    private val commitDrafts: (List<AttachmentItem>) -> List<AttachmentItem>,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val clockMs: () -> Long,
    private val getActiveSessionId: () -> String?,
    private val setActiveSessionId: (String?) -> Unit,
    private val getPendingProjectId: () -> String?,
    private val getMessages: () -> List<ChatMessage>,
    private val setMessages: (List<ChatMessage>) -> Unit,
    private val clearTurnNotices: () -> Unit,
    private val showNotice: (String, NoticeTone, NoticeScope) -> Unit
) {
    fun launchSendMessage(
        prompt: String,
        attachments: List<AttachmentItem>,
        storedToHydrate: List<StoredAttachment>,
        replaceFromCreatedAt: Long?,
        rollbackMessages: List<ChatMessage>?,
        clearDraftKey: String? = null,
        shouldClearDraft: Boolean = replaceFromCreatedAt == null,
        selectedMcpIds: List<String> = emptyList(),
        selectedSkillIds: List<String> = emptyList()
    ) {
        val cleanText = prompt.trim()
        if (cleanText.isEmpty() && attachments.isEmpty() && storedToHydrate.isEmpty()) return
        val currentSessionId = getActiveSessionId()
        if (generationTracker.isSessionGenerating(currentSessionId)) {
            showNotice("Yanıt üretimi sürüyor. Yeni mesaj göndermeden önce mevcut yanıtı durdurun.", NoticeTone.INFO, NoticeScope.TURN)
            return
        }
        val settings = settingsStore.settings.value
        val available = catalog.allModels()
        val model = DefaultCatalog.resolveModel(available, settings.activeModelId)
        val hasImage = attachments.any { it.isImage } ||
            storedToHydrate.any { it.mimeType.startsWith("image/", ignoreCase = true) }
        if (hasImage && !model.supportsVision) {
            showNotice(
                "${model.displayName} görsel desteklemiyor. Görsel göndermek için Vision destekli bir model seçin.",
                NoticeTone.ERROR,
                NoticeScope.TURN
            )
            return
        }
        clearTurnNotices()
        if (shouldClearDraft) draftStore.clear(clearDraftKey, deleteDraftFiles = false)

        val nowMs = clockMs()
        val existingSession = currentSessionId?.let { sessionManager.findById(it) }
        val sessionToSave = existingSession?.copy(updatedAt = nowMs) ?: ChatSession(
            id = currentSessionId ?: UUID.randomUUID().toString(),
            title = cleanText.ifBlank {
                attachments.firstOrNull()?.name ?: storedToHydrate.firstOrNull()?.name ?: "Yeni Sohbet"
            }.take(44),
            updatedAt = nowMs,
            projectId = getPendingProjectId()
        )
        val sessionId = sessionToSave.id
        if (getActiveSessionId() == null) {
            setActiveSessionId(sessionId)
            sessionManager.prependOptimistic(sessionToSave)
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
        val activeMcps = catalog.mcpServers.value.filter { it.enabled }
        val initEffort = if (model.reasoningCapabilities.mode == ReasoningMode.NONE) ReasoningEffort.OFF else settings.reasoningEffort
        val assistantMsg = ChatMessage(
            sessionId = sessionId,
            role = MessageRole.ASSISTANT,
            content = "",
            activePhase = ProcessPhaseResolver.resolve(initEffort, 0, false, false, false, false),
            modelName = model.displayName,
            createdAt = nowMs + 1
        )
        val baseHistory = getMessages()
        generationTracker.setMessages(sessionId, baseHistory + userMsg + assistantMsg, getActiveSessionId(), setMessages)

        generationTracker.start(sessionId, getActiveSessionId) {
            val (persistedUser, refreshedSessions, preloadedForUser) = withContext(ioDispatcher) {
                val committed = if (attachments.isNotEmpty()) commitDrafts(attachments) else emptyList()
                val finalUser = userMsg.copy(
                    attachments = if (committed.isNotEmpty()) committed.mapNotNull { it.toStored() } else initialStored
                )
                if (replaceFromCreatedAt == null) db.saveTurnStart(sessionToSave, finalUser)
                Triple(
                    finalUser,
                    sessionManager.loadVisibleSessionsRaw(),
                    committed.ifEmpty { storedToHydrate.mapNotNull { AttachmentProcessor.hydrate(it) } }
                )
            }
            if (persistedUser != userMsg) {
                generationTracker.updateMessage(sessionId, persistedUser, getActiveSessionId(), getMessages(), setMessages)
            }
            sessionManager.setSessions(refreshedSessions)

            val (activeProject, projectNotes) = workspaceState.loadProjectContext(sessionToSave.projectId)
            val activeMemories = workspaceState.loadEnabledMemories()

            val deferredCommit: (suspend () -> Unit)? = replaceFromCreatedAt?.let { fromTs ->
                {
                    val updatedSessions = withContext(ioDispatcher) {
                        db.replaceMessagesFrom(sessionId, fromTs, persistedUser, sessionToSave)
                        sessionManager.loadVisibleSessionsRaw()
                    }
                    sessionManager.setSessions(updatedSessions)
                }
            }
            val rollbackCallback: (() -> Unit)? = rollbackMessages?.let { prev ->
                { scope.launch { generationTracker.setMessages(sessionId, prev, getActiveSessionId(), setMessages) } }
            }

            turnExecutor.executeTurn(
                TurnExecutionRequest(
                    model = model,
                    settings = settings,
                    activeSkills = catalog.skills.value.filter { it.enabled },
                    activeMcpServers = activeMcps,
                    historyForModel = baseHistory + persistedUser,
                    targetAssistant = assistantMsg,
                    preloadedAttachments = if (preloadedForUser.isEmpty()) emptyMap() else mapOf(persistedUser.id to preloadedForUser),
                    detectedRepo = detectedRepo,
                    isContinuation = false,
                    explicitMcpIds = selectedMcpIds,
                    explicitSkillIds = selectedSkillIds,
                    availableModels = available,
                    activeProject = activeProject,
                    activeProjectNotes = projectNotes,
                    activeMemories = activeMemories,
                    sessionSummary = sessionToSave.summaryText,
                    summaryCutoffCreatedAt = sessionToSave.summaryCutoffCreatedAt,
                    onUpdate = { snap ->
                        scope.launch {
                            generationTracker.updateMessage(sessionId, snap, getActiveSessionId(), getMessages(), setMessages)
                        }
                    },
                    onDiscard = { msgId ->
                        scope.launch {
                            generationTracker.removeMessage(sessionId, msgId, getActiveSessionId(), getMessages(), setMessages)
                        }
                    },
                    onNotice = { msg, tone, nScope -> scope.launch { showNotice(msg, tone, nScope) } },
                    onApprovalRequired = { req -> approvals.request(req) },
                    onFirstStreamCommit = deferredCommit,
                    onRollbackBeforeCommit = rollbackCallback
                )
            )
            catalog.refreshMcpServers()
        }
    }

    fun continueInterrupted(messageId: String) {
        val sessionId = getActiveSessionId() ?: return
        if (generationTracker.isSessionGenerating(sessionId)) {
            showNotice("Yanıt üretimi sürüyor. Devam etmeden önce mevcut yanıtı durdurun.", NoticeTone.INFO, NoticeScope.TURN)
            return
        }
        val list = getMessages()
        val idx = list.indexOfFirst { it.id == messageId && it.role == MessageRole.ASSISTANT }
        if (idx < 0) return
        clearTurnNotices()
        val partialMsg = list[idx]
        val preceding = list.take(idx)
        val detectedRepo = preceding.asReversed().firstNotNullOfOrNull {
            if (it.role == MessageRole.USER) repoInspector.detectRepoRef(it.content) else null
        }
        val lastUser = preceding.lastOrNull { it.role == MessageRole.USER }
        val settings = settingsStore.settings.value
        val available = catalog.allModels()
        val model = DefaultCatalog.resolveModel(available, settings.activeModelId)
        val initEffort = if (model.reasoningCapabilities.mode == ReasoningMode.NONE) ReasoningEffort.OFF else settings.reasoningEffort
        val initPhase = ProcessPhaseResolver.resolve(
            initEffort,
            0,
            partialMsg.thinking.isNotBlank(),
            partialMsg.traceSteps.isNotEmpty() || partialMsg.searchTrace.isNotBlank(),
            false,
            false
        )
        val resuming = partialMsg.copy(
            activePhase = initPhase,
            isInterrupted = false,
            isTruncated = false,
            isError = false,
            errorMessage = ""
        )
        generationTracker.setMessages(
            sessionId,
            list.map { if (it.id == resuming.id) resuming else it },
            getActiveSessionId(),
            setMessages
        )
        val promptText = if (partialMsg.isTruncated) {
            "Önceki yanıt maksimum uzunluk sınırına ulaştığı için kesildi. Tekrar etmeden kaldığın yerden doğrudan devam et."
        } else {
            "Önceki yanıt yarıda kesildi. Tekrar etmeden kaldığın yerden doğrudan devam et."
        }
        val historyForModel = list.take(idx + 1) + ChatMessage(
            sessionId = partialMsg.sessionId,
            role = MessageRole.USER,
            content = promptText,
            createdAt = clockMs()
        )
        generationTracker.start(sessionId, getActiveSessionId) {
            val preloaded = if (lastUser != null && lastUser.attachments.isNotEmpty()) {
                withContext(ioDispatcher) {
                    lastUser.attachments.mapNotNull { AttachmentProcessor.hydrate(it) }
                        .takeIf { it.isNotEmpty() }
                        ?.let { mapOf(lastUser.id to it) }
                        .orEmpty()
                }
            } else emptyMap()
            val existingSession = sessionManager.findById(sessionId)
            val (activeProject, projectNotes) = workspaceState.loadProjectContext(
                existingSession?.projectId ?: getPendingProjectId()
            )
            val activeMemories = workspaceState.loadEnabledMemories()
            turnExecutor.executeTurn(
                TurnExecutionRequest(
                    model = model,
                    settings = settings,
                    activeSkills = catalog.skills.value.filter { it.enabled },
                    activeMcpServers = catalog.mcpServers.value.filter { it.enabled },
                    historyForModel = historyForModel,
                    targetAssistant = resuming,
                    preloadedAttachments = preloaded,
                    detectedRepo = detectedRepo,
                    isContinuation = true,
                    availableModels = available,
                    activeProject = activeProject,
                    activeProjectNotes = projectNotes,
                    activeMemories = activeMemories,
                    sessionSummary = existingSession?.summaryText.orEmpty(),
                    summaryCutoffCreatedAt = existingSession?.summaryCutoffCreatedAt ?: 0L,
                    onUpdate = { snap ->
                        scope.launch {
                            generationTracker.updateMessage(sessionId, snap, getActiveSessionId(), getMessages(), setMessages)
                        }
                    },
                    onNotice = { msg, tone, nScope -> scope.launch { showNotice(msg, tone, nScope) } },
                    onApprovalRequired = { req -> approvals.request(req) }
                )
            )
        }
    }
}
