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
import com.titaniumai.app.ai.trace.TraceStep
import com.titaniumai.app.ai.trace.TraceStepStatus
import com.titaniumai.app.ai.trace.TraceStepType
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
            val traceLine: String,
            val traceStep: TraceStep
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
                turn.addTraceStep(prepared.traceStep)
                onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = false, steps = turn.traceSteps, inFlightToolCount = 0))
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
                val peekTaintBlocked = peekTool != null &&
                    (isPrivateDataTool(calls[j], peekTool) || (turn.taintedWithPrivateData && isOutboundWebTool(calls[j], peekTool)))
                val peekParallelEligible = peekTool != null &&
                    peekTool.isReadOnly &&
                    !peekTaintBlocked &&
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
                        turn.addTraceStep(nextPrep.traceStep)
                        onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = false, steps = turn.traceSteps, inFlightToolCount = 0))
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
                val runningSteps = groupItems.map { item -> runningStepFor(item.call, item.tool.traceType) }
                val namesLabel = groupItems.joinToString(", ") { it.call.name }
                onTraceUpdate(
                    AgentTraceUpdate(
                        traceMarkdown = turn.previewTraceWith("**$namesLabel** paralel çalıştırılıyor..."),
                        sourceCount = turn.sourceCount,
                        isRunningTool = true,
                        steps = turn.previewStepsWith(runningSteps),
                        inFlightToolCount = groupItems.size
                    )
                )
                val rawResults = coroutineScope {
                    groupItems.map { item ->
                        async { semaphore.withPermit { runToolSafely(item.call, item.tool, item.argsObj) } }
                    }.awaitAll()
                }
                groupItems.forEachIndexed { offset, item ->
                    val clipped = budget.recordAndClip(item.call.name, rawResults[offset])
                    if (!clipped.isError && isPrivateDataTool(item.call, item.tool)) {
                        turn.markTaintedWithPrivateData()
                    }
                    appendTrace(turn, item.call, item.tool.traceType, clipped)
                    outputsByIndex[groupIndices[offset]] = ToolCallOutput(
                        callId = item.call.id, toolName = item.call.name,
                        content = clipped.content, isError = clipped.isError
                    )
                    discovered.addAll(clipped.discoveredTools)
                }
                onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = false, steps = turn.traceSteps, inFlightToolCount = 0))
            }
            i = j
        }

        return StepToolBatchResult(outputs = outputsByIndex.filterNotNull(), discoveredTools = discovered)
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
                traceLine = "**${call.name}** — Araç bulunamadı",
                traceStep = failedStep(call, TraceStepType.TOOL, "Araç bulunamadı")
            )

        val argsObj = JsonSafe.parse(call.argumentsJson).asObj() ?: buildJsonObject {}
        if (!turn.tryRegisterToolCall(call.name, argsObj)) {
            return PreparedCall.Immediate(
                call = call,
                output = ToolCallOutput(call.id, call.name, "Bu araç aynı parametrelerle zaten çağrıldı, mevcut sonuçla devam et.", isError = true),
                traceLine = "**${call.name}**: Aynı parametrelerle tekrarlanan çağrı engellendi",
                traceStep = failedStep(call, tool.traceType, "Tekrarlanan çağrı engellendi")
            )
        }

        val taintNeedsApproval = turn.taintedWithPrivateData && isOutboundWebTool(call, tool)
        val approvalMeta = tool.approvalMetadata
        val needsPrompt = taintNeedsApproval || (approvalMeta != null && approvalMeta.requiresApproval && approvalMeta.serverId !in sessionTrustedServers)
        if (needsPrompt) {
            val req = if (taintNeedsApproval) {
                ToolApprovalRequest(
                    serverId = "web_egress_guard",
                    serverName = "Dış Web İsteği",
                    toolName = call.name,
                    remoteToolName = call.name,
                    argumentsPreview = formatArgumentsPreview(argsObj),
                    reason = "Bu turda özel veri (GitHub/MCP) okunduğu için dış web isteği veri sızdırma koruması gereği onayınıza sunuluyor.",
                    allowTrustServer = false
                )
            } else {
                ToolApprovalRequest(
                    serverId = approvalMeta!!.serverId,
                    serverName = approvalMeta.serverName,
                    toolName = call.name,
                    remoteToolName = approvalMeta.remoteToolName,
                    argumentsPreview = formatArgumentsPreview(argsObj)
                )
            }
            when (onApprovalRequired?.invoke(req) ?: ToolApprovalDecision.DENY) {
                ToolApprovalDecision.ALLOW_ONCE -> Unit
                ToolApprovalDecision.TRUST_SERVER -> if (!taintNeedsApproval && approvalMeta != null) sessionTrustedServers.add(approvalMeta.serverId)
                ToolApprovalDecision.DENY -> {
                    val deniedMsg = if (taintNeedsApproval) {
                        "Kullanıcı özel veri okunan turda '${call.name}' dış web isteğini reddetti."
                    } else {
                        "Kullanıcı '${approvalMeta!!.serverName}/${approvalMeta.remoteToolName}' aracının çalıştırılmasını reddetti."
                    }
                    return PreparedCall.Immediate(
                        call = call,
                        output = ToolCallOutput(call.id, call.name, deniedMsg, isError = true),
                        traceLine = "**${call.name}**: Kullanıcı tarafından reddedildi",
                        traceStep = failedStep(call, tool.traceType, "Kullanıcı tarafından reddedildi")
                    )
                }
            }
        }

        val budgetBlock = budget.tryAcquireCall(call.name, approvalMeta?.serverId)
        if (budgetBlock != null) {
            return PreparedCall.Immediate(
                call = call,
                output = ToolCallOutput(call.id, call.name, budgetBlock, isError = true),
                traceLine = "**${call.name}**: Bütçe/hata koruması nedeniyle durduruldu",
                traceStep = failedStep(call, tool.traceType, "Bütçe sınırı nedeniyle durduruldu")
            )
        }

        val parallelSafe = tool.isReadOnly && !needsPrompt && !isPrivateDataTool(call, tool)
        if (needsPrompt) {
            onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = true, steps = turn.traceSteps, inFlightToolCount = 1))
        }
        return PreparedCall.Runnable(call, tool, argsObj, canRunParallel = parallelSafe)
    }

    private suspend fun executeOne(
        item: PreparedCall.Runnable,
        turn: AgentTurn,
        budget: AgentBudgetTracker,
        onTraceUpdate: (AgentTraceUpdate) -> Unit
    ): Pair<ToolCallOutput, List<AppTool>> {
        val running = runningStepFor(item.call, item.tool.traceType)
        onTraceUpdate(
            AgentTraceUpdate(
                traceMarkdown = turn.previewTraceWith("**${item.call.name}** çalıştırılıyor..."),
                sourceCount = turn.sourceCount,
                isRunningTool = true,
                steps = turn.previewStepsWith(listOf(running)),
                inFlightToolCount = 1
            )
        )
        val raw = runToolSafely(item.call, item.tool, item.argsObj)
        val clipped = budget.recordAndClip(item.call.name, raw)
        if (!clipped.isError && isPrivateDataTool(item.call, item.tool)) {
            turn.markTaintedWithPrivateData()
        }
        appendTrace(turn, item.call, item.tool.traceType, clipped)
        onTraceUpdate(AgentTraceUpdate(turn.traceMarkdown, turn.sourceCount, isRunningTool = false, steps = turn.traceSteps, inFlightToolCount = 0))
        return ToolCallOutput(
            callId = item.call.id, toolName = item.call.name,
            content = clipped.content, isError = clipped.isError
        ) to clipped.discoveredTools
    }

    private fun isPrivateDataTool(call: ToolCallRequest, tool: AppTool): Boolean =
        tool.canReadPrivateData ||
            call.name == "github_repo_tree" ||
            call.name == "github_read_file" ||
            tool.traceType == TraceStepType.MCP

    private fun isOutboundWebTool(call: ToolCallRequest, tool: AppTool): Boolean =
        tool.isOutboundWebTool || call.name == "web_search" || call.name == "web_read_page"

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
            summary = "${humanTitle(call.name, tool.traceType)} hatası",
            isError = true,
            traceType = tool.traceType
        )
    }

    private fun appendTrace(turn: AgentTurn, call: ToolCallRequest, fallbackType: TraceStepType, result: ToolExecutionResult) {
        val resolvedType = if (result.traceType != TraceStepType.TOOL) result.traceType else fallbackType
        val title = humanTitle(call.name, resolvedType)
        val summary = result.summary.trim().ifBlank { title }
        val step = TraceStep(
            id = call.id,
            type = resolvedType,
            title = title,
            summary = summary,
            status = if (result.isError) TraceStepStatus.FAILED else TraceStepStatus.COMPLETED,
            sources = result.traceSources
        )
        turn.addTraceStep(step)
        turn.addTraceLine("**${call.name}**: $summary")
        turn.recordToolSources(result.traceSources, result.sources, resolvedType, result.isError)
        if (!result.isError && result.generatedAttachments.isNotEmpty()) turn.addGeneratedAttachments(result.generatedAttachments)
    }

    private fun runningStepFor(call: ToolCallRequest, type: TraceStepType): TraceStep {
        val title = humanTitle(call.name, type)
        return TraceStep(call.id, type, title, "$title çalışıyor...", TraceStepStatus.RUNNING)
    }

    private fun failedStep(call: ToolCallRequest, type: TraceStepType, summary: String): TraceStep =
        TraceStep(call.id, type, humanTitle(call.name, type), summary, TraceStepStatus.FAILED)

    private fun humanTitle(toolName: String, type: TraceStepType): String = when (type) {
        TraceStepType.WEB_SEARCH -> "Web araması"
        TraceStepType.GITHUB -> "GitHub"
        TraceStepType.MCP -> "MCP"
        TraceStepType.CAPABILITY -> "Yetenek"
        TraceStepType.IMAGE_GEN -> "Görsel üretimi"
        TraceStepType.TOOL -> toolName
    }

    private fun formatArgumentsPreview(args: JsonObject): String {
        if (args.isEmpty()) return "{}"
        return args.entries.joinToString("\n") { (k, v) -> "$k: ${v.toString().take(120)}" }.take(360)
    }
}
