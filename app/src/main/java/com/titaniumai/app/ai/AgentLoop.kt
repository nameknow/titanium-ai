package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.asObj
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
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
    val isTruncated: Boolean = false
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
        onChunk: (StreamChunk) -> Unit,
        onTraceUpdate: (AgentTraceUpdate) -> Unit,
        runStep: AgentStepRunner
    ): AgentLoopResult {
        val toolMap = tools.associateBy { it.definition.name }
        val definitions = tools.map { it.definition }
        val toolTurns = mutableListOf<ToolTurnRecord>()
        val traceLines = initialTraceLines.toMutableList()
        val executedCallSignatures = mutableSetOf<Pair<String, String>>()
        var sourceCount = initialSourceCount
        val fullThinking = StringBuilder()
        var lastText = ""
        var totalUsage = TokenUsage()
        var steps = 0

        if (traceLines.isNotEmpty()) {
            onTraceUpdate(AgentTraceUpdate(traceLines.joinToString("\n\n"), sourceCount, isRunningTool = false))
        }

        while (steps < maxSteps) {
            steps++
            val stepResult = runStep(definitions, toolTurns.toList()) { chunk ->
                if (chunk.usage != null) {
                    totalUsage = totalUsage.merge(chunk.usage)
                }
                onChunk(chunk)
            }
            totalUsage = totalUsage.merge(stepResult.usage)
            if (stepResult.thinking.isNotEmpty()) {
                if (fullThinking.isNotEmpty()) fullThinking.append("\n\n")
                fullThinking.append(stepResult.thinking)
            }

            if (stepResult.toolCalls.isEmpty()) {
                lastText = stepResult.text
                return AgentLoopResult(
                    finalText = lastText,
                    combinedThinking = fullThinking.toString(),
                    traceMarkdown = traceLines.joinToString("\n\n"),
                    sourceCount = sourceCount,
                    totalUsage = totalUsage,
                    stepsExecuted = steps,
                    isTruncated = stepResult.isTruncated
                )
            }

            val outputs = mutableListOf<ToolCallOutput>()
            for (call in stepResult.toolCalls) {
                val tool = toolMap[call.name]
                if (tool == null) {
                    val missingMsg = "Hata: '${call.name}' adında kayıtlı bir araç bulunamadı."
                    traceLines.add("**${call.name}** — Araç bulunamadı")
                    onTraceUpdate(AgentTraceUpdate(traceLines.joinToString("\n\n"), sourceCount, isRunningTool = true))
                    outputs.add(ToolCallOutput(call.id, call.name, missingMsg, isError = true))
                    continue
                }

                val argsObj = JsonSafe.parse(call.argumentsJson).asObj() ?: buildJsonObject {}
                val signature = call.name to normalizeJson(argsObj)
                if (!executedCallSignatures.add(signature)) {
                    val repeatMsg = "Bu araç aynı parametrelerle zaten çağrıldı, mevcut sonuçla devam et."
                    traceLines.add("**${call.name}**: Aynı parametrelerle tekrarlanan çağrı engellendi")
                    onTraceUpdate(AgentTraceUpdate(traceLines.joinToString("\n\n"), sourceCount, isRunningTool = true))
                    outputs.add(ToolCallOutput(call.id, call.name, repeatMsg, isError = true))
                    continue
                }

                val runningEntry = "**${call.name}** çalıştırılıyor..."
                onTraceUpdate(
                    AgentTraceUpdate(
                        traceMarkdown = (traceLines + runningEntry).joinToString("\n\n"),
                        sourceCount = sourceCount,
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

                val formattedTrace = buildString {
                    append("**${call.name}**: ${execResult.summary}")
                    if (execResult.sources.isNotEmpty()) {
                        execResult.sources.forEach { src ->
                            append("\n- ").append(src)
                        }
                    }
                }
                traceLines.add(formattedTrace)
                sourceCount += execResult.sources.size.coerceAtLeast(if (execResult.isError) 0 else 1)
                onTraceUpdate(AgentTraceUpdate(traceLines.joinToString("\n\n"), sourceCount, isRunningTool = true))

                outputs.add(
                    ToolCallOutput(
                        callId = call.id,
                        toolName = call.name,
                        content = execResult.content,
                        isError = execResult.isError
                    )
                )
            }

            toolTurns.add(
                ToolTurnRecord(
                    assistantText = stepResult.text,
                    assistantThinking = stepResult.thinking,
                    calls = stepResult.toolCalls,
                    results = outputs
                )
            )
            onTraceUpdate(AgentTraceUpdate(traceLines.joinToString("\n\n"), sourceCount, isRunningTool = false))
        }

        // Step budget exhausted while tools were still requested: force one final answer without tools
        traceLines.add("Maksimum araç adımı ($maxSteps) sınırına ulaşıldı; toplanan verilerle yanıt derleniyor.")
        onTraceUpdate(AgentTraceUpdate(traceLines.joinToString("\n\n"), sourceCount, isRunningTool = false))

        val synthesis = runStep(emptyList(), toolTurns.toList()) { chunk ->
            if (chunk.usage != null) totalUsage = totalUsage.merge(chunk.usage)
            onChunk(chunk)
        }
        totalUsage = totalUsage.merge(synthesis.usage)
        if (synthesis.thinking.isNotEmpty()) {
            if (fullThinking.isNotEmpty()) fullThinking.append("\n\n")
            fullThinking.append(synthesis.thinking)
        }
        lastText = synthesis.text

        return AgentLoopResult(
            finalText = lastText,
            combinedThinking = fullThinking.toString(),
            traceMarkdown = traceLines.joinToString("\n\n"),
            sourceCount = sourceCount,
            totalUsage = totalUsage,
            stepsExecuted = steps,
            isTruncated = synthesis.isTruncated
        )
    }

    companion object {
        const val DEFAULT_MAX_STEPS = 6

        internal fun normalizeJson(element: JsonElement): String = when (element) {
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
