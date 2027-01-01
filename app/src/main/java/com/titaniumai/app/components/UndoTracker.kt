package com.titaniumai.app.components

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * Tracks pending undoable actions with independent per-item timers so showing
 * unrelated info/error snackbars never prematurely commits a pending delete.
 */
internal class PendingUndoTracker(
    private val scope: CoroutineScope,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L }
) {
    data class PendingEntry(
        val id: String,
        val message: String,
        val actionLabel: String,
        val deadlineMs: Long,
        val onUndo: () -> Unit,
        val onCommit: () -> Unit,
        var timerJob: Job? = null,
        var finalized: Boolean = false
    ) {
        fun remainingMs(nowMs: Long): Long = (deadlineMs - nowMs).coerceAtLeast(0L)
    }

    private val seq = AtomicLong(0L)
    private val entries = linkedMapOf<String, PendingEntry>()

    fun register(
        message: String,
        actionLabel: String,
        durationMs: Long,
        onUndo: () -> Unit,
        onCommit: () -> Unit,
        onExpiredVisual: (String) -> Unit = {}
    ): String {
        val id = "undo_${seq.incrementAndGet()}"
        val entry = PendingEntry(
            id = id,
            message = message,
            actionLabel = actionLabel,
            deadlineMs = clockMs() + durationMs.coerceAtLeast(0L),
            onUndo = onUndo,
            onCommit = onCommit
        )
        synchronized(entries) {
            entries[id] = entry
        }
        val timer = scope.launch {
            delay(durationMs.coerceAtLeast(0L))
            val committed = commit(id)
            if (committed) onExpiredVisual(id)
        }
        synchronized(entries) {
            if (!entry.finalized) entry.timerJob = timer else timer.cancel()
        }
        return id
    }

    fun triggerUndo(id: String): Boolean {
        val entry = synchronized(entries) {
            val found = entries[id] ?: return false
            if (found.finalized) return false
            found.finalized = true
            entries.remove(id)
            found
        }
        entry.timerJob?.cancel()
        entry.onUndo()
        return true
    }

    fun commit(id: String): Boolean {
        val entry = synchronized(entries) {
            val found = entries[id] ?: return false
            if (found.finalized) return false
            found.finalized = true
            entries.remove(id)
            found
        }
        entry.timerJob?.cancel()
        entry.onCommit()
        return true
    }

    fun latestPending(): PendingEntry? = synchronized(entries) {
        val now = clockMs()
        entries.values.lastOrNull { !it.finalized && it.remainingMs(now) > 0L }
    }

    fun hasPending(id: String): Boolean = synchronized(entries) {
        entries[id]?.let { !it.finalized } == true
    }

    fun pendingCount(): Int = synchronized(entries) {
        entries.values.count { !it.finalized }
    }
}
