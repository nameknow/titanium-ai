package com.titaniumai.app.ai

import com.titaniumai.app.ai.agent.AgentBudgetConfig
import com.titaniumai.app.ai.agent.AgentBudgetTracker
import com.titaniumai.app.ai.agent.ParallelToolExecutor
import com.titaniumai.app.ai.trace.TraceStep
import com.titaniumai.app.data.StoredAttachment

data class AgentTraceUpdate(
    val traceMarkdown: String,
    val sourceCount: Int,
    val isRunningTool: Boolean,
    val steps: List<TraceStep> = emptyList(),
    val inFlightToolCount: Int = 0
)

data class AgentLoopResult(
    val finalText: String,
    val combinedThinking: String,
    val traceMarkdown: String,
    val sourceCount: Int,
    val totalUsage: TokenUsage,
    val stepsExecuted: Int,
    val isTruncated: Boolean = false,
    val accumulatedToolChars: Int = 0,
    val recoveryAttempted: Boolean = false,
    val traceSteps: List<TraceStep> = emptyList(),
    val generatedAttachments: List<StoredAttachment> = emptyList()
)

typealias AgentStepRunner = suspend (
    tools: List<ToolDefinition>,
    toolTurns: List<ToolTurnRecord>,
    onChunk: (StreamChunk) -> Unit
) -> ProtocolStreamResult

typealias AgentRecoveryRunner = suspend (
    toolTurns: List<ToolTurnRecord>,
    previousThinking: String,
    onChunk: (StreamChunk) -> Unit
) -> ProtocolStreamResult

class AgentLoop(
    private val maxSteps: Int = DEFAULT_MAX_STEPS,
    private val budgetConfig: AgentBudgetConfig = AgentBudgetConfig(maxSteps = maxSteps)
) {

    suspend fun run(
        tools: List<AppTool>,
        initialTraceLines: List<String> = emptyList(),
        initialSourceCount: Int = 0,
        turn: AgentTurn = AgentTurn(
            maxSteps = budgetConfig.maxSteps,
            initialTraceLines = initialTraceLines,
            initialSourceCount = initialSourceCount
        ),
        onApprovalRequired: (suspend (ToolApprovalRequest) -> ToolApprovalDecision)? = null,
        onChunk: (StreamChunk) -> Unit,
        onTraceUpdate: (AgentTraceUpdate) -> Unit,
        onRecoveryStep: AgentRecoveryRunner? = null,
        runStep: AgentStepRunner
    ): AgentLoopResult {
        val toolMap = linkedMapOf<String, AppTool>()
        tools.forEach { t ->
            if (!toolMap.containsKey(t.definition.name)) {
                toolMap[t.definition.name] = t
            }
        }
        var definitions = toolMap.values.map { it.definition }.sortedBy { it.name }
        val sessionTrustedServers = mutableSetOf<String>()
        val budget = AgentBudgetTracker(budgetConfig)
        var recoveryAttempted = false

        val chunkHandler: (StreamChunk) -> Unit = { chunk ->
            val liveUsage = if (chunk.usage != null) turn.onStreamUsage(chunk.usage) else null
            onChunk(if (liveUsage != null) chunk.copy(usage = liveUsage) else chunk)
        }

        if (turn.hasTrace) {
            onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = false, steps = turn.traceSteps, inFlightToolCount = 0))
        }

        while (turn.canRunNextStep()) {
            turn.beginStep()
            val stepResult = runStep(definitions, turn.toolTurns, chunkHandler)
            turn.commitStepUsage(stepResult.usage)
            turn.appendStepThinking(stepResult.thinking)

            if (stepResult.toolCalls.isEmpty()) {
                val needsRecovery = stepResult.text.isBlank() &&
                    (stepResult.thinking.isNotBlank() || stepResult.usage.outputTokens > 0 || turn.totalUsage.outputTokens > 0)
                if (needsRecovery && !recoveryAttempted) {
                    recoveryAttempted = true
                    turn.beginStep()
                    val recovered = if (onRecoveryStep != null) {
                        onRecoveryStep(turn.toolTurns, turn.combinedThinking(), chunkHandler)
                    } else {
                        runStep(emptyList(), turn.toolTurns, chunkHandler)
                    }
                    turn.commitStepUsage(recovered.usage)
                    turn.appendStepThinking(recovered.thinking)
                    return turn.toResult(
                        finalText = recovered.text,
                        isTruncated = recovered.isTruncated,
                        recoveryAttempted = true
                    )
                }
                return turn.toResult(
                    finalText = stepResult.text,
                    isTruncated = stepResult.isTruncated,
                    recoveryAttempted = recoveryAttempted
                )
            }

            val batch = ParallelToolExecutor.executeBatch(
                calls = stepResult.toolCalls,
                toolMap = toolMap,
                turn = turn,
                budget = budget,
                sessionTrustedServers = sessionTrustedServers,
                onApprovalRequired = onApprovalRequired,
                onTraceUpdate = onTraceUpdate
            )
            var toolsUpdated = false
            batch.discoveredTools.forEach { newTool ->
                if (!toolMap.containsKey(newTool.definition.name)) {
                    toolMap[newTool.definition.name] = newTool
                    toolsUpdated = true
                }
            }
            if (toolsUpdated) {
                definitions = toolMap.values.map { it.definition }.sortedBy { it.name }
            }

            turn.recordToolTurn(
                ToolTurnRecord(
                    assistantText = stepResult.text,
                    assistantThinking = stepResult.thinking,
                    assistantThinkingBlocks = stepResult.thinkingBlocks,
                    calls = stepResult.toolCalls,
                    results = batch.outputs
                )
            )
            onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = false, steps = turn.traceSteps, inFlightToolCount = 0))
        }

        // Step budget exhausted while tools were still requested: force one final answer without tools
        turn.addTraceLine("Maksimum araç adımı (${turn.maxSteps}) sınırına ulaşıldı; toplanan verilerle yanıt derleniyor.")
        onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = false, steps = turn.traceSteps, inFlightToolCount = 0))

        turn.beginStep()
        val synthesis = runStep(emptyList(), turn.toolTurns, chunkHandler)
        turn.commitStepUsage(synthesis.usage)
        turn.appendStepThinking(synthesis.thinking)

        val synthesisNeedsRecovery = synthesis.text.isBlank() &&
            (synthesis.thinking.isNotBlank() || synthesis.usage.outputTokens > 0 || turn.totalUsage.outputTokens > 0)
        if (synthesisNeedsRecovery && !recoveryAttempted) {
            recoveryAttempted = true
            turn.beginStep()
            val recovered = if (onRecoveryStep != null) {
                onRecoveryStep(turn.toolTurns, turn.combinedThinking(), chunkHandler)
            } else {
                runStep(emptyList(), turn.toolTurns, chunkHandler)
            }
            turn.commitStepUsage(recovered.usage)
            turn.appendStepThinking(recovered.thinking)
            return turn.toResult(
                finalText = recovered.text,
                isTruncated = recovered.isTruncated,
                recoveryAttempted = true
            )
        }

        return turn.toResult(
            finalText = synthesis.text,
            isTruncated = synthesis.isTruncated,
            recoveryAttempted = recoveryAttempted
        )
    }

    companion object {
        const val DEFAULT_MAX_STEPS = 8
    }
}
