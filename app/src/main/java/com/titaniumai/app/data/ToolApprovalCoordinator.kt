package com.titaniumai.app.data

import com.titaniumai.app.ai.ToolApprovalDecision
import com.titaniumai.app.ai.ToolApprovalRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class ToolApprovalCoordinator {
    private val _pending = MutableStateFlow<ToolApprovalRequest?>(null)
    val pending: StateFlow<ToolApprovalRequest?> = _pending.asStateFlow()

    private var deferred: CompletableDeferred<ToolApprovalDecision>? = null

    suspend fun request(req: ToolApprovalRequest): ToolApprovalDecision {
        val next = CompletableDeferred<ToolApprovalDecision>()
        deferred = next
        _pending.value = req
        return try {
            next.await()
        } finally {
            if (deferred === next) {
                deferred = null
                _pending.value = null
            }
        }
    }

    fun resolve(decision: ToolApprovalDecision): ToolApprovalRequest? {
        val req = _pending.value
        val active = deferred
        _pending.value = null
        deferred = null
        active?.complete(decision)
        return req
    }

    fun cancelPending() {
        resolve(ToolApprovalDecision.DENY)
    }
}
