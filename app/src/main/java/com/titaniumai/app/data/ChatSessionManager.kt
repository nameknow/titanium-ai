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
    val messages: List<ChatMessage>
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

    private var pendingDelete: PendingSessionDelete? = null

    val hiddenSessionId: String? get() = pendingDelete?.session?.id

    fun setSessions(list: List<ChatSession>) {
        _sessions.value = list
    }

    fun findById(sessionId: String): ChatSession? = _sessions.value.firstOrNull { it.id == sessionId }

    fun prependOptimistic(session: ChatSession) {
        _sessions.value = sortSessions(listOf(session) + _sessions.value)
    }

    fun loadVisibleSessionsRaw(): List<ChatSession> {
        val hiddenId = pendingDelete?.session?.id
        return sortSessions(db.listSessions().filterNot { it.id == hiddenId })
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
        pendingDelete?.let { if (it.session.id != sessionId) commitPendingDelete(it.session.id) }
        val target = findById(sessionId) ?: return
        if (isActive) onDeactivateActive()
        pendingDelete = PendingSessionDelete(target, isActive, if (isActive) activeMessages else emptyList())
        _sessions.value = _sessions.value.filterNot { it.id == sessionId }
    }

    fun undoDelete(sessionId: String, onRestoreActive: (String, List<ChatMessage>) -> Unit) {
        val snap = pendingDelete ?: return
        if (snap.session.id != sessionId) return
        pendingDelete = null
        _sessions.value = sortSessions(_sessions.value + snap.session)
        if (snap.wasActive) onRestoreActive(snap.session.id, snap.messages)
    }

    fun commitPendingDelete(sessionId: String) {
        val snap = pendingDelete ?: return
        if (snap.session.id != sessionId) return
        pendingDelete = null
        draftStore.clear(sessionId, deleteDraftFiles = true)
        scope.launch {
            withContext(ioDispatcher) { db.deleteSession(sessionId) }
            _sessions.value = loadVisibleSessions()
        }
    }

    fun deleteImmediate(sessionId: String) {
        if (pendingDelete?.session?.id == sessionId) pendingDelete = null
        draftStore.clear(sessionId, deleteDraftFiles = true)
        scope.launch {
            withContext(ioDispatcher) { db.deleteSession(sessionId) }
            _sessions.value = loadVisibleSessions()
        }
    }

    fun clearAll() {
        pendingDelete = null
        draftStore.clearAll(deleteDraftFiles = true)
        scope.launch {
            withContext(ioDispatcher) { db.clearAllChats() }
            _sessions.value = emptyList()
        }
    }
}
