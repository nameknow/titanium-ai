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
import com.titaniumai.app.ai.agent.ToolTurnCompactor
import com.titaniumai.app.ai.capabilities.ReasoningFallbackOverride
import com.titaniumai.app.ai.capabilities.ReasoningMode
import com.titaniumai.app.ai.prompt.DynamicTurnContextBuilder
import com.titaniumai.app.ai.prompt.MemoryContextBuilder
import com.titaniumai.app.ai.prompt.ProjectContextBuilder
import com.titaniumai.app.ai.prompt.StaticPromptBuilder
import com.titaniumai.app.ai.search.SearchFirstRunner
import com.titaniumai.app.ai.tools.McpToolSelector
import com.titaniumai.app.ai.tools.SkillResolver
import com.titaniumai.app.ai.tools.SlashCommandParser
import com.titaniumai.app.ai.trace.ProcessPhaseResolver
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
    val activeProject: ProjectItem? = null,
    val activeProjectNotes: List<ProjectNote> = emptyList(),
    val activeMemories: List<MemoryItem> = emptyList(),
    val sessionSummary: String = "",
    val summaryCutoffCreatedAt: Long = 0L,
    val onUpdate: (ChatMessage) -> Unit,
    val onDiscard: (String) -> Unit = {},
    val onNotice: (String, NoticeTone, NoticeScope) -> Unit = { _, _, _ -> },
    val onApprovalRequired: (suspend (ToolApprovalRequest) -> ToolApprovalDecision)? = null,
    val onFirstStreamCommit: (suspend () -> Unit)? = null,
    val onRollbackBeforeCommit: (() -> Unit)? = null
)

internal class ChatTurnExecutor(
    private val db: ChatStore,
    private val vault: SecretStore,
    private val aiClient: AiGateway,
    private val webSearcher: WebSearcher,
    repoInspector: GitHubRepoInspector,
    mcpSessionManager: McpSessionManager,
    private val saveGeneratedImage: ((String, String, ByteArray) -> StoredAttachment?)? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L }
) {
    private val agentLoop = AgentLoop(maxSteps = AgentLoop.DEFAULT_MAX_STEPS)
    private val toolAssembler = TurnToolAssembler(
        db = db,
        vault = vault,
        webSearcher = webSearcher,
        repoInspector = repoInspector,
        mcpSessionManager = mcpSessionManager,
        ioDispatcher = ioDispatcher
    )

    suspend fun executeTurn(request: TurnExecutionRequest) {
        val model = request.model
        val settings = request.settings
        val targetAssistant = request.targetAssistant
        val effectiveEffort = if (model.reasoningCapabilities.mode == ReasoningMode.NONE) {
            ReasoningEffort.OFF
        } else {
            settings.reasoningEffort
        }
        val hasPrivatePromptContext = request.activeProject != null ||
            request.activeProjectNotes.any { it.enabled } ||
            request.activeMemories.any { it.enabled }
        val turn = AgentTurn(
            maxSteps = AgentLoop.DEFAULT_MAX_STEPS,
            baseUsage = TokenUsage(
                targetAssistant.inputTokens,
                targetAssistant.outputTokens,
                targetAssistant.cachedInputTokens
            ),
            initialSourceCount = targetAssistant.searchSourceCount,
            initialTraceSteps = targetAssistant.traceSteps,
            hasPrivatePromptContext = hasPrivatePromptContext
        )
        val acc = TurnStreamAccumulator(db, request, effectiveEffort, turn, clockMs)
        val warningNotice: (String) -> Unit = { msg ->
            request.onNotice(msg, NoticeTone.WARNING, NoticeScope.TURN)
        }

        try {
            val latestUserText = request.historyForModel.lastOrNull { it.role == MessageRole.USER }?.content.orEmpty()
            if (model.category == ModelCategory.IMAGE_GEN && !request.isContinuation) {
                DirectImageTurnExecutor.execute(
                    db = db,
                    vault = vault,
                    saveGeneratedImage = saveGeneratedImage,
                    ioDispatcher = ioDispatcher,
                    request = request,
                    model = model,
                    prompt = latestUserText,
                    initial = acc.current,
                    commitBeforePersist = { acc.ensureCommitted() }
                )
                return
            }

            val parsedSlash = SlashCommandParser.parseInlineCommands(
                latestUserText,
                request.activeMcpServers,
                request.activeSkills
            )
            val modelHistory = if (parsedSlash.cleanedPrompt != latestUserText &&
                request.historyForModel.lastOrNull()?.role == MessageRole.USER
            ) {
                request.historyForModel.dropLast(1) + request.historyForModel.last().copy(content = parsedSlash.cleanedPrompt)
            } else {
                request.historyForModel
            }
            val resolvedMcpIds = (request.explicitMcpIds + parsedSlash.matchedMcpIds).distinct()
            val resolvedSkillIds = (request.explicitSkillIds + parsedSlash.matchedSkillIds).distinct()
            val resolvedSkills = SkillResolver.resolveForTurn(
                parsedSlash.cleanedPrompt,
                request.activeSkills,
                resolvedSkillIds
            )
            val fastEvidenceContext = maybeRunFastSearch(
                request, parsedSlash.cleanedPrompt, resolvedMcpIds, effectiveEffort, turn, acc
            )
            val (tools, preloadedMcpNames) = toolAssembler.assemble(
                prompt = parsedSlash.cleanedPrompt,
                settings = settings,
                activeMcpServers = request.activeMcpServers,
                activeSkills = request.activeSkills,
                explicitMcpIds = resolvedMcpIds,
                preloadedSkillIds = resolvedSkills.selectedSkills.map { it.id }.toSet(),
                detectedRepo = request.detectedRepo,
                isContinuation = request.isContinuation,
                turn = turn,
                availableModels = request.availableModels.ifEmpty { DefaultCatalog.models },
                saveGeneratedImage = saveGeneratedImage,
                onWarning = warningNotice,
                onSearching = {
                    val phase = ProcessPhaseResolver.resolve(
                        effectiveEffort, 1, acc.thinkBuf.isNotEmpty(), true, acc.textBuf.isNotEmpty(), false
                    )
                    acc.current = acc.current.copy(activePhase = phase)
                    request.onUpdate(acc.current)
                }
            )
            val hydratedMap = withContext(ioDispatcher) {
                AttachmentProcessor.hydrateHistoryAttachments(
                    request.historyForModel,
                    request.preloadedAttachments,
                    settings.historyImageLimit
                )
            }
            val rawSystem = listOf(
                StaticPromptBuilder.build(settings.systemPrompt, request.activeMcpServers),
                ProjectContextBuilder.build(request.activeProject, request.activeProjectNotes),
                MemoryContextBuilder.build(request.activeMemories)
            ).filter { it.isNotBlank() }.joinToString("\n\n")
            val effectiveHistory = ContextWindowManager.applySessionSummaryWindow(
                history = modelHistory,
                sessionId = targetAssistant.sessionId,
                summaryText = request.sessionSummary,
                cutoffCreatedAt = request.summaryCutoffCreatedAt
            )
            val baseDynamicCtx = DynamicTurnContextBuilder.build(
                request.detectedRepo,
                resolvedSkills,
                !request.isContinuation && settings.effectiveWebSearchMode != WebSearchMode.OFF,
                preloadedMcpNames
            )
            val dynamicCtx = listOf(baseDynamicCtx, fastEvidenceContext).filter { it.isNotBlank() }.joinToString("\n\n")
            val dynamicTokens = ContextWindowManager.estimateTokens(dynamicCtx)
            var truncationNotified = false

            val loopResult = agentLoop.run(
                tools = tools,
                turn = turn,
                onApprovalRequired = request.onApprovalRequired,
                onChunk = { acc.onChunk(it) },
                onTraceUpdate = { acc.onTraceUpdate(it) },
                onRecoveryStep = { toolTurns, prevThinking, stepChunk ->
                    val compacted = ToolTurnCompactor.compactForNextStep(toolTurns)
                    val recNote = buildString {
                        append("Önceki analizini/araştırmanı kullanarak kullanıcıya doğrudan, net ve eksiksiz nihai yanıtı yaz.")
                        if (prevThinking.isNotBlank() && compacted.isEmpty()) {
                            append("\n\n[Önceki İç Analiz Özeti]\n")
                            append(prevThinking.takeLast(1500))
                        }
                    }
                    val recCtx = listOf(dynamicCtx, recNote).filter { it.isNotBlank() }.joinToString("\n\n")
                    val plan = ContextWindowManager.fitToWindow(
                        effectiveHistory, rawSystem, model.contextWindow, hydratedMap,
                        emptyList(), compacted, extraContextTokens = ContextWindowManager.estimateTokens(recCtx)
                    )
                    aiClient.streamReply(
                        model, plan.messages, plan.systemPrompt, ReasoningEffort.OFF,
                        plan.attachmentsByMessageId, emptyList(), compacted,
                        StreamOptions(recCtx, targetAssistant.sessionId, ReasoningFallbackOverride.DROP_REASONING, warningNotice),
                        stepChunk
                    )
                },
                runStep = { stepTools, toolTurns, stepChunk ->
                    val compacted = ToolTurnCompactor.compactForNextStep(toolTurns)
                    val plan = ContextWindowManager.fitToWindow(
                        effectiveHistory, rawSystem, model.contextWindow, hydratedMap,
                        stepTools, compacted, extraContextTokens = dynamicTokens
                    )
                    if (plan.wasTrimmed && (!acc.current.contextOptimized || plan.droppedMessageCount > acc.current.contextDroppedCount)) {
                        acc.current = acc.current.copy(
                            contextOptimized = true,
                            contextDroppedCount = maxOf(acc.current.contextDroppedCount, plan.droppedMessageCount)
                        )
                        request.onUpdate(acc.current)
                    }
                    if (!truncationNotified && !plan.truncationNotice.isNullOrBlank()) {
                        truncationNotified = true
                        request.onNotice(plan.truncationNotice, NoticeTone.INFO, NoticeScope.TURN)
                    }
                    aiClient.streamReply(
                        model, plan.messages, plan.systemPrompt, settings.reasoningEffort,
                        plan.attachmentsByMessageId, stepTools, compacted,
                        StreamOptions(dynamicCtx, targetAssistant.sessionId, onFallbackNotice = warningNotice),
                        stepChunk
                    )
                }
            )

            val (finalMsg, isEmptyFailure) = acc.buildFinalOutcome(loopResult)
            if (isEmptyFailure && !acc.streamCommitted && request.onRollbackBeforeCommit != null) {
                request.onRollbackBeforeCommit.invoke()
                request.onNotice(finalMsg.errorMessage, NoticeTone.ERROR, NoticeScope.TURN)
                return
            }
            acc.ensureCommitted()
            request.onUpdate(finalMsg)
            withContext(ioDispatcher) { db.upsertMessage(finalMsg) }
        } catch (_: CancellationException) {
            val hasText = acc.textBuf.isNotBlank()
            if (!acc.streamCommitted && request.onRollbackBeforeCommit != null) {
                request.onRollbackBeforeCommit.invoke()
                return
            }
            if (!hasText && acc.thinkBuf.isBlank() && acc.latestSteps.isEmpty() && !request.isContinuation) {
                request.onDiscard(acc.current.id)
                return
            }
            val stopped = acc.buildStoppedMessage(hasText)
            request.onUpdate(stopped)
            withContext(NonCancellable + ioDispatcher) { db.upsertMessage(stopped) }
        } catch (e: Exception) {
            val reason = AiError.classifyThrowable(e).userMessage
            val hasPartial = acc.textBuf.isNotEmpty()
            if (!hasPartial && !acc.streamCommitted && request.onRollbackBeforeCommit != null) {
                request.onRollbackBeforeCommit.invoke()
                request.onNotice(reason, NoticeTone.ERROR, NoticeScope.TURN)
                return
            }
            if (hasPartial) {
                withContext(NonCancellable) { acc.ensureCommitted() }
            }
            val failed = acc.buildFailedMessage(reason, hasPartial)
            request.onUpdate(failed)
            withContext(ioDispatcher) { db.upsertMessage(failed) }
        }
    }

    private suspend fun maybeRunFastSearch(
        request: TurnExecutionRequest,
        cleanedPrompt: String,
        resolvedMcpIds: List<String>,
        effectiveEffort: ReasoningEffort,
        turn: AgentTurn,
        acc: TurnStreamAccumulator
    ): String {
        val preloadPreview = if (request.activeMcpServers.isEmpty()) {
            emptyList()
        } else {
            McpToolSelector.selectPreloadServers(cleanedPrompt, request.activeMcpServers, resolvedMcpIds)
        }
        val skipFastWeb = request.detectedRepo != null || resolvedMcpIds.isNotEmpty() || preloadPreview.isNotEmpty()
        if (request.isContinuation || skipFastWeb ||
            request.settings.effectiveWebSearchMode != WebSearchMode.FAST ||
            cleanedPrompt.isBlank()
        ) return ""

        val fastRes = SearchFirstRunner.run(cleanedPrompt, webSearcher, request.settings.webSearchProvider) { running ->
            acc.latestSteps = turn.previewStepsWith(listOf(running))
            acc.inFlightTools = 1
            val phase = ProcessPhaseResolver.resolve(
                effectiveEffort, 1, acc.thinkBuf.isNotEmpty(), true, acc.textBuf.isNotEmpty(), false
            )
            acc.current = acc.current.copy(activePhase = phase, traceSteps = acc.latestSteps)
            request.onUpdate(acc.current)
        }
        acc.inFlightTools = 0
        turn.addTraceStep(fastRes.traceStep)
        turn.addTraceLine(fastRes.traceMarkdown)
        turn.recordToolSources(fastRes.evidence.sources, emptyList(), TraceStepType.WEB_SEARCH, isError = fastRes.errorMessage != null)
        acc.latestSteps = turn.traceSteps
        val phase = ProcessPhaseResolver.resolve(
            effectiveEffort, 0, acc.thinkBuf.isNotEmpty(), true, acc.textBuf.isNotEmpty(), false
        )
        acc.current = acc.current.copy(
            searchTrace = turn.traceMarkdown,
            searchSourceCount = turn.sourceCount,
            traceSteps = acc.latestSteps,
            activePhase = phase
        )
        request.onUpdate(acc.current)
        acc.persistPartialIfCommitted(acc.current)
        return fastRes.evidence.formattedContext
    }
}
