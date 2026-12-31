package com.titaniumai.app.data

import android.os.SystemClock
import com.titaniumai.app.ai.AiClient
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.WebSearcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class ChatTurnExecutor(
    private val db: ChatDatabase,
    private val aiClient: AiClient,
    private val webSearcher: WebSearcher,
    private val repoInspector: GitHubRepoInspector
) {
    suspend fun executeTurn(
        model: ModelSpec,
        settings: AppSettings,
        activeSkills: List<SkillItem>,
        historyForModel: List<ChatMessage>,
        targetAssistant: ChatMessage,
        preloadedAttachments: Map<String, List<AttachmentItem>>,
        detectedRepo: Pair<String, String>?,
        cleanPrompt: String,
        isContinuation: Boolean,
        onUpdate: (ChatMessage) -> Unit
    ) {
        var current = targetAssistant
        val startMs = SystemClock.uptimeMillis()
        val researchContext = StringBuilder()
        val traceParts = mutableListOf<String>()
        var totalSources = current.searchSourceCount
        val textBuf = StringBuilder(if (isContinuation) targetAssistant.content else "")
        val thinkBuf = StringBuilder(if (isContinuation) targetAssistant.thinking else "")
        var thinkingStartedMs = 0L
        var thinkingDoneSec = targetAssistant.thinkingSeconds

        try {
            if (!isContinuation) {
                if (detectedRepo != null) {
                    val repoResult = repoInspector.inspect(detectedRepo.first, detectedRepo.second)
                    researchContext.append(repoResult.contextBlock).append("\n")
                    traceParts.add(repoResult.traceSummary)
                    totalSources += repoResult.filesReadCount.coerceAtLeast(1)
                }
                if (settings.webSearchEnabled && cleanPrompt.isNotBlank()) {
                    val result = webSearcher.search(cleanPrompt)
                    if (result.snippets.isNotEmpty()) {
                        researchContext.append("Güncel Web Araması Sonuçları:\n")
                        researchContext.append(result.snippets.joinToString("\n"))
                    }
                    traceParts.add(result.traceSummary)
                    totalSources += result.snippets.size
                }
                if (traceParts.isNotEmpty()) {
                    current = current.copy(
                        searchTrace = traceParts.joinToString("\n\n"),
                        searchSourceCount = totalSources,
                        activePhase = ProcessPhase.THINKING
                    )
                    onUpdate(current)
                }
            }

            val hydratedMap = withContext(Dispatchers.IO) {
                hydrateHistoryAttachments(historyForModel, preloadedAttachments)
            }
            val composedSystem = buildSystemPrompt(settings, activeSkills, researchContext.toString())
            var lastFlushMs = 0L

            aiClient.streamReply(
                model = model,
                history = historyForModel,
                systemPrompt = composedSystem,
                effort = settings.reasoningEffort,
                attachmentsByMessageId = hydratedMap
            ) { chunk ->
                if (chunk.thinkingDelta.isNotEmpty()) {
                    if (thinkingStartedMs == 0L) thinkingStartedMs = SystemClock.uptimeMillis()
                    thinkBuf.append(chunk.thinkingDelta)
                }
                if (chunk.textDelta.isNotEmpty()) {
                    if (thinkingStartedMs > 0L && thinkingDoneSec == 0) {
                        thinkingDoneSec = ((SystemClock.uptimeMillis() - thinkingStartedMs) / 1000L)
                            .toInt().coerceAtLeast(1)
                    }
                    textBuf.append(chunk.textDelta)
                }
                val now = SystemClock.uptimeMillis()
                if (lastFlushMs == 0L || now - lastFlushMs >= 40L) {
                    lastFlushMs = now
                    val phase = if (textBuf.isNotEmpty()) ProcessPhase.IDLE else ProcessPhase.THINKING
                    val snap = current.copy(
                        content = textBuf.toString(),
                        thinking = thinkBuf.toString(),
                        thinkingSeconds = thinkingDoneSec,
                        activePhase = phase
                    )
                    current = snap
                    onUpdate(snap)
                }
            }

            val elapsedSec = if (thinkingDoneSec > 0) thinkingDoneSec
            else if (thinkBuf.isNotEmpty()) ((SystemClock.uptimeMillis() - startMs) / 1000L).toInt().coerceAtLeast(1)
            else 0

            val finalMsg = current.copy(
                content = textBuf.toString().ifBlank { "Yanıt alınamadı." },
                thinking = thinkBuf.toString(),
                thinkingSeconds = elapsedSec,
                activePhase = ProcessPhase.IDLE,
                isInterrupted = false,
                errorMessage = ""
            )
            onUpdate(finalMsg)
            withContext(Dispatchers.IO) { db.upsertMessage(finalMsg) }
        } catch (_: CancellationException) {
            val hasPartial = textBuf.isNotEmpty()
            val stopped = current.copy(
                content = textBuf.toString(),
                thinking = thinkBuf.toString(),
                activePhase = ProcessPhase.IDLE,
                isInterrupted = hasPartial,
                errorMessage = if (hasPartial) "Kullanıcı tarafından durduruldu" else ""
            )
            onUpdate(stopped)
            withContext(Dispatchers.IO) { db.upsertMessage(stopped) }
        } catch (e: Exception) {
            val reason = e.message?.ifBlank { null } ?: "Beklenmeyen bir bağlantı hatası oluştu."
            val hasPartial = textBuf.isNotEmpty()
            val failed = if (hasPartial) {
                current.copy(
                    content = textBuf.toString(),
                    thinking = thinkBuf.toString(),
                    activePhase = ProcessPhase.IDLE,
                    isError = false,
                    isInterrupted = true,
                    errorMessage = reason
                )
            } else {
                current.copy(
                    content = reason,
                    thinking = thinkBuf.toString(),
                    activePhase = ProcessPhase.IDLE,
                    isError = true,
                    isInterrupted = false,
                    errorMessage = reason
                )
            }
            onUpdate(failed)
            withContext(Dispatchers.IO) { db.upsertMessage(failed) }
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
        researchContext: String
    ): String = buildString {
        append(settings.systemPrompt.trim())
        if (settings.mcpSkillsEnabled && activeSkills.isNotEmpty()) {
            append("\n\nAktif Beceriler:")
            activeSkills.forEach { append("\n- ${it.name}: ${it.instruction}") }
        }
        if (researchContext.isNotBlank()) {
            append("\n\n")
            append(researchContext.trim())
        }
    }
}
