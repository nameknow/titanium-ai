package com.titaniumai.app.ai.agent

import com.titaniumai.app.ai.AgentTraceUpdate
import com.titaniumai.app.ai.AgentTurn
import com.titaniumai.app.ai.AppTool
import com.titaniumai.app.ai.JsonSafe
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.ToolApprovalDecision
import com.titaniumai.app.ai.ToolApprovalRequest
import com.titaniumai.app.ai.ToolCallOutput
import com.titaniumai.app.ai.ToolCallRequest
import com.titaniumai.app.ai.ToolExecutionResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject

data class StepToolBatchResult(
    val outputs: List<ToolCallOutput>,
    val discoveredTools: List<AppTool>
)

/**
 * Executes independent read-only, approval-free tool calls concurrently (capped by
 * `maxParallelReadOnly`) while keeping approval-required and write-capable calls
 * strictly sequential in the model's requested order.
 */
object ParallelToolExecutor {
    private sealed interface PreparedCall {
        val call: ToolCallRequest

        data class Immediate(
            override val call: ToolCallRequest,
            val output: ToolCallOutput,
            val traceLine: String
        ) : PreparedCall

        data class Runnable(
            override val call: ToolCallRequest,
            val tool: AppTool,
            val argsObj: JsonObject,
            val canRunParallel: Boolean
        ) : PreparedCall
    }

    suspend fun executeBatch(
        calls: List<ToolCallRequest>,
        toolMap: Map<String, AppTool>,
        turn: AgentTurn,
        budget: AgentBudgetTracker,
        sessionTrustedServers: MutableSet<String>,
        onApprovalRequired: (suspend (ToolApprovalRequest) -> ToolApprovalDecision)?,
        onTraceUpdate: (AgentTraceUpdate) -> Unit
    ): StepToolBatchResult {
        val outputsByIndex = arrayOfNulls<ToolCallOutput>(calls.size)
        val discovered = mutableListOf<AppTool>()

        var i = 0
        while (i < calls.size) {
            val prepared = prepareSingle(calls[i], toolMap, turn, budget, sessionTrustedServers, onApprovalRequired, onTraceUpdate)
            if (prepared is PreparedCall.Immediate) {
                turn.addTraceLine(prepared.traceLine)
                onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = true))
                outputsByIndex[i] = prepared.output
                i++
                continue
            }

            val runnable = prepared as PreparedCall.Runnable
            if (!runnable.canRunParallel) {
                val res = executeOne(runnable, turn, budget, onTraceUpdate)
                outputsByIndex[i] = res.first
                discovered.addAll(res.second)
                i++
                continue
            }

            val groupIndices = mutableListOf(i)
            val groupItems = mutableListOf(runnable)
            var j = i + 1
            while (j < calls.size) {
                val peekTool = toolMap[calls[j].name]
                val peekMeta = peekTool?.approvalMetadata
                val peekParallelEligible = peekTool != null &&
                    peekTool.isReadOnly &&
                    (peekMeta == null || !peekMeta.requiresApproval || peekMeta.serverId in sessionTrustedServers)
                if (!peekParallelEligible) break
                val nextPrep = prepareSingle(calls[j], toolMap, turn, budget, sessionTrustedServers, onApprovalRequired, onTraceUpdate)
                if (nextPrep is PreparedCall.Runnable && nextPrep.canRunParallel) {
                    groupIndices.add(j)
                    groupItems.add(nextPrep)
                    j++
                } else {
                    if (nextPrep is PreparedCall.Immediate) {
                        turn.addTraceLine(nextPrep.traceLine)
                        onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = true))
                        outputsByIndex[j] = nextPrep.output
                        j++
                    }
                    break
                }
            }

            if (groupItems.size == 1) {
                val res = executeOne(groupItems.single(), turn, budget, onTraceUpdate)
                outputsByIndex[groupIndices.single()] = res.first
                discovered.addAll(res.second)
            } else {
                val semaphore = Semaphore(budget.config.maxParallelReadOnly.coerceAtLeast(1))
                val namesLabel = groupItems.joinToString(", ") { it.call.name }
                onTraceUpdate(
                    AgentTraceUpdate(
                        traceMarkdown = turn.previewTraceWith("**$namesLabel** paralel çalıştırılıyor..."),
                        sourceCount = turn.sourceCount,
                        isRunningTool = true
                    )
                )
                val rawResults = coroutineScope {
                    groupItems.map { item ->
                        async {
                            semaphore.withPermit { runToolSafely(item.call, item.tool, item.argsObj) }
                        }
                    }.awaitAll()
                }
                groupItems.forEachIndexed { offset, item ->
                    val clipped = budget.recordAndClip(item.call.name, rawResults[offset])
                    appendTrace(turn, item.call.name, clipped)
                    outputsByIndex[groupIndices[offset]] = ToolCallOutput(
                        callId = item.call.id,
                        toolName = item.call.name,
                        content = clipped.content,
                        isError = clipped.isError
                    )
                    discovered.addAll(clipped.discoveredTools)
                }
                onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = true))
            }
            i = j
        }

        return StepToolBatchResult(
            outputs = outputsByIndex.filterNotNull(),
            discoveredTools = discovered
        )
    }

    private suspend fun prepareSingle(
        call: ToolCallRequest,
        toolMap: Map<String, AppTool>,
        turn: AgentTurn,
        budget: AgentBudgetTracker,
        sessionTrustedServers: MutableSet<String>,
        onApprovalRequired: (suspend (ToolApprovalRequest) -> ToolApprovalDecision)?,
        onTraceUpdate: (AgentTraceUpdate) -> Unit
    ): PreparedCall {
        val tool = toolMap[call.name]
            ?: return PreparedCall.Immediate(
                call = call,
                output = ToolCallOutput(call.id, call.name, "Hata: '${call.name}' adında kayıtlı bir araç bulunamadı.", isError = true),
                traceLine = "**${call.name}** — Araç bulunamadı"
            )

        val argsObj = JsonSafe.parse(call.argumentsJson).asObj() ?: buildJsonObject {}
        if (!turn.tryRegisterToolCall(call.name, argsObj)) {
            return PreparedCall.Immediate(
                call = call,
                output = ToolCallOutput(call.id, call.name, "Bu araç aynı parametrelerle zaten çağrıldı, mevcut sonuçla devam et.", isError = true),
                traceLine = "**${call.name}**: Aynı parametrelerle tekrarlanan çağrı engellendi"
            )
        }

        val approvalMeta = tool.approvalMetadata
        val needsPrompt = approvalMeta != null && approvalMeta.requiresApproval && approvalMeta.serverId !in sessionTrustedServers
        if (needsPrompt) {
            val req = ToolApprovalRequest(
                serverId = approvalMeta!!.serverId,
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
                    return PreparedCall.Immediate(
                        call = call,
                        output = ToolCallOutput(call.id, call.name, deniedMsg, isError = true),
                        traceLine = "**${call.name}**: Kullanıcı tarafından reddedildi"
                    )
                }
            }
        }

        val budgetBlock = budget.tryAcquireCall(call.name, approvalMeta?.serverId)
        if (budgetBlock != null) {
            return PreparedCall.Immediate(
                call = call,
                output = ToolCallOutput(call.id, call.name, budgetBlock, isError = true),
                traceLine = "**${call.name}**: Bütçe/hata koruması nedeniyle durduruldu"
            )
        }

        val parallelSafe = tool.isReadOnly && !needsPrompt
        if (needsPrompt) onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = true))
        return PreparedCall.Runnable(call, tool, argsObj, canRunParallel = parallelSafe)
    }

    private suspend fun executeOne(
        item: PreparedCall.Runnable,
        turn: AgentTurn,
        budget: AgentBudgetTracker,
        onTraceUpdate: (AgentTraceUpdate) -> Unit
    ): Pair<ToolCallOutput, List<AppTool>> {
        onTraceUpdate(
            AgentTraceUpdate(
                traceMarkdown = turn.previewTraceWith("**${item.call.name}** çalıştırılıyor..."),
                sourceCount = turn.sourceCount,
                isRunningTool = true
            )
        )
        val raw = runToolSafely(item.call, item.tool, item.argsObj)
        val clipped = budget.recordAndClip(item.call.name, raw)
        appendTrace(turn, item.call.name, clipped)
        onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = true))
        return ToolCallOutput(
            callId = item.call.id,
            toolName = item.call.name,
            content = clipped.content,
            isError = clipped.isError
        ) to clipped.discoveredTools
    }

    private suspend fun runToolSafely(
        call: ToolCallRequest,
        tool: AppTool,
        argsObj: JsonObject
    ): ToolExecutionResult = try {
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

    private fun appendTrace(turn: AgentTurn, toolName: String, result: ToolExecutionResult) {
        val formattedTrace = buildString {
            append("**$toolName**: ${result.summary}")
            if (result.sources.isNotEmpty()) {
                result.sources.forEach { src -> append("\n- ").append(src) }
            }
        }
        turn.addTraceLine(formattedTrace)
        turn.recordToolSources(result.sources, result.isError)
    }

    private fun formatArgumentsPreview(args: JsonObject): String {
        if (args.isEmpty()) return "{}"
        return args.entries.joinToString("\n") { (k, v) ->
            "$k: ${v.toString().take(120)}"
        }.take(360)
    }
}
