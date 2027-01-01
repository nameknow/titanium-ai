package com.titaniumai.app.data

import com.titaniumai.app.ai.AgentLoop
import com.titaniumai.app.ai.AgentTurn
import com.titaniumai.app.ai.AiError
import com.titaniumai.app.ai.AiGateway
import com.titaniumai.app.ai.AppTool
import com.titaniumai.app.ai.ContextWindowManager
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.McpSessionManager
import com.titaniumai.app.ai.TokenUsage
import com.titaniumai.app.ai.ToolApprovalDecision
import com.titaniumai.app.ai.ToolApprovalRequest
import com.titaniumai.app.ai.WebSearcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal class ChatTurnExecutor(
    private val db: ChatStore,
    private val vault: SecretStore,
    private val aiClient: AiGateway,
    private val webSearcher: WebSearcher,
    private val repoInspector: GitHubRepoInspector,
    private val mcpSessionManager: McpSessionManager,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L }
) {
    private val agentLoop = AgentLoop(maxSteps = AgentLoop.DEFAULT_MAX_STEPS)

    suspend fun executeTurn(
        model: ModelSpec,
        settings: AppSettings,
        activeSkills: List<SkillItem>,
        activeMcpServers: List<McpServerConfig>,
        historyForModel: List<ChatMessage>,
        targetAssistant: ChatMessage,
        preloadedAttachments: Map<String, List<AttachmentItem>>,
        detectedRepo: Pair<String, String>?,
        isContinuation: Boolean,
        explicitMcpIds: List<String> = emptyList(),
        explicitSkillIds: List<String> = emptyList(),
        onUpdate: (ChatMessage) -> Unit,
        onDiscard: (String) -> Unit = {},
        onNotice: (String) -> Unit = {},
        onApprovalRequired: (suspend (ToolApprovalRequest) -> ToolApprovalDecision)? = null
    ) {
        var current = targetAssistant
        val startMs = clockMs()
        val textBuf = StringBuilder(if (isContinuation) targetAssistant.content else "")
        val thinkBuf = StringBuilder(if (isContinuation) targetAssistant.thinking else "")
        var thinkingStartedMs = 0L
        var thinkingDoneSec = targetAssistant.thinkingSeconds
        var thinkingForced = targetAssistant.thinkingForcedByModel
        val turn = AgentTurn(
            maxSteps = AgentLoop.DEFAULT_MAX_STEPS,
            baseUsage = TokenUsage(targetAssistant.inputTokens, targetAssistant.outputTokens),
            initialSourceCount = current.searchSourceCount
        )

        try {
            val latestUserText = historyForModel.lastOrNull { it.role == MessageRole.USER }?.content.orEmpty()
            val parsedSlash = com.titaniumai.app.ai.tools.SlashCommandParser.parseInlineCommands(
                latestUserText, activeMcpServers, activeSkills
            )
            val resolvedMcpIds = (explicitMcpIds + parsedSlash.matchedMcpIds).distinct()
            val resolvedSkillIds = (explicitSkillIds + parsedSlash.matchedSkillIds).distinct()
            val resolvedSkills = com.titaniumai.app.ai.tools.SkillResolver.resolveForTurn(
                prompt = parsedSlash.cleanedPrompt,
                enabledSkills = activeSkills,
                explicitSkillIds = resolvedSkillIds
            )
            val tools = assembleTools(
                prompt = parsedSlash.cleanedPrompt,
                settings = settings,
                activeMcpServers = activeMcpServers,
                explicitMcpIds = resolvedMcpIds,
                detectedRepo = detectedRepo,
                isContinuation = isContinuation,
                turn = turn,
                onSearching = {
                    current = current.copy(activePhase = ProcessPhase.SEARCHING)
                    onUpdate(current)
                }
            )
            val hydratedMap = withContext(ioDispatcher) {
                AttachmentProcessor.hydrateHistoryAttachments(
                    history = historyForModel,
                    preloaded = preloadedAttachments,
                    imageLimit = settings.historyImageLimit
                )
            }
            val rawSystem = buildSystemPrompt(
                settings = settings,
                detectedRepo = detectedRepo,
                hasWebTool = !isContinuation && settings.webSearchEnabled
            )
            val effectiveHistory = appendSkillContextToLastUser(historyForModel, resolvedSkills.dynamicContextBlock)

            var lastFlushMs = 0L
            var truncationNotified = false
            val loopResult = agentLoop.run(
                tools = tools,
                turn = turn,
                onApprovalRequired = onApprovalRequired,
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
                        val phase = when {
                            textBuf.isNotEmpty() -> ProcessPhase.IDLE
                            chunk.thinkingDelta.isNotEmpty() || thinkBuf.isNotEmpty() -> ProcessPhase.THINKING
                            else -> ProcessPhase.RESPONDING
                        }
                        val snap = current.copy(
                            content = textBuf.toString(),
                            thinking = thinkBuf.toString(),
                            thinkingSeconds = thinkingDoneSec,
                            thinkingForcedByModel = thinkingForced,
                            activePhase = phase,
                            inputTokens = usageNow.inputTokens,
                            outputTokens = usageNow.outputTokens
                        )
                        current = snap
                        onUpdate(snap)
                    }
                },
                onTraceUpdate = { update ->
                    val snap = current.copy(
                        searchTrace = update.traceMarkdown,
                        searchSourceCount = update.sourceCount,
                        activePhase = if (update.isRunningTool) ProcessPhase.SEARCHING else ProcessPhase.RESPONDING
                    )
                    current = snap
                    onUpdate(snap)
                },
                runStep = { stepTools, toolTurns, stepChunk ->
                    val plan = ContextWindowManager.fitToWindow(
                        history = effectiveHistory,
                        systemPrompt = rawSystem,
                        contextWindow = model.contextWindow,
                        attachmentsByMessageId = hydratedMap,
                        tools = stepTools,
                        toolTurns = toolTurns
                    )
                    if (plan.wasTrimmed && (!current.contextOptimized || plan.droppedMessageCount > current.contextDroppedCount)) {
                        current = current.copy(
                            contextOptimized = true,
                            contextDroppedCount = maxOf(current.contextDroppedCount, plan.droppedMessageCount)
                        )
                        onUpdate(current)
                    }
                    if (!truncationNotified && !plan.truncationNotice.isNullOrBlank()) {
                        truncationNotified = true
                        onNotice(plan.truncationNotice)
                    }
                    aiClient.streamReply(
                        model = model,
                        history = plan.messages,
                        systemPrompt = plan.systemPrompt,
                        effort = settings.reasoningEffort,
                        attachmentsByMessageId = plan.attachmentsByMessageId,
                        tools = stepTools,
                        toolTurns = toolTurns,
                        options = com.titaniumai.app.ai.StreamOptions(
                            sessionId = targetAssistant.sessionId,
                            onFallbackNotice = onNotice
                        ),
                        onChunk = stepChunk
                    )
                }
            )

            val elapsedSec = if (thinkingDoneSec > 0) thinkingDoneSec
            else if (thinkBuf.isNotEmpty()) ((clockMs() - startMs) / 1000L).toInt().coerceAtLeast(1)
            else 0

            val finalUsage = loopResult.totalUsage
            val finalContent = textBuf.toString().ifBlank { loopResult.finalText }.ifBlank { "Yanıt alınamadı." }
            val finalMsg = current.copy(
                content = finalContent,
                thinking = thinkBuf.toString().ifBlank { loopResult.combinedThinking },
                searchTrace = loopResult.traceMarkdown.ifBlank { current.searchTrace },
                searchSourceCount = loopResult.sourceCount.coerceAtLeast(current.searchSourceCount),
                thinkingSeconds = elapsedSec,
                thinkingForcedByModel = thinkingForced,
                activePhase = ProcessPhase.IDLE,
                isInterrupted = false,
                isTruncated = loopResult.isTruncated,
                errorMessage = "",
                inputTokens = finalUsage.inputTokens,
                outputTokens = finalUsage.outputTokens
            )
            onUpdate(finalMsg)
            withContext(ioDispatcher) { db.upsertMessage(finalMsg) }
        } catch (_: CancellationException) {
            val hasText = textBuf.isNotBlank()
            if (!hasText && thinkBuf.isBlank() && !isContinuation) {
                onDiscard(current.id)
                return
            }
            val usageNow = turn.totalUsage
            val stopped = current.copy(
                content = textBuf.toString(),
                thinking = thinkBuf.toString(),
                activePhase = ProcessPhase.IDLE,
                isInterrupted = hasText,
                isTruncated = false,
                errorMessage = if (hasText) "Kullanıcı tarafından durduruldu" else "",
                inputTokens = usageNow.inputTokens,
                outputTokens = usageNow.outputTokens
            )
            onUpdate(stopped)
            withContext(NonCancellable + ioDispatcher) { db.upsertMessage(stopped) }
        } catch (e: Exception) {
            val reason = AiError.classifyThrowable(e).userMessage
            val hasPartial = textBuf.isNotEmpty()
            val usageNow = turn.totalUsage
            val failed = current.copy(
                content = if (hasPartial) textBuf.toString() else reason,
                thinking = thinkBuf.toString(),
                activePhase = ProcessPhase.IDLE,
                isError = !hasPartial,
                isInterrupted = hasPartial,
                isTruncated = false,
                errorMessage = reason,
                inputTokens = usageNow.inputTokens,
                outputTokens = usageNow.outputTokens
            )
            onUpdate(failed)
            withContext(ioDispatcher) { db.upsertMessage(failed) }
        }
    }

    private fun appendSkillContextToLastUser(history: List<ChatMessage>, skillBlock: String): List<ChatMessage> {
        if (skillBlock.isBlank()) return history
        val lastUserIdx = history.indexOfLast { it.role == MessageRole.USER }
        if (lastUserIdx < 0) return history
        return history.mapIndexed { idx, msg ->
            if (idx == lastUserIdx) msg.copy(content = "${msg.content}\n\n$skillBlock") else msg
        }
    }

    private suspend fun assembleTools(
        prompt: String,
        settings: AppSettings,
        activeMcpServers: List<McpServerConfig>,
        explicitMcpIds: List<String>,
        detectedRepo: Pair<String, String>?,
        isContinuation: Boolean,
        turn: AgentTurn,
        onSearching: () -> Unit
    ): List<AppTool> {
        val tools = mutableListOf<AppTool>()
        val usedNames = mutableSetOf<String>()
        if (!isContinuation && settings.webSearchEnabled) {
            val webTool = webSearcher.asAppTool(settings.webSearchProvider)
            tools.add(webTool)
            usedNames.add(webTool.definition.name)
        }
        if (detectedRepo != null) {
            val repoTools = repoInspector.createTools()
            tools.addAll(repoTools)
            repoTools.forEach { usedNames.add(it.definition.name) }
        }
        if (activeMcpServers.isNotEmpty()) {
            val preloadTargets = if (isContinuation) {
                activeMcpServers.filter { mcpSessionManager.isCached(it.id) }
            } else {
                com.titaniumai.app.ai.tools.McpToolSelector.selectPreloadServers(prompt, activeMcpServers, explicitMcpIds)
            }
            val preloadIds = preloadTargets.map { it.id }.toSet()
            if (preloadTargets.isNotEmpty() && !isContinuation) onSearching()
            preloadTargets.forEach { server ->
                val (mcpTools, err) = loadMcpServerTools(server, usedNames)
                if (err != null) turn.addTraceLine(err) else tools.addAll(mcpTools)
            }
            val unloaded = activeMcpServers.filterNot { it.id in preloadIds }
            if (!isContinuation && unloaded.isNotEmpty()) {
                tools.add(
                    com.titaniumai.app.ai.tools.McpToolSelector.createActivateServerTool(
                        unloadedServers = unloaded,
                        usedToolNames = usedNames,
                        loadServerTools = { srv, names -> loadMcpServerTools(srv, names) }
                    )
                )
            }
        }
        return tools
    }

    private suspend fun loadMcpServerTools(
        server: McpServerConfig,
        usedNames: MutableSet<String>
    ): Pair<List<AppTool>, String?> {
        val token = vault.getMcpToken(server.id)
        val (mcpTools, err) = mcpSessionManager.buildAppTools(server, token, usedNames)
        if (err == null && mcpTools.size != server.discoveredToolCount) {
            withContext(ioDispatcher) {
                db.upsertMcpServer(server.copy(discoveredToolCount = mcpTools.size))
            }
        }
        return mcpTools to err
    }

    private fun buildSystemPrompt(
        settings: AppSettings,
        detectedRepo: Pair<String, String>?,
        hasWebTool: Boolean
    ): String = buildString {
        append(settings.systemPrompt.trim())
        if (hasWebTool) {
            append("\n\nWeb Araması Kuralı: Güncel bilgi gerektiğinde web_search aracını çağır ve yanıtında yararlandığın her kaynağa mutlaka tıklanabilir Markdown bağlantısı ([Kaynak Başlığı](https://...)) ile atıf yap.")
        }
        if (detectedRepo != null) {
            append("\n\nGitHub İnceleme Kuralı: Kullanıcı ${detectedRepo.first}/${detectedRepo.second} deposunu paylaştı. Önce github_repo_tree ile dosya ağacını gör, ardından incelemek istediğin önemli kaynak dosyalarını github_read_file ile seçip okuyarak somut dosya adlarıyla analiz yap.")
        }
    }
}
