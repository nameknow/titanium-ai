package com.titaniumai.app.data

import com.titaniumai.app.ai.AgentLoopResult
import com.titaniumai.app.ai.AgentTraceUpdate
import com.titaniumai.app.ai.AgentTurn
import com.titaniumai.app.ai.StreamChunk
import com.titaniumai.app.ai.agent.ToolLeakSanitizer
import com.titaniumai.app.ai.trace.ProcessPhaseResolver
import com.titaniumai.app.ai.trace.TraceStep
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Accumulates streaming text/thinking deltas, throttles UI & incremental SQLite writes,
 * persists mid-stream snapshots as interrupted for crash recovery, and coordinates
 * deferred lossless commits for edit/regenerate flows.
 */
internal class TurnStreamAccumulator(
    private val db: ChatStore,
    private val request: TurnExecutionRequest,
    private val effectiveEffort: ReasoningEffort,
    private val turn: AgentTurn,
    private val clockMs: () -> Long
) {
    private val startMs: Long = clockMs()
    private val commitMutex = Mutex()

    val textBuf = StringBuilder(if (request.isContinuation) request.targetAssistant.content else "")
    val thinkBuf = StringBuilder(if (request.isContinuation) request.targetAssistant.thinking else "")

    var current: ChatMessage = request.targetAssistant
    var latestSteps: List<TraceStep> = current.traceSteps
    var inFlightTools: Int = 0
    var streamCommitted: Boolean = request.onFirstStreamCommit == null
        private set

    private var thinkingStartedMs: Long = 0L
    private var thinkingDoneSec: Int = request.targetAssistant.thinkingSeconds
    private var thinkingForced: Boolean = request.targetAssistant.thinkingForcedByModel
    private var lastFlushMs: Long = 0L
    private var lastDbPersistMs: Long = 0L

    suspend fun ensureCommitted() {
        if (streamCommitted) return
        commitMutex.withLock {
            if (!streamCommitted) {
                request.onFirstStreamCommit?.invoke()
                streamCommitted = true
            }
        }
    }

    fun persistPartialIfCommitted(snapshot: ChatMessage) {
        if (!streamCommitted) return
        val crashSafeSnapshot = snapshot.copy(
            isInterrupted = true,
            errorMessage = snapshot.errorMessage.ifBlank { CRASH_RECOVERY_REASON }
        )
        runCatching { db.upsertMessage(crashSafeSnapshot) }.getOrNull()
    }

    fun onChunk(chunk: StreamChunk) {
        if (chunk.thinkingDelta.isNotEmpty()) {
            if (thinkingStartedMs == 0L) thinkingStartedMs = clockMs()
            if (request.settings.reasoningEffort == ReasoningEffort.OFF) thinkingForced = true
            thinkBuf.append(chunk.thinkingDelta)
        }
        if (chunk.textDelta.isNotEmpty()) {
            if (thinkingStartedMs > 0L && thinkingDoneSec == 0) {
                thinkingDoneSec = ((clockMs() - thinkingStartedMs) / 1000L).toInt().coerceAtLeast(1)
            }
            textBuf.append(chunk.textDelta)
        }
        val now = clockMs()
        val shouldFlushUi = lastFlushMs == 0L || now - lastFlushMs >= UI_FLUSH_THROTTLE_MS
        val shouldPersistDb = (textBuf.isNotEmpty() || thinkBuf.isNotEmpty()) &&
            (lastDbPersistMs == 0L || now - lastDbPersistMs >= INCREMENTAL_DB_THROTTLE_MS)
        if (!shouldFlushUi && !shouldPersistDb) return

        val usageNow = turn.totalUsage
        val phase = ProcessPhaseResolver.resolve(
            effectiveEffort,
            inFlightTools,
            thinkBuf.isNotEmpty(),
            latestSteps.isNotEmpty() || turn.hasTrace,
            textBuf.isNotEmpty(),
            false
        )
        current = current.copy(
            content = textBuf.toString(),
            thinking = thinkBuf.toString(),
            thinkingSeconds = thinkingDoneSec,
            thinkingForcedByModel = thinkingForced,
            activePhase = phase,
            traceSteps = latestSteps,
            inputTokens = usageNow.inputTokens,
            outputTokens = usageNow.outputTokens,
            cachedInputTokens = usageNow.cachedInputTokens
        )
        if (shouldFlushUi) {
            lastFlushMs = now
            request.onUpdate(current)
        }
        if (shouldPersistDb) {
            lastDbPersistMs = now
            persistPartialIfCommitted(current)
        }
    }

    fun onTraceUpdate(update: AgentTraceUpdate) {
        latestSteps = update.steps
        inFlightTools = update.inFlightToolCount
        val phase = ProcessPhaseResolver.resolve(
            effectiveEffort,
            inFlightTools,
            thinkBuf.isNotEmpty(),
            latestSteps.isNotEmpty() || update.traceMarkdown.isNotBlank(),
            textBuf.isNotEmpty(),
            false
        )
        current = current.copy(
            searchTrace = update.traceMarkdown,
            searchSourceCount = update.sourceCount,
            traceSteps = latestSteps,
            activePhase = phase
        )
        request.onUpdate(current)
        if (!update.isRunningTool && latestSteps.isNotEmpty()) {
            lastDbPersistMs = clockMs()
            persistPartialIfCommitted(current)
        }
    }

    fun buildFinalOutcome(loopResult: AgentLoopResult): Pair<ChatMessage, Boolean> {
        val resolvedThinking = if (request.isContinuation) {
            listOf(request.targetAssistant.thinking, loopResult.combinedThinking)
                .filter { it.isNotBlank() }
                .joinToString("\n\n")
        } else {
            loopResult.combinedThinking
        }
        val elapsedSec = when {
            thinkingDoneSec > 0 -> thinkingDoneSec
            resolvedThinking.isNotEmpty() -> ((clockMs() - startMs) / 1000L).toInt().coerceAtLeast(1)
            else -> 0
        }
        val finalUsage = loopResult.totalUsage
        val generatedImgs = loopResult.generatedAttachments
        val bufferedText = textBuf.toString()
        val preferLoopFinal = loopResult.recoveryAttempted || ToolLeakSanitizer.containsRawToolCallLeak(bufferedText)
        val rawResolved = if (preferLoopFinal) {
            loopResult.finalText.ifBlank { ToolLeakSanitizer.stripRawToolCallLeak(bufferedText) }
        } else {
            bufferedText.ifBlank { loopResult.finalText }
        }
        val resolvedText = ToolLeakSanitizer.stripRawToolCallLeak(rawResolved)
            .ifBlank { if (generatedImgs.isNotEmpty()) "Görsel üretildi." else "" }
        val isEmptyFailure = resolvedText.isBlank() && generatedImgs.isEmpty()
        val emptyErr = if (resolvedThinking.isNotBlank() || finalUsage.outputTokens > 0) {
            "Model yalnızca iç düşünme üretti ve nihai yanıtı tamamlayamadı. Yeniden dene veya farklı bir model seç."
        } else {
            "Model boş yanıt döndürdü. Yeniden dene veya farklı bir model seç."
        }
        val msg = current.copy(
            content = if (isEmptyFailure) emptyErr else resolvedText,
            thinking = resolvedThinking,
            searchTrace = loopResult.traceMarkdown.ifBlank { current.searchTrace },
            searchSourceCount = loopResult.sourceCount.coerceAtLeast(current.searchSourceCount),
            traceSteps = loopResult.traceSteps.ifEmpty { latestSteps },
            attachments = (current.attachments + generatedImgs).distinctBy { it.filePath },
            attachmentNames = (current.attachmentNames + generatedImgs.map { it.name }).distinct(),
            thinkingSeconds = elapsedSec,
            thinkingForcedByModel = thinkingForced,
            activePhase = ProcessPhase.IDLE,
            isError = isEmptyFailure,
            isInterrupted = false,
            isTruncated = if (isEmptyFailure) false else loopResult.isTruncated,
            errorMessage = if (isEmptyFailure) emptyErr else "",
            inputTokens = finalUsage.inputTokens,
            outputTokens = finalUsage.outputTokens,
            cachedInputTokens = finalUsage.cachedInputTokens
        )
        return msg to isEmptyFailure
    }

    fun buildStoppedMessage(hasText: Boolean): ChatMessage {
        val usageNow = turn.totalUsage
        return current.copy(
            content = ToolLeakSanitizer.stripRawToolCallLeak(textBuf.toString()),
            thinking = thinkBuf.toString(),
            traceSteps = latestSteps,
            activePhase = ProcessPhase.IDLE,
            isInterrupted = hasText,
            isTruncated = false,
            errorMessage = if (hasText) "Kullanıcı tarafından durduruldu" else "",
            inputTokens = usageNow.inputTokens,
            outputTokens = usageNow.outputTokens,
            cachedInputTokens = usageNow.cachedInputTokens
        )
    }

    fun buildFailedMessage(reason: String, hasPartial: Boolean): ChatMessage {
        val usageNow = turn.totalUsage
        return current.copy(
            content = if (hasPartial) ToolLeakSanitizer.stripRawToolCallLeak(textBuf.toString()) else reason,
            thinking = thinkBuf.toString(),
            traceSteps = latestSteps,
            activePhase = ProcessPhase.IDLE,
            isError = !hasPartial,
            isInterrupted = hasPartial,
            isTruncated = false,
            errorMessage = reason,
            inputTokens = usageNow.inputTokens,
            outputTokens = usageNow.outputTokens,
            cachedInputTokens = usageNow.cachedInputTokens
        )
    }

    companion object {
        private const val UI_FLUSH_THROTTLE_MS: Long = 40L
        internal const val INCREMENTAL_DB_THROTTLE_MS: Long = 800L
        internal const val CRASH_RECOVERY_REASON: String = "Yanıt üretimi tamamlanmadan kesildi"
    }
}
