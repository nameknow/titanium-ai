package com.titaniumai.app.data

import com.titaniumai.app.ai.AgentLoop
import com.titaniumai.app.ai.AiError
import com.titaniumai.app.ai.AiGateway
import com.titaniumai.app.ai.AppTool
import com.titaniumai.app.ai.ContextWindowManager
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.McpJsonRpcClient
import com.titaniumai.app.ai.TokenUsage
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
    private val mcpClient: McpJsonRpcClient,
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
        onUpdate: (ChatMessage) -> Unit,
        onDiscard: (String) -> Unit = {}
    ) {
        var current = targetAssistant
        val startMs = clockMs()
        val textBuf = StringBuilder(if (isContinuation) targetAssistant.content else "")
        val thinkBuf = StringBuilder(if (isContinuation) targetAssistant.thinking else "")
        var thinkingStartedMs = 0L
        var thinkingDoneSec = targetAssistant.thinkingSeconds
        var totalUsage = TokenUsage(targetAssistant.inputTokens, targetAssistant.outputTokens)
        val initTraceLines = mutableListOf<String>()

        try {
            val tools = mutableListOf<AppTool>()
            if (!isContinuation) {
                if (settings.webSearchEnabled) {
                    tools.add(webSearcher.asAppTool())
                }
                if (detectedRepo != null) {
                    tools.addAll(repoInspector.createTools())
                }
                if (settings.mcpSkillsEnabled && activeMcpServers.isNotEmpty()) {
                    current = current.copy(activePhase = ProcessPhase.SEARCHING)
                    onUpdate(current)
                    activeMcpServers.forEach { server ->
                        val token = vault.getMcpToken(server.id)
                        val (mcpTools, err) = mcpClient.buildAppTools(server, token)
                        if (err != null) {
                            initTraceLines.add(err)
                        } else {
                            tools.addAll(mcpTools)
                            if (mcpTools.size != server.discoveredToolCount) {
                                withContext(ioDispatcher) {
                                    db.upsertMcpServer(server.copy(discoveredToolCount = mcpTools.size))
                                }
                            }
                        }
                    }
                }
            }

            val hydratedMap = withContext(ioDispatcher) {
                hydrateHistoryAttachments(historyForModel, preloadedAttachments)
            }
            val rawSystem = buildSystemPrompt(
                settings = settings,
                activeSkills = activeSkills,
                detectedRepo = detectedRepo,
                hasWebTool = !isContinuation && settings.webSearchEnabled
            )
            val contextPlan = ContextWindowManager.fitToWindow(
                history = historyForModel,
                systemPrompt = rawSystem,
                contextWindow = model.contextWindow,
                attachmentsByMessageId = hydratedMap
            )
            if (contextPlan.wasTrimmed) {
                current = current.copy(contextOptimized = true)
                onUpdate(current)
            }

            var lastFlushMs = 0L
            val loopResult = agentLoop.run(
                tools = tools,
                initialTraceLines = initTraceLines,
                initialSourceCount = current.searchSourceCount,
                onChunk = { chunk ->
                    if (chunk.thinkingDelta.isNotEmpty()) {
                        if (thinkingStartedMs == 0L) thinkingStartedMs = clockMs()
                        thinkBuf.append(chunk.thinkingDelta)
                    }
                    if (chunk.textDelta.isNotEmpty()) {
                        if (thinkingStartedMs > 0L && thinkingDoneSec == 0) {
                            thinkingDoneSec = ((clockMs() - thinkingStartedMs) / 1000L)
                                .toInt().coerceAtLeast(1)
                        }
                        textBuf.append(chunk.textDelta)
                    }
                    if (chunk.usage != null) {
                        totalUsage = totalUsage.merge(chunk.usage)
                    }
                    val now = clockMs()
                    if (lastFlushMs == 0L || now - lastFlushMs >= 40L) {
                        lastFlushMs = now
                        val phase = if (textBuf.isNotEmpty()) ProcessPhase.IDLE else ProcessPhase.THINKING
                        val snap = current.copy(
                            content = textBuf.toString(),
                            thinking = thinkBuf.toString(),
                            thinkingSeconds = thinkingDoneSec,
                            activePhase = phase,
                            inputTokens = totalUsage.inputTokens,
                            outputTokens = totalUsage.outputTokens
                        )
                        current = snap
                        onUpdate(snap)
                    }
                },
                onTraceUpdate = { update ->
                    val nextPhase = if (update.isRunningTool) ProcessPhase.SEARCHING else ProcessPhase.THINKING
                    val snap = current.copy(
                        searchTrace = update.traceMarkdown,
                        searchSourceCount = update.sourceCount,
                        activePhase = nextPhase
                    )
                    current = snap
                    onUpdate(snap)
                },
                runStep = { stepTools, toolTurns, stepChunk ->
                    aiClient.streamReply(
                        model = model,
                        history = contextPlan.messages,
                        systemPrompt = contextPlan.systemPrompt,
                        effort = settings.reasoningEffort,
                        attachmentsByMessageId = hydratedMap,
                        tools = stepTools,
                        toolTurns = toolTurns,
                        onChunk = stepChunk
                    )
                }
            )

            totalUsage = totalUsage.merge(loopResult.totalUsage)
            val elapsedSec = if (thinkingDoneSec > 0) thinkingDoneSec
            else if (thinkBuf.isNotEmpty()) ((clockMs() - startMs) / 1000L).toInt().coerceAtLeast(1)
            else 0

            val finalContent = textBuf.toString().ifBlank { loopResult.finalText }.ifBlank { "Yanıt alınamadı." }
            val finalMsg = current.copy(
                content = finalContent,
                thinking = thinkBuf.toString().ifBlank { loopResult.combinedThinking },
                searchTrace = loopResult.traceMarkdown.ifBlank { current.searchTrace },
                searchSourceCount = loopResult.sourceCount.coerceAtLeast(current.searchSourceCount),
                thinkingSeconds = elapsedSec,
                activePhase = ProcessPhase.IDLE,
                isInterrupted = false,
                isTruncated = loopResult.isTruncated,
                errorMessage = "",
                inputTokens = totalUsage.inputTokens,
                outputTokens = totalUsage.outputTokens
            )
            onUpdate(finalMsg)
            withContext(ioDispatcher) { db.upsertMessage(finalMsg) }
        } catch (_: CancellationException) {
            val hasText = textBuf.isNotBlank()
            val hasAnyContent = hasText || thinkBuf.isNotBlank()
            if (!hasAnyContent && !isContinuation) {
                onDiscard(current.id)
                return
            }
            val stopped = current.copy(
                content = textBuf.toString(),
                thinking = thinkBuf.toString(),
                activePhase = ProcessPhase.IDLE,
                isInterrupted = hasText,
                isTruncated = false,
                errorMessage = if (hasText) "Kullanıcı tarafından durduruldu" else "",
                inputTokens = totalUsage.inputTokens,
                outputTokens = totalUsage.outputTokens
            )
            onUpdate(stopped)
            withContext(NonCancellable + ioDispatcher) { db.upsertMessage(stopped) }
        } catch (e: Exception) {
            val aiError = AiError.classifyThrowable(e)
            val reason = aiError.userMessage
            val hasPartial = textBuf.isNotEmpty()
            val failed = if (hasPartial) {
                current.copy(
                    content = textBuf.toString(),
                    thinking = thinkBuf.toString(),
                    activePhase = ProcessPhase.IDLE,
                    isError = false,
                    isInterrupted = true,
                    isTruncated = false,
                    errorMessage = reason,
                    inputTokens = totalUsage.inputTokens,
                    outputTokens = totalUsage.outputTokens
                )
            } else {
                current.copy(
                    content = reason,
                    thinking = thinkBuf.toString(),
                    activePhase = ProcessPhase.IDLE,
                    isError = true,
                    isInterrupted = false,
                    isTruncated = false,
                    errorMessage = reason,
                    inputTokens = totalUsage.inputTokens,
                    outputTokens = totalUsage.outputTokens
                )
            }
            onUpdate(failed)
            withContext(ioDispatcher) { db.upsertMessage(failed) }
        }
    }

    private fun hydrateHistoryAttachments(
        history: List<ChatMessage>,
        preloaded: Map<String, List<AttachmentItem>>
    ): Map<String, List<AttachmentItem>> {
        val result = mutableMapOf<String, List<AttachmentItem>>()
        history.forEach { msg ->
            val ready = preloaded[msg.id]
            if (!ready.isNullOrEmpty()) {
                result[msg.id] = ready
            } else if (msg.attachments.isNotEmpty()) {
                val hydrated = msg.attachments.mapNotNull { AttachmentProcessor.hydrate(it) }
                if (hydrated.isNotEmpty()) result[msg.id] = hydrated
            }
        }
        return result
    }

    private fun buildSystemPrompt(
        settings: AppSettings,
        activeSkills: List<SkillItem>,
        detectedRepo: Pair<String, String>?,
        hasWebTool: Boolean
    ): String = buildString {
        append(settings.systemPrompt.trim())
        if (settings.mcpSkillsEnabled && activeSkills.isNotEmpty()) {
            append("\n\nAktif Beceriler:")
            activeSkills.forEach { append("\n- ${it.name}: ${it.instruction}") }
        }
        if (hasWebTool) {
            append("\n\nWeb Araması Kuralı: Güncel bilgi gerektiğinde web_search aracını çağır ve yanıtında yararlandığın her kaynağa mutlaka tıklanabilir Markdown bağlantısı ([Kaynak Başlığı](https://...)) ile atıf yap.")
        }
        if (detectedRepo != null) {
            append("\n\nGitHub İnceleme Kuralı: Kullanıcı ${detectedRepo.first}/${detectedRepo.second} deposunu paylaştı. Önce github_repo_tree ile dosya ağacını gör, ardından incelemek istediğin önemli kaynak dosyalarını github_read_file ile seçip okuyarak somut dosya adlarıyla analiz yap.")
        }
    }
}
