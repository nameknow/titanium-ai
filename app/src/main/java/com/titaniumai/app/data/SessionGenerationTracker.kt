package com.titaniumai.app.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * Tracks concurrent per-session generation jobs and live streaming message buffers
 * so switching chats never kills active background turns.
 */
internal class SessionGenerationTracker(
    private val scope: CoroutineScope,
    private val onActiveCountChanged: (Int) -> Unit
) {
    private val generationSeq = AtomicLong(0L)
    private val activeJobsBySession = linkedMapOf<String, Pair<Long, Job>>()
    private val liveMessagesBySession = linkedMapOf<String, List<ChatMessage>>()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _generatingSessionIds = MutableStateFlow<Set<String>>(emptySet())
    val generatingSessionIds: StateFlow<Set<String>> = _generatingSessionIds.asStateFlow()

    fun isSessionGenerating(sessionId: String?): Boolean =
        sessionId != null && sessionId in activeJobsBySession

    fun liveMessagesFor(sessionId: String): List<ChatMessage>? =
        liveMessagesBySession[sessionId]

    fun hasLiveMessages(sessionId: String): Boolean =
        sessionId in liveMessagesBySession

    fun syncForActiveSession(activeSessionId: String?) {
        _isGenerating.value = activeSessionId != null && activeSessionId in activeJobsBySession
        _generatingSessionIds.value = activeJobsBySession.keys.toSet()
    }

    fun start(
        sessionId: String,
        activeSessionIdProvider: () -> String?,
        block: suspend () -> Unit
    ) {
        val myId = generationSeq.incrementAndGet()
        val job = scope.launch {
            try {
                block()
            } finally {
                val current = activeJobsBySession[sessionId]
                if (current != null && current.first == myId) {
                    activeJobsBySession.remove(sessionId)
                    liveMessagesBySession.remove(sessionId)
                    syncForActiveSession(activeSessionIdProvider())
                    onActiveCountChanged(activeJobsBySession.size)
                }
            }
        }
        activeJobsBySession[sessionId] = myId to job
        syncForActiveSession(activeSessionIdProvider())
        onActiveCountChanged(activeJobsBySession.size)
    }

    fun stop(sessionId: String?, activeSessionId: String?, onCancelHook: () -> Unit = {}) {
        val targetId = sessionId ?: return
        val entry = activeJobsBySession.remove(targetId)
        liveMessagesBySession.remove(targetId)
        syncForActiveSession(activeSessionId)
        onActiveCountChanged(activeJobsBySession.size)
        onCancelHook()
        entry?.second?.cancel()
    }

    fun stopAll(activeSessionId: String?, onCancelHook: () -> Unit = {}) {
        activeJobsBySession.keys.toList().forEach { id ->
            stop(id, activeSessionId, onCancelHook)
        }
    }

    fun setMessages(
        sessionId: String,
        list: List<ChatMessage>,
        activeSessionId: String?,
        onActiveUpdate: (List<ChatMessage>) -> Unit
    ) {
        liveMessagesBySession[sessionId] = list
        if (activeSessionId == sessionId) {
            onActiveUpdate(list)
        }
    }

    fun updateMessage(
        sessionId: String,
        updated: ChatMessage,
        activeSessionId: String?,
        activeMessages: List<ChatMessage>,
        onActiveUpdate: (List<ChatMessage>) -> Unit
    ) {
        val base = liveMessagesBySession[sessionId]
            ?: if (activeSessionId == sessionId) activeMessages else return
        setMessages(
            sessionId = sessionId,
            list = base.map { if (it.id == updated.id) updated else it },
            activeSessionId = activeSessionId,
            onActiveUpdate = onActiveUpdate
        )
    }

    fun removeMessage(
        sessionId: String,
        messageId: String,
        activeSessionId: String?,
        activeMessages: List<ChatMessage>,
        onActiveUpdate: (List<ChatMessage>) -> Unit
    ) {
        val base = liveMessagesBySession[sessionId]
            ?: if (activeSessionId == sessionId) activeMessages else return
        setMessages(
            sessionId = sessionId,
            list = base.filterNot { it.id == messageId },
            activeSessionId = activeSessionId,
            onActiveUpdate = onActiveUpdate
        )
    }
}
