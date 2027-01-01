package com.titaniumai.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class NoticeTone {
    INFO,
    WARNING,
    ERROR
}

data class UiNotice(
    val message: String,
    val tone: NoticeTone = NoticeTone.ERROR
)

data class ChatDraft(
    val text: String = "",
    val attachments: List<AttachmentItem> = emptyList()
) {
    fun isEmpty(): Boolean = text.isEmpty() && attachments.isEmpty()
}

class ChatDraftStore(
    private val deleteFiles: (List<String>) -> Unit = { AttachmentProcessor.deleteFiles(it) }
) {
    private val _drafts = MutableStateFlow<Map<String, ChatDraft>>(emptyMap())
    val drafts: StateFlow<Map<String, ChatDraft>> = _drafts.asStateFlow()

    fun draftFor(sessionId: String?): ChatDraft = _drafts.value[keyFor(sessionId)] ?: ChatDraft()

    fun restoreDraft(sessionId: String?, draft: ChatDraft) {
        if (draft.isEmpty()) return
        val key = keyFor(sessionId)
        _drafts.update { current -> current + (key to draft) }
    }

    fun updateText(sessionId: String?, text: String) {
        val key = keyFor(sessionId)
        _drafts.update { current ->
            val prev = current[key] ?: ChatDraft()
            val next = prev.copy(text = text)
            if (next.isEmpty()) current - key
            else current + (key to next)
        }
    }

    fun addAttachment(sessionId: String?, item: AttachmentItem) {
        val key = keyFor(sessionId)
        _drafts.update { current ->
            val prev = current[key] ?: ChatDraft()
            current + (key to prev.copy(attachments = prev.attachments + item))
        }
    }

    fun removeAttachment(sessionId: String?, item: AttachmentItem) {
        val key = keyFor(sessionId)
        var removedPath: String? = null
        _drafts.update { current ->
            val prev = current[key] ?: return@update current
            val idx = prev.attachments.indexOfFirst { it === item || (it.filePath != null && it.filePath == item.filePath) }
            if (idx < 0) return@update current
            removedPath = prev.attachments[idx].filePath
            val updated = prev.attachments.toMutableList().apply { removeAt(idx) }
            if (prev.text.isEmpty() && updated.isEmpty()) current - key
            else current + (key to prev.copy(attachments = updated))
        }
        removedPath?.takeIf { it.isNotBlank() }?.let { deleteFiles(listOf(it)) }
    }

    fun clear(sessionId: String?, deleteDraftFiles: Boolean = false) {
        val key = keyFor(sessionId)
        var pathsToDelete: List<String> = emptyList()
        _drafts.update { current ->
            val prev = current[key] ?: return@update current
            if (deleteDraftFiles) {
                pathsToDelete = prev.attachments.mapNotNull { it.filePath?.takeIf(String::isNotBlank) }
            }
            current - key
        }
        if (pathsToDelete.isNotEmpty()) deleteFiles(pathsToDelete)
    }

    fun clearAll(deleteDraftFiles: Boolean = true) {
        var pathsToDelete: List<String> = emptyList()
        _drafts.update { current ->
            if (deleteDraftFiles) {
                pathsToDelete = current.values.flatMap { d ->
                    d.attachments.mapNotNull { it.filePath?.takeIf(String::isNotBlank) }
                }
            }
            emptyMap()
        }
        if (pathsToDelete.isNotEmpty()) deleteFiles(pathsToDelete)
    }

    companion object {
        const val NEW_CHAT_DRAFT_KEY = "__new_chat__"
        fun keyFor(sessionId: String?): String = sessionId ?: NEW_CHAT_DRAFT_KEY
    }
}
