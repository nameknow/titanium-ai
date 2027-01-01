package com.titaniumai.app.data

import com.titaniumai.app.ai.AgentLoop
import com.titaniumai.app.ai.AgentTurn
import com.titaniumai.app.ai.AiError
import com.titaniumai.app.ai.AiGateway
import com.titaniumai.app.ai.ContextWindowManager
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.McpSessionManager
import com.titaniumai.app.ai.StreamOptions
import com.titaniumai.app.ai.TokenUsage
import com.titaniumai.app.ai.ToolApprovalDecision
import com.titaniumai.app.ai.ToolApprovalRequest
import com.titaniumai.app.ai.WebSearcher
import com.titaniumai.app.ai.capabilities.ReasoningFallbackOverride
import com.titaniumai.app.ai.capabilities.ReasoningMode
import com.titaniumai.app.ai.prompt.DynamicTurnContextBuilder
import com.titaniumai.app.ai.prompt.StaticPromptBuilder
import com.titaniumai.app.ai.tools.SkillResolver
import com.titaniumai.app.ai.tools.SlashCommandParser
import com.titaniumai.app.ai.trace.ProcessPhaseResolver
import com.titaniumai.app.ai.trace.TraceStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal data class TurnExecutionRequest(
    val model: ModelSpec,
    val settings: AppSettings,
    val activeSkills: List<SkillItem>,
    val activeMcpServers: List<McpServerConfig>,
    val historyForModel: List<ChatMessage>,
    val targetAssistant: ChatMessage,
    val preloadedAttachments: Map<String, List<AttachmentItem>>,
    val detectedRepo: Pair<String, String>?,
    val isContinuation: Boolean,
    val explicitMcpIds: List<String> = emptyList(),
    val explicitSkillIds: List<String> = emptyList(),
    val onUpdate: (ChatMessage) -> Unit,
    val onDiscard: (String) -> Unit = {},
    val onNotice: (String, NoticeTone, NoticeScope) -> Unit = { _, _, _ -> },
    val onApprovalRequired: (suspend (ToolApprovalRequest) -> ToolApprovalDecision)? = null
)

internal class ChatTurnExecutor(
    private val db: ChatStore, vault: SecretStore, private val aiClient: AiGateway,
    private val webSearcher: WebSearcher, repoInspector: GitHubRepoInspector,
    mcpSessionManager: McpSessionManager, private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L }
) {
    private val agentLoop = AgentLoop(maxSteps = AgentLoop.DEFAULT_MAX_STEPS)
    private val toolAssembler = TurnToolAssembler(db, vault, webSearcher, repoInspector, mcpSessionManager, ioDispatcher)

    suspend fun executeTurn(request: TurnExecutionRequest) = executeTurn(
        model = request.model, settings = request.settings, activeSkills = request.activeSkills,
        activeMcpServers = request.activeMcpServers, historyForModel = request.historyForModel,
        targetAssistant = request.targetAssistant, preloadedAttachments = request.preloadedAttachments,
        detectedRepo = request.detectedRepo, isContinuation = request.isContinuation,
        explicitMcpIds = request.explicitMcpIds, explicitSkillIds = request.explicitSkillIds,
        onUpdate = request.onUpdate, onDiscard = request.onDiscard,
        onNotice = request.onNotice, onApprovalRequired = request.onApprovalRequired
    )

    suspend fun executeTurn(
        model: ModelSpec, settings: AppSettings, activeSkills: List<SkillItem>, activeMcpServers: List<McpServerConfig>,
        historyForModel: List<ChatMessage>, targetAssistant: ChatMessage, preloadedAttachments: Map<String, List<AttachmentItem>>,
        detectedRepo: Pair<String, String>?, isContinuation: Boolean, explicitMcpIds: List<String> = emptyList(),
        explicitSkillIds: List<String> = emptyList(), onUpdate: (ChatMessage) -> Unit, onDiscard: (String) -> Unit = {},
        onNotice: (String, NoticeTone, NoticeScope) -> Unit = { _, _, _ -> },
        onApprovalRequired: (suspend (ToolApprovalRequest) -> ToolApprovalDecision)? = null
    ) {
        var current = targetAssistant
        val startMs = clockMs()
        val textBuf = StringBuilder(if (isContinuation) targetAssistant.content else "")
        val thinkBuf = StringBuilder(if (isContinuation) targetAssistant.thinking else "")
        val effectiveRequestedEffort = if (model.reasoningCapabilities.mode == ReasoningMode.NONE) ReasoningEffort.OFF else settings.reasoningEffort
        var latestSteps: List<TraceStep> = current.traceSteps
        var inFlightTools = 0
        var thinkingStartedMs = 0L
        var thinkingDoneSec = targetAssistant.thinkingSeconds
        var thinkingForced = targetAssistant.thinkingForcedByModel
        val turn = AgentTurn(
            maxSteps = AgentLoop.DEFAULT_MAX_STEPS,
            baseUsage = TokenUsage(targetAssistant.inputTokens, targetAssistant.outputTokens, targetAssistant.cachedInputTokens),
            initialSourceCount = current.searchSourceCount,
            initialTraceSteps = current.traceSteps
        )

        try {
            val latestUserText = historyForModel.lastOrNull { it.role == MessageRole.USER }?.content.orEmpty()
            val parsedSlash = SlashCommandParser.parseInlineCommands(latestUserText, activeMcpServers, activeSkills)
            val modelHistory = if (parsedSlash.cleanedPrompt != latestUserText && historyForModel.lastOrNull()?.role == MessageRole.USER) {
                historyForModel.dropLast(1) + historyForModel.last().copy(content = parsedSlash.cleanedPrompt)
            } else historyForModel
            val resolvedMcpIds = (explicitMcpIds + parsedSlash.matchedMcpIds).distinct()
            val resolvedSkillIds = (explicitSkillIds + parsedSlash.matchedSkillIds).distinct()
            val resolvedSkills = SkillResolver.resolveForTurn(parsedSlash.cleanedPrompt, activeSkills, resolvedSkillIds)
            val preloadedSkillIds = resolvedSkills.selectedSkills.map { it.id }.toSet()
            var fastEvidenceContext = ""
            if (!isContinuation && settings.effectiveWebSearchMode == WebSearchMode.FAST && parsedSlash.cleanedPrompt.isNotBlank()) {
                val fastRes = com.titaniumai.app.ai.search.SearchFirstRunner.run(
                    prompt = parsedSlash.cleanedPrompt,
                    webSearcher = webSearcher,
                    provider = settings.webSearchProvider,
                    onStarted = { runningStep ->
                        latestSteps = turn.previewStepsWith(listOf(runningStep))
                        inFlightTools = 1
                        val phase = ProcessPhaseResolver.resolve(effectiveRequestedEffort, 1, thinkBuf.isNotEmpty(), true, textBuf.isNotEmpty(), false)
                        current = current.copy(activePhase = phase, traceSteps = latestSteps)
                        onUpdate(current)
                    }
                )
                inFlightTools = 0
                turn.addTraceStep(fastRes.traceStep)
                turn.addTraceLine(fastRes.traceMarkdown)
                turn.recordToolSources(
                    fastRes.evidence.sources, emptyList(),
                    com.titaniumai.app.ai.trace.TraceStepType.WEB_SEARCH,
                    isError = fastRes.errorMessage != null
                )
                latestSteps = turn.traceSteps
                fastEvidenceContext = fastRes.evidence.formattedContext
                val nextPhase = ProcessPhaseResolver.resolve(effectiveRequestedEffort, 0, thinkBuf.isNotEmpty(), true, textBuf.isNotEmpty(), false)
                current = current.copy(
                    searchTrace = turn.traceMarkdown, searchSourceCount = turn.sourceCount,
                    traceSteps = latestSteps, activePhase = nextPhase
                )
                onUpdate(current)
            }
            val (tools, preloadedMcpNames) = toolAssembler.assemble(
                prompt = parsedSlash.cleanedPrompt, settings = settings,
                activeMcpServers = activeMcpServers, activeSkills = activeSkills,
                explicitMcpIds = resolvedMcpIds, preloadedSkillIds = preloadedSkillIds,
                detectedRepo = detectedRepo, isContinuation = isContinuation, turn = turn,
                onSearching = {
                    val phase = ProcessPhaseResolver.resolve(effectiveRequestedEffort, 1, thinkBuf.isNotEmpty(), true, textBuf.isNotEmpty(), false)
                    current = current.copy(activePhase = phase)
                    onUpdate(current)
                }
            )
            val hydratedMap = withContext(ioDispatcher) {
                AttachmentProcessor.hydrateHistoryAttachments(historyForModel, preloadedAttachments, settings.historyImageLimit)
            }
            val rawSystem = StaticPromptBuilder.build(settings.systemPrompt, activeMcpServers)
            val baseDynamicCtx = DynamicTurnContextBuilder.build(
                detectedRepo, resolvedSkills,
                !isContinuation && settings.effectiveWebSearchMode != WebSearchMode.OFF,
                preloadedMcpNames
            )
            val dynamicCtx = listOf(baseDynamicCtx, fastEvidenceContext).filter { it.isNotBlank() }.joinToString("\n\n")
            val dynamicTokens = ContextWindowManager.estimateTokens(dynamicCtx)
            val warningNotice: (String) -> Unit = { msg -> onNotice(msg, NoticeTone.WARNING, NoticeScope.TURN) }

            var lastFlushMs = 0L
            var truncationNotified = false
            val loopResult = agentLoop.run(
                tools = tools, turn = turn, onApprovalRequired = onApprovalRequired,
                onChunk = { chunk ->
                    if (chunk.thinkingDelta.isNotEmpty()) {
                        if (thinkingStartedMs == 0L) thinkingStartedMs = clockMs()
                        if (settings.reasoningEffort == ReasoningEffort.OFF) thinkingForced = true
                        thinkBuf.append(chunk.thinkingDelta)
                    }
                    if (chunk.textDelta.isNotEmpty()) {
                        if (thinkingStartedMs > 0L && thinkingDoneSec == 0) {
                            thinkingDoneSec = ((clockMs() - thinkingStartedMs) / 1000L).toInt().coerceAtLeast(1)
                        }
                        textBuf.append(chunk.textDelta)
                    }
                    val now = clockMs()
                    if (lastFlushMs == 0L || now - lastFlushMs >= 40L) {
                        lastFlushMs = now
                        val usageNow = turn.totalUsage
                        val phase = ProcessPhaseResolver.resolve(
                            effectiveRequestedEffort, inFlightTools, thinkBuf.isNotEmpty(),
                            latestSteps.isNotEmpty() || turn.hasTrace, textBuf.isNotEmpty(), false
                        )
                        val snap = current.copy(
                            content = textBuf.toString(), thinking = thinkBuf.toString(), thinkingSeconds = thinkingDoneSec,
                            thinkingForcedByModel = thinkingForced, activePhase = phase, traceSteps = latestSteps,
                            inputTokens = usageNow.inputTokens, outputTokens = usageNow.outputTokens, cachedInputTokens = usageNow.cachedInputTokens
                        )
                        current = snap
                        onUpdate(snap)
                    }
                },
                onTraceUpdate = { update ->
                    latestSteps = update.steps
                    inFlightTools = update.inFlightToolCount
                    val phase = ProcessPhaseResolver.resolve(
                        effectiveRequestedEffort, inFlightTools, thinkBuf.isNotEmpty(),
                        latestSteps.isNotEmpty() || update.traceMarkdown.isNotBlank(), textBuf.isNotEmpty(), false
                    )
                    val snap = current.copy(
                        searchTrace = update.traceMarkdown, searchSourceCount = update.sourceCount,
                        traceSteps = latestSteps, activePhase = phase
                    )
                    current = snap
                    onUpdate(snap)
                },
                onRecoveryStep = { toolTurns, prevThinking, stepChunk ->
                    val compactedTurns = com.titaniumai.app.ai.agent.ToolTurnCompactor.compactForNextStep(toolTurns)
                    val recNote = buildString {
                        append("Önceki analizini/araştırmanı kullanarak kullanıcıya doğrudan, net ve eksiksiz nihai yanıtı yaz.")
                        if (prevThinking.isNotBlank() && compactedTurns.isEmpty()) {
                            append("\n\n[Önceki İç Analiz Özeti]\n")
                            append(prevThinking.takeLast(1500))
                        }
                    }
                    val recCtx = listOf(dynamicCtx, recNote).filter { it.isNotBlank() }.joinToString("\n\n")
                    val plan = ContextWindowManager.fitToWindow(
                        modelHistory, rawSystem, model.contextWindow, hydratedMap,
                        emptyList(), compactedTurns, extraContextTokens = ContextWindowManager.estimateTokens(recCtx)
                    )
                    aiClient.streamReply(
                        model = model, history = plan.messages, systemPrompt = plan.systemPrompt,
                        effort = ReasoningEffort.OFF, attachmentsByMessageId = plan.attachmentsByMessageId,
                        tools = emptyList(), toolTurns = compactedTurns,
                        options = StreamOptions(recCtx, targetAssistant.sessionId, ReasoningFallbackOverride.DROP_REASONING, warningNotice),
                        onChunk = stepChunk
                    )
                },
                runStep = { stepTools, toolTurns, stepChunk ->
                    val compactedTurns = com.titaniumai.app.ai.agent.ToolTurnCompactor.compactForNextStep(toolTurns)
                    val plan = ContextWindowManager.fitToWindow(
                        modelHistory, rawSystem, model.contextWindow, hydratedMap,
                        stepTools, compactedTurns, extraContextTokens = dynamicTokens
                    )
                    if (plan.wasTrimmed && (!current.contextOptimized || plan.droppedMessageCount > current.contextDroppedCount)) {
                        current = current.copy(contextOptimized = true, contextDroppedCount = maxOf(current.contextDroppedCount, plan.droppedMessageCount))
                        onUpdate(current)
                    }
                    if (!truncationNotified && !plan.truncationNotice.isNullOrBlank()) {
                        truncationNotified = true
                        onNotice(plan.truncationNotice, NoticeTone.INFO, NoticeScope.TURN)
                    }
                    aiClient.streamReply(
                        model = model, history = plan.messages, systemPrompt = plan.systemPrompt,
                        effort = settings.reasoningEffort, attachmentsByMessageId = plan.attachmentsByMessageId,
                        tools = stepTools, toolTurns = compactedTurns,
                        options = StreamOptions(dynamicCtx, targetAssistant.sessionId, onFallbackNotice = warningNotice),
                        onChunk = stepChunk
                    )
                }
            )

            val resolvedThinking = if (isContinuation) {
                listOf(targetAssistant.thinking, loopResult.combinedThinking).filter { it.isNotBlank() }.joinToString("\n\n")
            } else loopResult.combinedThinking
            val elapsedSec = if (thinkingDoneSec > 0) thinkingDoneSec
            else if (resolvedThinking.isNotEmpty()) ((clockMs() - startMs) / 1000L).toInt().coerceAtLeast(1)
            else 0
            val finalUsage = loopResult.totalUsage
            val resolvedText = textBuf.toString().ifBlank { loopResult.finalText }
            val isEmptyFailure = resolvedText.isBlank()
            val emptyErr = if (resolvedThinking.isNotBlank() || finalUsage.outputTokens > 0) {
                "Model yalnızca iç düşünme üretti ve nihai yanıtı tamamlayamadı. Yeniden dene veya farklı bir model seç."
            } else {
                "Model boş yanıt döndürdü. Yeniden dene veya farklı bir model seç."
            }
            val finalMsg = current.copy(
                content = if (isEmptyFailure) emptyErr else resolvedText,
                thinking = resolvedThinking,
                searchTrace = loopResult.traceMarkdown.ifBlank { current.searchTrace },
                searchSourceCount = loopResult.sourceCount.coerceAtLeast(current.searchSourceCount),
                traceSteps = loopResult.traceSteps.ifEmpty { latestSteps },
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
            onUpdate(finalMsg)
            withContext(ioDispatcher) { db.upsertMessage(finalMsg) }
        } catch (_: CancellationException) {
            val hasText = textBuf.isNotBlank()
            if (!hasText && thinkBuf.isBlank() && latestSteps.isEmpty() && !isContinuation) {
                onDiscard(current.id)
                return
            }
            val usageNow = turn.totalUsage
            val stopped = current.copy(
                content = textBuf.toString(), thinking = thinkBuf.toString(), traceSteps = latestSteps,
                activePhase = ProcessPhase.IDLE, isInterrupted = hasText, isTruncated = false,
                errorMessage = if (hasText) "Kullanıcı tarafından durduruldu" else "",
                inputTokens = usageNow.inputTokens, outputTokens = usageNow.outputTokens, cachedInputTokens = usageNow.cachedInputTokens
            )
            onUpdate(stopped)
            withContext(NonCancellable + ioDispatcher) { db.upsertMessage(stopped) }
        } catch (e: Exception) {
            val reason = AiError.classifyThrowable(e).userMessage
            val hasPartial = textBuf.isNotEmpty()
            val usageNow = turn.totalUsage
            val failed = current.copy(
                content = if (hasPartial) textBuf.toString() else reason, thinking = thinkBuf.toString(),
                traceSteps = latestSteps, activePhase = ProcessPhase.IDLE, isError = !hasPartial,
                isInterrupted = hasPartial, isTruncated = false, errorMessage = reason,
                inputTokens = usageNow.inputTokens, outputTokens = usageNow.outputTokens, cachedInputTokens = usageNow.cachedInputTokens
            )
            onUpdate(failed)
            withContext(ioDispatcher) { db.upsertMessage(failed) }
        }
    }
}
