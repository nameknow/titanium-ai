package com.titaniumai.app.data

import com.titaniumai.app.ai.AgentLoop
import com.titaniumai.app.ai.AgentTurn
import com.titaniumai.app.ai.AiError
import com.titaniumai.app.ai.AiGateway
import com.titaniumai.app.ai.ContextWindowManager
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.ImageGenProtocol
import com.titaniumai.app.ai.McpSessionManager
import com.titaniumai.app.ai.StreamChunk
import com.titaniumai.app.ai.StreamOptions
import com.titaniumai.app.ai.TokenUsage
import com.titaniumai.app.ai.ToolApprovalDecision
import com.titaniumai.app.ai.ToolApprovalRequest
import com.titaniumai.app.ai.WebSearcher
import com.titaniumai.app.ai.agent.ToolTurnCompactor
import com.titaniumai.app.ai.capabilities.ReasoningFallbackOverride
import com.titaniumai.app.ai.capabilities.ReasoningMode
import com.titaniumai.app.ai.prompt.DynamicTurnContextBuilder
import com.titaniumai.app.ai.prompt.StaticPromptBuilder
import com.titaniumai.app.ai.search.SearchFirstRunner
import com.titaniumai.app.ai.tools.McpToolSelector
import com.titaniumai.app.ai.tools.SkillResolver
import com.titaniumai.app.ai.tools.SlashCommandParser
import com.titaniumai.app.ai.trace.ProcessPhaseResolver
import com.titaniumai.app.ai.trace.TraceStep
import com.titaniumai.app.ai.trace.TraceStepStatus
import com.titaniumai.app.ai.trace.TraceStepType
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
    val availableModels: List<ModelSpec> = emptyList(),
    val onUpdate: (ChatMessage) -> Unit,
    val onDiscard: (String) -> Unit = {},
    val onNotice: (String, NoticeTone, NoticeScope) -> Unit = { _, _, _ -> },
    val onApprovalRequired: (suspend (ToolApprovalRequest) -> ToolApprovalDecision)? = null
)

internal class ChatTurnExecutor(
    private val db: ChatStore, private val vault: SecretStore, private val aiClient: AiGateway,
    private val webSearcher: WebSearcher, repoInspector: GitHubRepoInspector,
    mcpSessionManager: McpSessionManager, private val saveGeneratedImage: ((String, String, ByteArray) -> StoredAttachment?)? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L }
) {
    private val agentLoop = AgentLoop(maxSteps = AgentLoop.DEFAULT_MAX_STEPS)
    private val toolAssembler = TurnToolAssembler(db, vault, webSearcher, repoInspector, mcpSessionManager, ioDispatcher)

    suspend fun executeTurn(request: TurnExecutionRequest) {
        val model = request.model
        val settings = request.settings
        val targetAssistant = request.targetAssistant
        var current = targetAssistant
        val startMs = clockMs()
        val textBuf = StringBuilder(if (request.isContinuation) targetAssistant.content else "")
        val thinkBuf = StringBuilder(if (request.isContinuation) targetAssistant.thinking else "")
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
        val warningNotice: (String) -> Unit = { msg -> request.onNotice(msg, NoticeTone.WARNING, NoticeScope.TURN) }

        fun pushChunk(chunk: StreamChunk) {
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
        }

        try {
            val latestUserText = request.historyForModel.lastOrNull { it.role == MessageRole.USER }?.content.orEmpty()
            if (model.category == ModelCategory.IMAGE_GEN && !request.isContinuation) {
                executeDirectImageTurn(request, model, latestUserText, current)
                return
            }
            val parsedSlash = SlashCommandParser.parseInlineCommands(latestUserText, request.activeMcpServers, request.activeSkills)
            val modelHistory = if (parsedSlash.cleanedPrompt != latestUserText && request.historyForModel.lastOrNull()?.role == MessageRole.USER) {
                request.historyForModel.dropLast(1) + request.historyForModel.last().copy(content = parsedSlash.cleanedPrompt)
            } else request.historyForModel
            val resolvedMcpIds = (request.explicitMcpIds + parsedSlash.matchedMcpIds).distinct()
            val resolvedSkillIds = (request.explicitSkillIds + parsedSlash.matchedSkillIds).distinct()
            val resolvedSkills = SkillResolver.resolveForTurn(parsedSlash.cleanedPrompt, request.activeSkills, resolvedSkillIds)
            var fastEvidenceContext = ""
            val preloadMcpPreview = if (request.activeMcpServers.isEmpty()) emptyList()
            else McpToolSelector.selectPreloadServers(parsedSlash.cleanedPrompt, request.activeMcpServers, resolvedMcpIds)
            val skipFastWeb = request.detectedRepo != null || resolvedMcpIds.isNotEmpty() || preloadMcpPreview.isNotEmpty()
            if (!request.isContinuation && !skipFastWeb && settings.effectiveWebSearchMode == WebSearchMode.FAST && parsedSlash.cleanedPrompt.isNotBlank()) {
                val fastRes = SearchFirstRunner.run(parsedSlash.cleanedPrompt, webSearcher, settings.webSearchProvider) { running ->
                    latestSteps = turn.previewStepsWith(listOf(running)); inFlightTools = 1
                    current = current.copy(activePhase = ProcessPhaseResolver.resolve(effectiveRequestedEffort, 1, thinkBuf.isNotEmpty(), true, textBuf.isNotEmpty(), false), traceSteps = latestSteps)
                    request.onUpdate(current)
                }
                inFlightTools = 0
                turn.addTraceStep(fastRes.traceStep); turn.addTraceLine(fastRes.traceMarkdown)
                turn.recordToolSources(fastRes.evidence.sources, emptyList(), TraceStepType.WEB_SEARCH, isError = fastRes.errorMessage != null)
                latestSteps = turn.traceSteps; fastEvidenceContext = fastRes.evidence.formattedContext
                current = current.copy(searchTrace = turn.traceMarkdown, searchSourceCount = turn.sourceCount, traceSteps = latestSteps, activePhase = ProcessPhaseResolver.resolve(effectiveRequestedEffort, 0, thinkBuf.isNotEmpty(), true, textBuf.isNotEmpty(), false))
                request.onUpdate(current)
            }
            val (tools, preloadedMcpNames) = toolAssembler.assemble(
                prompt = parsedSlash.cleanedPrompt, settings = settings, activeMcpServers = request.activeMcpServers,
                activeSkills = request.activeSkills, explicitMcpIds = resolvedMcpIds,
                preloadedSkillIds = resolvedSkills.selectedSkills.map { it.id }.toSet(), detectedRepo = request.detectedRepo,
                isContinuation = request.isContinuation, turn = turn,
                availableModels = request.availableModels.ifEmpty { DefaultCatalog.models },
                saveGeneratedImage = saveGeneratedImage,
                onWarning = warningNotice,
                onSearching = {
                    current = current.copy(activePhase = ProcessPhaseResolver.resolve(effectiveRequestedEffort, 1, thinkBuf.isNotEmpty(), true, textBuf.isNotEmpty(), false))
                    request.onUpdate(current)
                }
            )
            val hydratedMap = withContext(ioDispatcher) { AttachmentProcessor.hydrateHistoryAttachments(request.historyForModel, request.preloadedAttachments, settings.historyImageLimit) }
            val rawSystem = StaticPromptBuilder.build(settings.systemPrompt, request.activeMcpServers)
            val baseDynamicCtx = DynamicTurnContextBuilder.build(request.detectedRepo, resolvedSkills, !request.isContinuation && settings.effectiveWebSearchMode != WebSearchMode.OFF, preloadedMcpNames, settings.thinkingStyle)
            val dynamicCtx = listOf(baseDynamicCtx, fastEvidenceContext).filter { it.isNotBlank() }.joinToString("\n\n")
            val dynamicTokens = ContextWindowManager.estimateTokens(dynamicCtx)
            var lastFlushMs = 0L
            var truncationNotified = false
            val onStreamChunk: (StreamChunk) -> Unit = { chunk ->
                pushChunk(chunk)
                val now = clockMs()
                if (lastFlushMs == 0L || now - lastFlushMs >= 40L) {
                    lastFlushMs = now; val usageNow = turn.totalUsage
                    val phase = ProcessPhaseResolver.resolve(effectiveRequestedEffort, inFlightTools, thinkBuf.isNotEmpty(), latestSteps.isNotEmpty() || turn.hasTrace, textBuf.isNotEmpty(), false)
                    current = current.copy(content = textBuf.toString(), thinking = thinkBuf.toString(), thinkingSeconds = thinkingDoneSec, thinkingForcedByModel = thinkingForced, activePhase = phase, traceSteps = latestSteps, inputTokens = usageNow.inputTokens, outputTokens = usageNow.outputTokens, cachedInputTokens = usageNow.cachedInputTokens)
                    request.onUpdate(current)
                }
            }

            val loopResult = agentLoop.run(
                    tools = tools, turn = turn, onApprovalRequired = request.onApprovalRequired, onChunk = onStreamChunk,
                    onTraceUpdate = { update ->
                        latestSteps = update.steps; inFlightTools = update.inFlightToolCount
                        val phase = ProcessPhaseResolver.resolve(effectiveRequestedEffort, inFlightTools, thinkBuf.isNotEmpty(), latestSteps.isNotEmpty() || update.traceMarkdown.isNotBlank(), textBuf.isNotEmpty(), false)
                        current = current.copy(searchTrace = update.traceMarkdown, searchSourceCount = update.sourceCount, traceSteps = latestSteps, activePhase = phase)
                        request.onUpdate(current)
                    },
                    onRecoveryStep = { toolTurns, prevThinking, stepChunk ->
                        val compacted = ToolTurnCompactor.compactForNextStep(toolTurns)
                        val recNote = buildString {
                            append("Önceki analizini/araştırmanı kullanarak kullanıcıya doğrudan, net ve eksiksiz nihai yanıtı yaz.")
                            if (prevThinking.isNotBlank() && compacted.isEmpty()) append("\n\n[Önceki İç Analiz Özeti]\n${prevThinking.takeLast(1500)}")
                        }
                        val recCtx = listOf(dynamicCtx, recNote).filter { it.isNotBlank() }.joinToString("\n\n")
                        val plan = ContextWindowManager.fitToWindow(modelHistory, rawSystem, model.contextWindow, hydratedMap, emptyList(), compacted, extraContextTokens = ContextWindowManager.estimateTokens(recCtx))
                        aiClient.streamReply(model, plan.messages, plan.systemPrompt, ReasoningEffort.OFF, plan.attachmentsByMessageId, emptyList(), compacted, StreamOptions(recCtx, targetAssistant.sessionId, ReasoningFallbackOverride.DROP_REASONING, warningNotice), stepChunk)
                    },
                    runStep = { stepTools, toolTurns, stepChunk ->
                        val compacted = ToolTurnCompactor.compactForNextStep(toolTurns)
                        val plan = ContextWindowManager.fitToWindow(modelHistory, rawSystem, model.contextWindow, hydratedMap, stepTools, compacted, extraContextTokens = dynamicTokens)
                        if (plan.wasTrimmed && (!current.contextOptimized || plan.droppedMessageCount > current.contextDroppedCount)) {
                            current = current.copy(contextOptimized = true, contextDroppedCount = maxOf(current.contextDroppedCount, plan.droppedMessageCount))
                            request.onUpdate(current)
                        }
                        if (!truncationNotified && !plan.truncationNotice.isNullOrBlank()) {
                            truncationNotified = true; request.onNotice(plan.truncationNotice, NoticeTone.INFO, NoticeScope.TURN)
                        }
                        aiClient.streamReply(model, plan.messages, plan.systemPrompt, settings.reasoningEffort, plan.attachmentsByMessageId, stepTools, compacted, StreamOptions(dynamicCtx, targetAssistant.sessionId, onFallbackNotice = warningNotice), stepChunk)
                }
            )

            val resolvedThinking = if (request.isContinuation) listOf(targetAssistant.thinking, loopResult.combinedThinking).filter { it.isNotBlank() }.joinToString("\n\n") else loopResult.combinedThinking
            val elapsedSec = if (thinkingDoneSec > 0) thinkingDoneSec else if (resolvedThinking.isNotEmpty()) ((clockMs() - startMs) / 1000L).toInt().coerceAtLeast(1) else 0
            val finalUsage = loopResult.totalUsage
            val generatedImgs = loopResult.generatedAttachments
            val resolvedText = textBuf.toString().ifBlank { loopResult.finalText }
                .ifBlank { if (generatedImgs.isNotEmpty()) "Görsel üretildi." else "" }
            val isEmptyFailure = resolvedText.isBlank() && generatedImgs.isEmpty()
            val emptyErr = if (resolvedThinking.isNotBlank() || finalUsage.outputTokens > 0) "Model yalnızca iç düşünme üretti ve nihai yanıtı tamamlayamadı. Yeniden dene veya farklı bir model seç." else "Model boş yanıt döndürdü. Yeniden dene veya farklı bir model seç."
            val finalMsg = current.copy(
                content = if (isEmptyFailure) emptyErr else resolvedText, thinking = resolvedThinking,
                searchTrace = loopResult.traceMarkdown.ifBlank { current.searchTrace },
                searchSourceCount = loopResult.sourceCount.coerceAtLeast(current.searchSourceCount),
                traceSteps = loopResult.traceSteps.ifEmpty { latestSteps },
                attachments = (current.attachments + generatedImgs).distinctBy { it.filePath },
                attachmentNames = (current.attachmentNames + generatedImgs.map { it.name }).distinct(),
                thinkingSeconds = elapsedSec, thinkingForcedByModel = thinkingForced,
                activePhase = ProcessPhase.IDLE, isError = isEmptyFailure, isInterrupted = false, isTruncated = if (isEmptyFailure) false else loopResult.isTruncated,
                errorMessage = if (isEmptyFailure) emptyErr else "", inputTokens = finalUsage.inputTokens, outputTokens = finalUsage.outputTokens, cachedInputTokens = finalUsage.cachedInputTokens
            )
            request.onUpdate(finalMsg)
            withContext(ioDispatcher) { db.upsertMessage(finalMsg) }
        } catch (_: CancellationException) {
            val hasText = textBuf.isNotBlank()
            if (!hasText && thinkBuf.isBlank() && latestSteps.isEmpty() && !request.isContinuation) { request.onDiscard(current.id); return }
            val usageNow = turn.totalUsage
            val stopped = current.copy(
                content = textBuf.toString(), thinking = thinkBuf.toString(), traceSteps = latestSteps,
                activePhase = ProcessPhase.IDLE, isInterrupted = hasText, isTruncated = false,
                errorMessage = if (hasText) "Kullanıcı tarafından durduruldu" else "",
                inputTokens = usageNow.inputTokens, outputTokens = usageNow.outputTokens, cachedInputTokens = usageNow.cachedInputTokens
            )
            request.onUpdate(stopped)
            withContext(NonCancellable + ioDispatcher) { db.upsertMessage(stopped) }
        } catch (e: Exception) {
            val reason = AiError.classifyThrowable(e).userMessage
            val hasPartial = textBuf.isNotEmpty(); val usageNow = turn.totalUsage
            val failed = current.copy(
                content = if (hasPartial) textBuf.toString() else reason, thinking = thinkBuf.toString(),
                traceSteps = latestSteps, activePhase = ProcessPhase.IDLE, isError = !hasPartial, isInterrupted = hasPartial, isTruncated = false, errorMessage = reason,
                inputTokens = usageNow.inputTokens, outputTokens = usageNow.outputTokens, cachedInputTokens = usageNow.cachedInputTokens
            )
            request.onUpdate(failed)
            withContext(ioDispatcher) { db.upsertMessage(failed) }
        }
    }

    private suspend fun executeDirectImageTurn(
        request: TurnExecutionRequest,
        model: ModelSpec,
        prompt: String,
        initial: ChatMessage
    ) {
        val runningStep = TraceStep(
            id = "direct_img",
            type = TraceStepType.IMAGE_GEN,
            title = "Görsel üretimi",
            summary = "${model.displayName} görsel üretiyor...",
            status = TraceStepStatus.RUNNING
        )
        var snap = initial.copy(activePhase = ProcessPhase.SEARCHING, traceSteps = listOf(runningStep))
        request.onUpdate(snap)
        val result = ImageGenProtocol.generateWithPool(
            vault = vault,
            model = model,
            prompt = prompt,
            onFailoverNotice = { msg -> request.onNotice(msg, NoticeTone.WARNING, NoticeScope.TURN) }
        )
        val ext = when {
            result.mimeType.contains("jpeg") -> "jpg"
            result.mimeType.contains("webp") -> "webp"
            else -> "png"
        }
        val stored = withContext(ioDispatcher) {
            saveGeneratedImage?.invoke("titanium_img_${System.currentTimeMillis()}.$ext", result.mimeType, result.bytes)
        } ?: throw AiError.ApiRequestError(500, "Üretilen görsel cihaza kaydedilemedi.")
        val doneStep = runningStep.copy(
            summary = "Görsel üretildi · ${model.displayName}",
            status = TraceStepStatus.COMPLETED
        )
        snap = snap.copy(
            content = "Görsel üretildi (${model.displayName}).",
            attachments = listOf(stored),
            attachmentNames = listOf(stored.name),
            traceSteps = listOf(doneStep),
            activePhase = ProcessPhase.IDLE
        )
        request.onUpdate(snap)
        withContext(ioDispatcher) { db.upsertMessage(snap) }
    }
}
