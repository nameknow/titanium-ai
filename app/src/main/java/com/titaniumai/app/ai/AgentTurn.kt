package com.titaniumai.app.ai

import com.titaniumai.app.ai.trace.TraceSource
import com.titaniumai.app.ai.trace.TraceStep
import com.titaniumai.app.ai.trace.TraceStepType
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.StoredAttachment
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Single-turn contract managing step count, accumulated tool output load,
 * per-step vs cross-step token accounting, duplicate-call guard, verified URLs, and role safety.
 */
class AgentTurn(
    val maxSteps: Int = AgentLoop.DEFAULT_MAX_STEPS,
    private val baseUsage: TokenUsage = TokenUsage(),
    initialTraceLines: List<String> = emptyList(),
    initialSourceCount: Int = 0,
    initialTraceSteps: List<TraceStep> = emptyList(),
    val hasPrivatePromptContext: Boolean = false
) {
    private val _toolTurns = mutableListOf<ToolTurnRecord>()
    private val _traceLines = initialTraceLines.toMutableList()
    private val _traceSteps = initialTraceSteps.toMutableList()
    private val _generatedAttachments = mutableListOf<StoredAttachment>()
    private val executedCallSignatures = mutableSetOf<Pair<String, String>>()
    private val verifiedSearchUrls = mutableSetOf<String>()
    private val combinedThinkingBuf = StringBuilder()

    private var completedStepsUsage: TokenUsage = TokenUsage()
    private var currentStepUsage: TokenUsage = TokenUsage()

    var stepsExecuted: Int = 0
        private set

    var sourceCount: Int = initialSourceCount
        private set

    var accumulatedToolChars: Int = 0
        private set

    var taintedWithPrivateData: Boolean = false
        private set

    fun markTaintedWithPrivateData() {
        taintedWithPrivateData = true
    }

    fun recordVerifiedSearchUrls(urls: Iterable<String>) {
        urls.forEach { raw ->
            val norm = normalizeUrl(raw)
            if (norm.isNotEmpty()) verifiedSearchUrls.add(norm)
        }
    }

    fun isVerifiedSearchUrl(url: String): Boolean {
        val norm = normalizeUrl(url)
        return norm.isNotEmpty() && norm in verifiedSearchUrls
    }

    val estimatedToolTokens: Int
        get() = if (accumulatedToolChars <= 0) 0 else (accumulatedToolChars + 3) / 4

    val totalUsage: TokenUsage
        get() = baseUsage + completedStepsUsage + currentStepUsage

    val toolTurns: List<ToolTurnRecord>
        get() = _toolTurns.toList()

    val traceMarkdown: String
        get() = _traceLines.joinToString("\n\n")

    val traceSteps: List<TraceStep>
        get() = _traceSteps.toList()

    val hasTrace: Boolean
        get() = _traceSteps.isNotEmpty() || _traceLines.isNotEmpty()

    fun canRunNextStep(): Boolean = stepsExecuted < maxSteps

    fun beginStep(): Int {
        stepsExecuted++
        currentStepUsage = TokenUsage()
        return stepsExecuted
    }

    /**
     * Updates usage inside a single streaming API call using merge so cumulative
     * in-stream usage chunks never double-count.
     */
    fun onStreamUsage(delta: TokenUsage?): TokenUsage {
        if (delta != null) {
            currentStepUsage = currentStepUsage.merge(delta)
        }
        return totalUsage
    }

    /**
     * Finalizes one model step and adds its usage to the turn total via plus.
     */
    fun commitStepUsage(stepFinalUsage: TokenUsage): TokenUsage {
        val resolved = currentStepUsage.merge(stepFinalUsage)
        completedStepsUsage += resolved
        currentStepUsage = TokenUsage()
        return totalUsage
    }

    fun appendStepThinking(thinking: String) {
        if (thinking.isEmpty()) return
        if (combinedThinkingBuf.isNotEmpty()) combinedThinkingBuf.append("\n\n")
        combinedThinkingBuf.append(thinking)
    }

    fun combinedThinking(): String = combinedThinkingBuf.toString()

    fun tryRegisterToolCall(toolName: String, argsObj: JsonObject): Boolean =
        executedCallSignatures.add(toolName to normalizeJson(argsObj))

    fun addTraceLine(line: String) {
        if (line.isNotBlank()) _traceLines.add(line)
    }

    fun addTraceStep(step: TraceStep) {
        _traceSteps.add(step)
    }

    fun addGeneratedAttachments(items: List<StoredAttachment>) {
        if (items.isNotEmpty()) _generatedAttachments.addAll(items)
    }

    fun previewTraceWith(transientLine: String): String =
        (_traceLines + transientLine).joinToString("\n\n")

    fun previewStepsWith(transientSteps: List<TraceStep>): List<TraceStep> =
        _traceSteps + transientSteps

    fun recordToolSources(sources: List<String>, isError: Boolean) {
        if (!isError) sourceCount += sources.size
    }

    fun recordToolSources(
        traceSources: List<TraceSource>,
        legacySources: List<String>,
        traceType: TraceStepType,
        isError: Boolean
    ) {
        if (isError) return
        if (traceType == TraceStepType.WEB_SEARCH && traceSources.isNotEmpty()) {
            recordVerifiedSearchUrls(traceSources.map { it.url })
        }
        if (traceType == TraceStepType.CAPABILITY) {
            sourceCount += traceSources.size
            return
        }
        sourceCount += if (traceSources.isNotEmpty()) traceSources.size else legacySources.size
    }

    fun recordToolTurn(record: ToolTurnRecord) {
        _toolTurns.add(record)
        accumulatedToolChars += record.assistantText.length + record.assistantThinking.length
        record.calls.forEach { accumulatedToolChars += it.name.length + it.argumentsJson.length }
        record.results.forEach { accumulatedToolChars += it.toolName.length + it.content.length }
    }

    fun toResult(
        finalText: String,
        isTruncated: Boolean,
        recoveryAttempted: Boolean = false
    ): AgentLoopResult = AgentLoopResult(
        finalText = finalText,
        combinedThinking = combinedThinking(),
        traceMarkdown = traceMarkdown,
        sourceCount = sourceCount,
        totalUsage = totalUsage,
        stepsExecuted = stepsExecuted,
        isTruncated = isTruncated,
        accumulatedToolChars = accumulatedToolChars,
        recoveryAttempted = recoveryAttempted,
        traceSteps = traceSteps,
        generatedAttachments = _generatedAttachments.toList()
    )

    companion object {
        private fun normalizeUrl(raw: String): String =
            raw.trim().removeSuffix("/").lowercase()

        fun ensureLeadingUserRole(history: List<ChatMessage>): List<ChatMessage> {
            val firstUserIdx = history.indexOfFirst { it.role == MessageRole.USER }
            return when {
                firstUserIdx < 0 -> emptyList()
                firstUserIdx == 0 -> history
                else -> history.drop(firstUserIdx)
            }
        }

        fun normalizeJson(element: JsonElement): String = when (element) {
            is JsonObject -> element.entries
                .sortedBy { it.key }
                .joinToString(prefix = "{", postfix = "}", separator = ",") { (k, v) ->
                    "\"$k\":${normalizeJson(v)}"
                }
            is JsonArray -> element.joinToString(prefix = "[", postfix = "]", separator = ",") {
                normalizeJson(it)
            }
            else -> element.toString()
        }
    }
}
