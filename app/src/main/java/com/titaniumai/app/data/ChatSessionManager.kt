package com.titaniumai.app.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class PendingSessionDelete(
    val session: ChatSession,
    val wasActive: Boolean,
    val messages: List<ChatMessage>,
    val draft: ChatDraft = ChatDraft()
)

internal fun sortSessions(sessions: List<ChatSession>): List<ChatSession> =
    sessions.distinctBy { it.id }
        .sortedWith(compareByDescending<ChatSession> { it.isPinned }.thenByDescending { it.updatedAt })

internal class ChatSessionManager(
    private val db: ChatStore,
    private val draftStore: ChatDraftStore,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher
) {
    private val _sessions = MutableStateFlow<List<ChatSession>>(emptyList())
    val sessions: StateFlow<List<ChatSession>> = _sessions.asStateFlow()

    private val pendingDeletes = linkedMapOf<String, PendingSessionDelete>()

    val hiddenSessionIds: Set<String> get() = pendingDeletes.keys.toSet()

    fun setSessions(list: List<ChatSession>) {
        _sessions.value = list
    }

    fun findById(sessionId: String): ChatSession? = _sessions.value.firstOrNull { it.id == sessionId }

    fun prependOptimistic(session: ChatSession) {
        _sessions.value = sortSessions(listOf(session) + _sessions.value)
    }

    fun loadVisibleSessionsRaw(): List<ChatSession> {
        val hidden = hiddenSessionIds
        return sortSessions(db.listSessions().filterNot { it.id in hidden })
    }

    suspend fun loadVisibleSessions(): List<ChatSession> =
        withContext(ioDispatcher) { loadVisibleSessionsRaw() }

    suspend fun refresh() {
        _sessions.value = loadVisibleSessions()
    }

    fun togglePin(sessionId: String) {
        val target = findById(sessionId) ?: return
        val updated = target.copy(isPinned = !target.isPinned)
        _sessions.value = sortSessions(_sessions.value.map { if (it.id == sessionId) updated else it })
        scope.launch {
            withContext(ioDispatcher) { db.upsertSession(updated) }
            _sessions.value = loadVisibleSessions()
        }
    }

    fun rename(sessionId: String, newTitle: String) {
        val clean = newTitle.trim().take(60)
        if (clean.isEmpty()) return
        val target = findById(sessionId) ?: return
        val updated = target.copy(title = clean)
        _sessions.value = _sessions.value.map { if (it.id == sessionId) updated else it }
        scope.launch {
            withContext(ioDispatcher) { db.upsertSession(updated) }
            _sessions.value = loadVisibleSessions()
        }
    }

    fun stageDelete(
        sessionId: String,
        isActive: Boolean,
        activeMessages: List<ChatMessage>,
        onDeactivateActive: () -> Unit
    ) {
        val target = findById(sessionId) ?: return
        val savedDraft = draftStore.draftFor(sessionId)
        if (isActive) onDeactivateActive()
        pendingDeletes[sessionId] = PendingSessionDelete(
            session = target,
            wasActive = isActive,
            messages = if (isActive) activeMessages else emptyList(),
            draft = savedDraft
        )
        _sessions.value = _sessions.value.filterNot { it.id == sessionId }
    }

    fun undoDelete(
        sessionId: String,
        currentActiveSessionId: String?,
        onRestoreActive: (String, List<ChatMessage>) -> Unit
    ): Boolean {
        val snap = pendingDeletes.remove(sessionId) ?: return false
        _sessions.value = sortSessions(_sessions.value + snap.session)
        draftStore.restoreDraft(sessionId, snap.draft)
        if (snap.wasActive && currentActiveSessionId == null) {
            onRestoreActive(snap.session.id, snap.messages)
        }
        return true
    }

    fun commitPendingDelete(sessionId: String) {
        pendingDeletes.remove(sessionId) ?: return
        draftStore.clear(sessionId, deleteDraftFiles = true)
        scope.launch {
            withContext(ioDispatcher) { db.deleteSession(sessionId) }
            _sessions.value = loadVisibleSessions()
        }
    }

    fun deleteImmediate(sessionId: String) {
        pendingDeletes.remove(sessionId)
        draftStore.clear(sessionId, deleteDraftFiles = true)
        scope.launch {
            withContext(ioDispatcher) { db.deleteSession(sessionId) }
            _sessions.value = loadVisibleSessions()
        }
    }

    fun clearAll() {
        pendingDeletes.clear()
        draftStore.clearAll(deleteDraftFiles = true)
        scope.launch {
            withContext(ioDispatcher) { db.clearAllChats() }
            _sessions.value = emptyList()
        }
    }

    suspend fun forkSession(
        source: ChatSession,
        messagesUpToTarget: List<ChatMessage>,
        nowMs: Long
    ): Pair<ChatSession, List<ChatMessage>> {
        val newSessionId = java.util.UUID.randomUUID().toString()
        val lastCreatedAt = messagesUpToTarget.lastOrNull()?.createdAt ?: 0L
        val keepSummary = source.summaryText.isNotBlank() &&
            source.summaryCutoffCreatedAt > 0L &&
            source.summaryCutoffCreatedAt <= lastCreatedAt
        val forkedSession = ChatSession(
            id = newSessionId,
            title = "${source.title.take(52)} (Dal)",
            updatedAt = nowMs,
            isPinned = false,
            projectId = source.projectId,
            summaryText = if (keepSummary) source.summaryText else "",
            summaryCutoffCreatedAt = if (keepSummary) source.summaryCutoffCreatedAt else 0L
        )
        val clonedMessages = messagesUpToTarget.map { msg ->
            msg.copy(
                id = java.util.UUID.randomUUID().toString(),
                sessionId = newSessionId
            )
        }
        withContext(ioDispatcher) {
            db.upsertSession(forkedSession)
            clonedMessages.forEach { db.upsertMessage(it) }
        }
        refresh()
        return forkedSession to clonedMessages
    }
}
