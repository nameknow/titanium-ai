package com.titaniumai.app.data

import com.titaniumai.app.ai.AiGateway
import com.titaniumai.app.ai.ContextBreakdown
import com.titaniumai.app.ai.SessionCompactor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Handles session compaction, context-inspector breakdown, and message-level forking
 * for ChatController.
 */
internal class ChatSessionOperations(
    private val db: ChatStore,
    private val settingsStore: SettingsRepository,
    private val aiClient: AiGateway,
    private val catalog: CatalogManager,
    private val sessionManager: ChatSessionManager,
    private val workspaceState: WorkspaceStateManager,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val clockMs: () -> Long,
    private val getActiveSessionId: () -> String?,
    private val getActiveProjectId: () -> String?,
    private val getMessages: () -> List<ChatMessage>,
    private val isGenerating: () -> Boolean,
    private val onSwitchToForked: (ChatSession, List<ChatMessage>) -> Unit,
    private val showNotice: (String, NoticeTone, NoticeScope) -> Unit
) {
    private val _isCompacting = MutableStateFlow(false)
    val isCompacting: StateFlow<Boolean> = _isCompacting.asStateFlow()

    fun computeBreakdown(): ContextBreakdown {
        val settings = settingsStore.settings.value
        val model = DefaultCatalog.resolveModel(catalog.allModels(), settings.activeModelId)
        val session = getActiveSessionId()?.let { sessionManager.findById(it) }
        val projectId = session?.projectId ?: getActiveProjectId()
        val project = projectId?.let { pid -> workspaceState.projects.value.firstOrNull { it.id == pid } }
        val notes = projectId?.let { workspaceState.notesByProject.value[it] }.orEmpty()
        val enabledMemories = workspaceState.memories.value.filter { it.enabled }
        return SessionCompactor.computeBreakdown(
            settings = settings,
            model = model,
            activeMcpServers = catalog.mcpServers.value.filter { it.enabled },
            activeProject = project,
            activeProjectNotes = notes,
            activeMemories = enabledMemories,
            session = session,
            messages = getMessages()
        )
    }

    fun compactActiveSession() {
        if (_isCompacting.value || isGenerating()) {
            showNotice("Aktif işlem sürerken bağlam sıkıştırılamaz.", NoticeTone.INFO, NoticeScope.SESSION)
            return
        }
        val sessionId = getActiveSessionId() ?: return
        val session = sessionManager.findById(sessionId) ?: return
        val msgs = getMessages()
        val model = DefaultCatalog.resolveModel(catalog.allModels(), settingsStore.settings.value.activeModelId)
        _isCompacting.value = true
        scope.launch {
            try {
                val res = SessionCompactor.compactSession(aiClient, model, session, msgs)
                res.onSuccess { outcome ->
                    val updated = session.copy(
                        summaryText = outcome.summaryText,
                        summaryCutoffCreatedAt = outcome.cutoffCreatedAt,
                        updatedAt = clockMs()
                    )
                    withContext(ioDispatcher) { db.upsertSession(updated) }
                    sessionManager.refresh()
                    showNotice("Oturum bağlamı başarıyla sıkıştırıldı.", NoticeTone.INFO, NoticeScope.SESSION)
                }.onFailure { err ->
                    showNotice(
                        err.message ?: "Bağlam sıkıştırılamadı; mevcut geçmiş korundu.",
                        NoticeTone.ERROR,
                        NoticeScope.SESSION
                    )
                }
            } finally {
                _isCompacting.value = false
            }
        }
    }

    fun forkFromMessage(messageId: String) {
        if (isGenerating()) {
            showNotice("Yanıt üretimi sürerken dallandırma yapılamaz.", NoticeTone.INFO, NoticeScope.SESSION)
            return
        }
        val sessionId = getActiveSessionId() ?: return
        val session = sessionManager.findById(sessionId) ?: return
        val list = getMessages()
        val idx = list.indexOfFirst { it.id == messageId }
        if (idx < 0) return
        val subset = list.take(idx + 1)
        scope.launch {
            val (forked, cloned) = sessionManager.forkSession(session, subset, clockMs())
            onSwitchToForked(forked, cloned)
            showNotice("Sohbet yeni dala kopyalandı", NoticeTone.INFO, NoticeScope.SESSION)
        }
    }
}
