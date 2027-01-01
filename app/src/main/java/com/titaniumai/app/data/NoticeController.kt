package com.titaniumai.app.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Manages scoped UI notices with cancel-safe auto-dismiss for INFO notices.
 * WARNING and ERROR notices persist until dismissed by the user or cleared
 * by a lifecycle boundary (new turn, model switch, or session switch).
 */
internal class NoticeController(
    private val scope: CoroutineScope,
    private val infoAutoDismissMs: Long = DEFAULT_INFO_AUTO_DISMISS_MS
) {
    private val _uiNotice = MutableStateFlow<UiNotice?>(null)
    val uiNotice: StateFlow<UiNotice?> = _uiNotice.asStateFlow()

    private var autoDismissJob: Job? = null

    fun show(
        message: String,
        tone: NoticeTone = NoticeTone.ERROR,
        noticeScope: NoticeScope = NoticeScope.TURN
    ) {
        autoDismissJob?.cancel()
        val next = UiNotice(message = message, tone = tone, scope = noticeScope)
        _uiNotice.value = next
        if (tone == NoticeTone.INFO && infoAutoDismissMs > 0L) {
            autoDismissJob = scope.launch {
                delay(infoAutoDismissMs)
                if (_uiNotice.value == next) {
                    _uiNotice.value = null
                }
            }
        }
    }

    fun clear() {
        autoDismissJob?.cancel()
        autoDismissJob = null
        _uiNotice.value = null
    }

    fun clearForScope(target: NoticeScope) {
        val current = _uiNotice.value ?: return
        if (current.scope == target) clear()
    }

    fun clearForScopes(vararg targets: NoticeScope) {
        val current = _uiNotice.value ?: return
        if (current.scope in targets) clear()
    }

    companion object {
        const val DEFAULT_INFO_AUTO_DISMISS_MS = 6_000L
    }
}
