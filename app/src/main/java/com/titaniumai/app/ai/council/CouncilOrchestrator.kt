package com.titaniumai.app.ai.council

import com.titaniumai.app.ai.AgentLoop
import com.titaniumai.app.ai.AgentTurn
import com.titaniumai.app.ai.AiError
import com.titaniumai.app.ai.AiGateway
import com.titaniumai.app.ai.AppTool
import com.titaniumai.app.ai.ContextWindowManager
import com.titaniumai.app.ai.ProtocolStreamResult
import com.titaniumai.app.ai.StreamChunk
import com.titaniumai.app.ai.StreamOptions
import com.titaniumai.app.ai.ToolTurnRecord
import com.titaniumai.app.ai.agent.ToolTurnCompactor
import com.titaniumai.app.ai.trace.TraceStep
import com.titaniumai.app.ai.trace.TraceStepStatus
import com.titaniumai.app.ai.trace.TraceStepType
import com.titaniumai.app.data.AgentCouncil
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.CouncilStrategy
import com.titaniumai.app.data.DefaultCatalog
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ReasoningEffort
import com.titaniumai.app.data.WebSearchMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.CopyOnWriteArrayList

data class CouncilRunContext(
    val council: AgentCouncil,
    val availableModels: List<ModelSpec>,
    val prompt: String,
    val history: List<ChatMessage>,
    val systemPrompt: String,
    val dynamicContext: String,
    val hydratedAttachments: Map<String, List<AttachmentItem>>,
    val tools: List<AppTool>,
    val detectedRepo: Pair<String, String>?,
    val hasAttachments: Boolean,
    val webSearchMode: WebSearchMode,
    val effort: ReasoningEffort,
    val sessionId: String,
    val turn: AgentTurn,
    val onStepStateChanged: (List<TraceStep>, Int) -> Unit,
    val onChunk: (StreamChunk) -> Unit,
    val onWarning: (String) -> Unit,
    val onApprovalRequired: (suspend (com.titaniumai.app.ai.ToolApprovalRequest) -> com.titaniumai.app.ai.ToolApprovalDecision)? = null
)

/**
 * Token-efficient multi-model orchestrator for Modeller Konseyi (`Orkestra (Ad)`).
 * - SMART_ROUTE: 1 call for simple chat, <= 2 calls for research/strategic tasks,
 *   direct specialist (or specialist -> critic -> synthesizer) for coding/analysis.
 * - PARALLEL_COUNCIL: runs assigned specialists concurrently and streams one merged
 *   answer from the synthesizer model.
 */
class CouncilOrchestrator(private val aiClient: AiGateway) {

    private data class PanelBrief(val role: String, val model: ModelSpec, val text: String)

    suspend fun execute(ctx: CouncilRunContext): ProtocolStreamResult {
        val steps = CopyOnWriteArrayList<TraceStep>(ctx.turn.traceSteps)
        val council = ctx.council
        val all = ctx.availableModels.ifEmpty { DefaultCatalog.models }
        val router = DefaultCatalog.resolveModel(all, council.routerModelKey)
        val researcher = DefaultCatalog.resolveModel(all, council.researcherModelKey)
        val specialist = DefaultCatalog.resolveModel(all, council.specialistModelKey)
        val synthesizer = DefaultCatalog.resolveModel(all, council.synthesizerModelKey)
        val critic = council.criticModelKey.takeIf { council.criticEnabled && it.isNotBlank() }
            ?.let { DefaultCatalog.resolveModel(all, it) }

        fun publishStep(step: TraceStep, inFlight: Int) {
            val idx = steps.indexOfFirst { it.id == step.id }
            if (idx >= 0) steps[idx] = step else steps.add(step)
            ctx.onStepStateChanged(steps.toList(), inFlight)
        }

        fun flushPanelStepsToTurn() {
            synchronized(ctx.turn) {
                steps.forEach { step ->
                    if (ctx.turn.traceSteps.none { it.id == step.id }) ctx.turn.addTraceStep(step)
                }
            }
        }

        val taskType = CouncilTaskClassifier.classify(
            prompt = ctx.prompt,
            hasAttachments = ctx.hasAttachments,
            detectedRepo = ctx.detectedRepo,
            webSearchMode = ctx.webSearchMode,
            strategy = council.strategy
        )

        val finalRes = when (council.strategy) {
            CouncilStrategy.SMART_ROUTE -> when (taskType) {
                CouncilTaskType.SIMPLE_CHAT -> {
                    streamDirect(ctx, "Hızlı Ajan", router, emptyList(), ::publishStep)
                }
                CouncilTaskType.RESEARCH -> {
                    if (researcher.uniqueKey == synthesizer.uniqueKey) {
                        streamDirect(ctx, "Araştırmacı", synthesizer, ctx.tools, ::publishStep)
                    } else {
                        val brief = runBriefSafe(
                            ctx, "Araştırmacı", researcher,
                            "Rolün: Araştırmacı Ajan. Kanıtlara dayanarak en kritik bulguları, sayıları ve kaynak atıflarını [1]..[N] koruyarak kısa (en fazla 250 kelime) yapısal not çıkar.",
                            ::publishStep
                        )
                        flushPanelStepsToTurn()
                        synthesizeWithFallback(ctx, synthesizer, listOfNotNull(brief), listOf(researcher, router), ::publishStep)
                    }
                }
                CouncilTaskType.CODING_ANALYSIS -> {
                    if (critic == null || critic.uniqueKey == specialist.uniqueKey) {
                        streamDirect(ctx, "Uzman Ajan", specialist, ctx.tools, ::publishStep)
                    } else {
                        val specBrief = runBriefSafe(
                            ctx, "Uzman Ajan", specialist,
                            "Rolün: Uzman (Kod & Analiz). Teknik çözümü, kritik kod noktalarını ve riskleri kısa (en fazla 350 kelime) not olarak çıkar.",
                            ::publishStep
                        )
                        val criticBrief = runBriefSafe(
                            ctx, "Eleştirmen", critic,
                            "Rolün: Eleştirmen / Doğrulayıcı. Verilen uzman analizindeki hataları, eksikleri veya kenar durumları kısa maddelerle (en fazla 200 kelime) belirt.\n\n[Uzman Analizi]\n${specBrief?.text.orEmpty()}",
                            ::publishStep
                        )
                        flushPanelStepsToTurn()
                        synthesizeWithFallback(ctx, synthesizer, listOfNotNull(specBrief, criticBrief), listOf(specialist, router), ::publishStep)
                    }
                }
                CouncilTaskType.STRATEGIC_MULTI -> {
                    if (specialist.uniqueKey == synthesizer.uniqueKey) {
                        streamDirect(ctx, "Uzman & Sentezci", synthesizer, ctx.tools, ::publishStep)
                    } else {
                        val brief = runBriefSafe(
                            ctx, "Uzman Ajan", specialist,
                            "Rolün: Uzman Analist. Konuyu temel boyutları, ödünleşimleri ve önerisiyle kısa (en fazla 350 kelime) özetle.",
                            ::publishStep
                        )
                        flushPanelStepsToTurn()
                        synthesizeWithFallback(ctx, synthesizer, listOfNotNull(brief), listOf(specialist, router), ::publishStep)
                    }
                }
            }
            CouncilStrategy.PARALLEL_COUNCIL -> {
                val panelMembers = buildList {
                    add("Araştırmacı" to researcher)
                    add("Uzman Ajan" to specialist)
                    if (critic != null) add("Eleştirmen" to critic)
                }
                val briefs = coroutineScope {
                    panelMembers.mapIndexed { idx, (role, model) ->
                        async {
                            val roleGuide = when (role) {
                                "Araştırmacı" -> "Rolün: Araştırmacı Ajan. Somut veri, güncellik, fiyat/kaynak ve [1]..[N] atıflarına odaklanarak en fazla 250 kelimelik öz görüş yaz."
                                "Uzman Ajan" -> "Rolün: Uzman Ajan. Teknik derinlik, mimari, uygulanabilirlik ve çözüm adımlarına odaklanarak en fazla 300 kelimelik öz görüş yaz."
                                else -> "Rolün: Eleştirmen / Doğrulayıcı. Riskler, varsayım boşlukları, alternatifler ve kalite kontrolüne odaklanarak en fazla 220 kelimelik öz görüş yaz."
                            }
                            runBriefSafe(ctx, role, model, roleGuide, ::publishStep, stepId = "council_panel_$idx")
                        }
                    }.awaitAll().filterNotNull()
                }
                flushPanelStepsToTurn()
                synthesizeWithFallback(ctx, synthesizer, briefs, listOf(specialist, researcher, router), ::publishStep)
            }
        }

        flushPanelStepsToTurn()
        return finalRes
    }

    private suspend fun runBriefSafe(
        ctx: CouncilRunContext,
        role: String,
        model: ModelSpec,
        roleInstruction: String,
        publishStep: (TraceStep, Int) -> Unit,
        stepId: String = "council_${role.lowercase().replace(' ', '_')}"
    ): PanelBrief? {
        val label = "$role · ${model.displayName}"
        publishStep(TraceStep(stepId, TraceStepType.COUNCIL, label, "$label analiz ediyor...", TraceStepStatus.RUNNING), 1)
        return try {
            val briefCtx = listOf(ctx.dynamicContext, roleInstruction).filter { it.isNotBlank() }.joinToString("\n\n")
            val plan = ContextWindowManager.fitToWindow(
                ctx.history, ctx.systemPrompt, model.contextWindow, ctx.hydratedAttachments,
                emptyList(), emptyList(), extraContextTokens = ContextWindowManager.estimateTokens(briefCtx)
            )
            val res = aiClient.streamReply(
                model = model, history = plan.messages, systemPrompt = plan.systemPrompt,
                effort = ReasoningEffort.OFF, attachmentsByMessageId = plan.attachmentsByMessageId,
                tools = emptyList(), toolTurns = emptyList(),
                options = StreamOptions(briefCtx, ctx.sessionId, onFallbackNotice = ctx.onWarning),
                onChunk = {}
            )
            synchronized(ctx.turn) {
                ctx.turn.beginStep()
                ctx.turn.commitStepUsage(res.usage)
            }
            if (res.text.isBlank()) {
                publishStep(TraceStep(stepId, TraceStepType.COUNCIL, label, "$label boş görüş döndürdü", TraceStepStatus.FAILED), 0)
                null
            } else {
                publishStep(TraceStep(stepId, TraceStepType.COUNCIL, label, "$label tamamlandı", TraceStepStatus.COMPLETED), 0)
                PanelBrief(role, model, res.text.trim())
            }
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            val msg = AiError.classifyThrowable(t).userMessage
            publishStep(TraceStep(stepId, TraceStepType.COUNCIL, label, "$label atlandı: $msg", TraceStepStatus.FAILED), 0)
            ctx.onWarning("$label kullanılamadı; diğer üyelerle devam edildi.")
            null
        }
    }

    private suspend fun synthesizeWithFallback(
        ctx: CouncilRunContext,
        synthesizer: ModelSpec,
        briefs: List<PanelBrief>,
        fallbacks: List<ModelSpec>,
        publishStep: (TraceStep, Int) -> Unit
    ): ProtocolStreamResult {
        val mergedNote = if (briefs.isEmpty()) "" else buildString {
            appendLine("[Konsey Üyelerinin Görüşleri — Çelişkileri belirt, tekrar etmeden tek ve net nihai yanıtı yaz]")
            briefs.forEach { b ->
                appendLine("### ${b.role} (${b.model.displayName})")
                appendLine(b.text)
                appendLine()
            }
        }.trim()
        val synCtx = listOf(ctx.dynamicContext, mergedNote).filter { it.isNotBlank() }.joinToString("\n\n")
        val candidates = (listOf(synthesizer) + fallbacks).distinctBy { it.uniqueKey }
        var lastError: Throwable? = null
        for (candidate in candidates) {
            try {
                return streamDirect(ctx.copy(dynamicContext = synCtx), "Baş Sentezci", candidate, ctx.tools, publishStep)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                lastError = t
                val stepId = "council_synth_${candidate.uniqueKey}"
                val failStep = TraceStep(stepId, TraceStepType.COUNCIL, "Baş Sentezci · ${candidate.displayName}", "Yedek modele geçiliyor...", TraceStepStatus.FAILED)
                publishStep(failStep, 0)
                synchronized(ctx.turn) { ctx.turn.addTraceStep(failStep) }
                ctx.onWarning("${candidate.displayName} yanıt veremedi; yedek model deneniyor.")
            }
        }
        throw lastError ?: AiError.ConfigurationError("Konseydeki hiçbir model yanıt veremedi.")
    }

    private suspend fun streamDirect(
        ctx: CouncilRunContext,
        role: String,
        model: ModelSpec,
        tools: List<AppTool>,
        publishStep: (TraceStep, Int) -> Unit
    ): ProtocolStreamResult {
        val stepId = "council_${role.lowercase().replace(' ', '_')}_${model.id.take(16)}"
        val label = "$role · ${model.displayName}"
        publishStep(TraceStep(stepId, TraceStepType.COUNCIL, label, "$label yanıtlıyor...", TraceStepStatus.RUNNING), 1)
        val loop = AgentLoop(maxSteps = AgentLoop.DEFAULT_MAX_STEPS)
        val result = loop.run(
            tools = tools,
            turn = ctx.turn,
            onApprovalRequired = ctx.onApprovalRequired,
            onChunk = ctx.onChunk,
            onTraceUpdate = { update -> ctx.onStepStateChanged(update.steps, update.inFlightToolCount) }
        ) { stepTools, toolTurns, stepChunk ->
            val compacted = ToolTurnCompactor.compactForNextStep(toolTurns)
            val plan = ContextWindowManager.fitToWindow(
                ctx.history, ctx.systemPrompt, model.contextWindow, ctx.hydratedAttachments,
                stepTools, compacted, extraContextTokens = ContextWindowManager.estimateTokens(ctx.dynamicContext)
            )
            aiClient.streamReply(
                model = model, history = plan.messages, systemPrompt = plan.systemPrompt,
                effort = ctx.effort, attachmentsByMessageId = plan.attachmentsByMessageId,
                tools = stepTools, toolTurns = compacted,
                options = StreamOptions(ctx.dynamicContext, ctx.sessionId, onFallbackNotice = ctx.onWarning),
                onChunk = stepChunk
            )
        }
        val doneStep = TraceStep(stepId, TraceStepType.COUNCIL, label, "$label tamamlandı", TraceStepStatus.COMPLETED)
        publishStep(doneStep, 0)
        synchronized(ctx.turn) { ctx.turn.addTraceStep(doneStep) }
        return ProtocolStreamResult(
            text = result.finalText,
            thinking = result.combinedThinking,
            usage = result.totalUsage,
            isTruncated = result.isTruncated
        )
    }
}
