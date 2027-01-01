package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.asObj
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject

data class AgentTraceUpdate(
    val traceMarkdown: String,
    val sourceCount: Int,
    val isRunningTool: Boolean
)

data class AgentLoopResult(
    val finalText: String,
    val combinedThinking: String,
    val traceMarkdown: String,
    val sourceCount: Int,
    val totalUsage: TokenUsage,
    val stepsExecuted: Int,
    val isTruncated: Boolean = false,
    val accumulatedToolChars: Int = 0
)

typealias AgentStepRunner = suspend (
    tools: List<ToolDefinition>,
    toolTurns: List<ToolTurnRecord>,
    onChunk: (StreamChunk) -> Unit
) -> ProtocolStreamResult

class AgentLoop(private val maxSteps: Int = DEFAULT_MAX_STEPS) {

    suspend fun run(
        tools: List<AppTool>,
        initialTraceLines: List<String> = emptyList(),
        initialSourceCount: Int = 0,
        turn: AgentTurn = AgentTurn(
            maxSteps = maxSteps,
            initialTraceLines = initialTraceLines,
            initialSourceCount = initialSourceCount
        ),
        onApprovalRequired: (suspend (ToolApprovalRequest) -> ToolApprovalDecision)? = null,
        onChunk: (StreamChunk) -> Unit,
        onTraceUpdate: (AgentTraceUpdate) -> Unit,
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

        if (turn.hasTrace) {
            onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = false))
        }

        while (turn.canRunNextStep()) {
            turn.beginStep()
            val stepResult = runStep(definitions, turn.toolTurns) { chunk ->
                val liveUsage = if (chunk.usage != null) turn.onStreamUsage(chunk.usage) else null
                onChunk(if (liveUsage != null) chunk.copy(usage = liveUsage) else chunk)
            }
            turn.commitStepUsage(stepResult.usage)
            turn.appendStepThinking(stepResult.thinking)

            if (stepResult.toolCalls.isEmpty()) {
                return turn.toResult(finalText = stepResult.text, isTruncated = stepResult.isTruncated)
            }

            val outputs = mutableListOf<ToolCallOutput>()
            var toolsUpdated = false
            for (call in stepResult.toolCalls) {
                val tool = toolMap[call.name]
                if (tool == null) {
                    val missingMsg = "Hata: '${call.name}' adında kayıtlı bir araç bulunamadı."
                    turn.addTraceLine("**${call.name}** — Araç bulunamadı")
                    onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = true))
                    outputs.add(ToolCallOutput(call.id, call.name, missingMsg, isError = true))
                    continue
                }

                val argsObj = JsonSafe.parse(call.argumentsJson).asObj() ?: buildJsonObject {}
                if (!turn.tryRegisterToolCall(call.name, argsObj)) {
                    val repeatMsg = "Bu araç aynı parametrelerle zaten çağrıldı, mevcut sonuçla devam et."
                    turn.addTraceLine("**${call.name}**: Aynı parametrelerle tekrarlanan çağrı engellendi")
                    onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = true))
                    outputs.add(ToolCallOutput(call.id, call.name, repeatMsg, isError = true))
                    continue
                }

                val approvalMeta = tool.approvalMetadata
                if (approvalMeta != null && approvalMeta.requiresApproval && approvalMeta.serverId !in sessionTrustedServers) {
                    val req = ToolApprovalRequest(
                        serverId = approvalMeta.serverId,
                        serverName = approvalMeta.serverName,
                        toolName = call.name,
                        remoteToolName = approvalMeta.remoteToolName,
                        argumentsPreview = formatArgumentsPreview(argsObj)
                    )
                    val decision = onApprovalRequired?.invoke(req) ?: ToolApprovalDecision.DENY
                    when (decision) {
                        ToolApprovalDecision.ALLOW_ONCE -> Unit
                        ToolApprovalDecision.TRUST_SERVER -> sessionTrustedServers.add(approvalMeta.serverId)
                        ToolApprovalDecision.DENY -> {
                            val deniedMsg = "Kullanıcı '${approvalMeta.serverName}/${approvalMeta.remoteToolName}' aracının çalıştırılmasını reddetti."
                            turn.addTraceLine("**${call.name}**: Kullanıcı tarafından reddedildi")
                            onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = true))
                            outputs.add(ToolCallOutput(call.id, call.name, deniedMsg, isError = true))
                            continue
                        }
                    }
                }

                onTraceUpdate(
                    AgentTraceUpdate(
                        traceMarkdown = turn.previewTraceWith("**${call.name}** çalıştırılıyor..."),
                        sourceCount = turn.sourceCount,
                        isRunningTool = true
                    )
                )

                val execResult = try {
                    tool.execute(argsObj)
                } catch (e: CancellationException) {
                    throw e
                } catch (err: Throwable) {
                    ToolExecutionResult(
                        content = "Araç çalıştırma hatası (${call.name}): ${err.message ?: "Bilinmeyen hata"}",
                        summary = "${call.name} hatası: ${err.message ?: "Bilinmeyen hata"}",
                        isError = true
                    )
                }

                if (execResult.discoveredTools.isNotEmpty()) {
                    execResult.discoveredTools.forEach { newTool ->
                        if (!toolMap.containsKey(newTool.definition.name)) {
                            toolMap[newTool.definition.name] = newTool
                            toolsUpdated = true
                        }
                    }
                }

                val formattedTrace = buildString {
                    append("**${call.name}**: ${execResult.summary}")
                    if (execResult.sources.isNotEmpty()) {
                        execResult.sources.forEach { src -> append("\n- ").append(src) }
                    }
                }
                turn.addTraceLine(formattedTrace)
                turn.recordToolSources(execResult.sources, execResult.isError)
                onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = true))

                outputs.add(
                    ToolCallOutput(
                        callId = call.id,
                        toolName = call.name,
                        content = execResult.content,
                        isError = execResult.isError
                    )
                )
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
                    results = outputs
                )
            )
            onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = false))
        }

        // Step budget exhausted while tools were still requested: force one final answer without tools
        turn.addTraceLine("Maksimum araç adımı ($maxSteps) sınırına ulaşıldı; toplanan verilerle yanıt derleniyor.")
        onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = false))

        val synthesis = runStep(emptyList(), turn.toolTurns) { chunk ->
            val liveUsage = if (chunk.usage != null) turn.onStreamUsage(chunk.usage) else null
            onChunk(if (liveUsage != null) chunk.copy(usage = liveUsage) else chunk)
        }
        turn.commitStepUsage(synthesis.usage)
        turn.appendStepThinking(synthesis.thinking)

        return turn.toResult(finalText = synthesis.text, isTruncated = synthesis.isTruncated)
    }

    private fun formatArgumentsPreview(args: JsonObject): String {
        if (args.isEmpty()) return "{}"
        return args.entries.joinToString("\n") { (k, v) ->
            "$k: ${v.toString().take(120)}"
        }.take(360)
    }

    companion object {
        const val DEFAULT_MAX_STEPS = 6
    }
}
