package com.titaniumai.app.ai

import com.titaniumai.app.ai.prompt.MemoryContextBuilder
import com.titaniumai.app.ai.prompt.ProjectContextBuilder
import com.titaniumai.app.ai.prompt.StaticPromptBuilder
import com.titaniumai.app.data.AppSettings
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.ChatSession
import com.titaniumai.app.data.McpServerConfig
import com.titaniumai.app.data.MemoryItem
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProjectItem
import com.titaniumai.app.data.ProjectNote
import com.titaniumai.app.data.ReasoningEffort
import kotlinx.coroutines.CancellationException

data class ContextBreakdown(
    val systemTokens: Int,
    val projectTokens: Int,
    val memoryTokens: Int,
    val summaryTokens: Int,
    val messagesTokens: Int,
    val contextWindow: Int,
    val hasCompactedSummary: Boolean = false
) {
    val totalTokens: Int
        get() = systemTokens + projectTokens + memoryTokens + summaryTokens + messagesTokens

    val fillRatio: Float
        get() = if (contextWindow <= 0) 0f else (totalTokens.toFloat() / contextWindow.toFloat()).coerceIn(0f, 1f)

    val fillPercent: Int
        get() = (fillRatio * 100f).toInt().coerceIn(0, 100)

    val isNearLimit: Boolean
        get() = fillRatio >= ContextWindowManager.BUDGET_RATIO.toFloat()
}

data class CompactionOutcome(
    val summaryText: String,
    val cutoffCreatedAt: Long
)

object SessionCompactor {
    private const val COMPACTION_SYSTEM_PROMPT =
        "Sen bir oturum sıkıştırma motorusun. Verilen sohbet geçmişini yoğun, yapılandırılmış ve " +
            "bilgi kaybı olmadan özetle. Şu dört başlığı kısa maddeler halinde koru:\n" +
            "1. Alınan Kararlar\n2. Kesin Kısıtlar\n3. Mimari Varsayımlar\n4. Açık Sorular ve Sonraki Adımlar\n" +
            "Gereksiz sohbet cümlelerini at; yalnızca teknik ve bağlamsal gerçekleri yaz."

    fun computeBreakdown(
        settings: AppSettings,
        model: ModelSpec,
        activeMcpServers: List<McpServerConfig>,
        activeProject: ProjectItem?,
        activeProjectNotes: List<ProjectNote>,
        activeMemories: List<MemoryItem>,
        session: ChatSession?,
        messages: List<ChatMessage>
    ): ContextBreakdown {
        val systemText = StaticPromptBuilder.build(settings.systemPrompt, activeMcpServers)
        val projectText = ProjectContextBuilder.build(activeProject, activeProjectNotes)
        val memoryText = MemoryContextBuilder.build(activeMemories)
        val summaryText = session?.summaryText.orEmpty().trim()
        val cutoff = session?.summaryCutoffCreatedAt ?: 0L
        val activeMessages = if (summaryText.isNotEmpty() && cutoff > 0L) {
            messages.filter { it.createdAt > cutoff }.ifEmpty { messages.takeLast(1) }
        } else {
            messages
        }
        return ContextBreakdown(
            systemTokens = ContextWindowManager.estimateTokens(systemText),
            projectTokens = ContextWindowManager.estimateTokens(projectText),
            memoryTokens = ContextWindowManager.estimateTokens(memoryText),
            summaryTokens = ContextWindowManager.estimateTokens(summaryText),
            messagesTokens = activeMessages.sumOf { ContextWindowManager.estimateMessageTokens(it) },
            contextWindow = model.contextWindow.coerceAtLeast(1024),
            hasCompactedSummary = summaryText.isNotEmpty() && cutoff > 0L
        )
    }

    suspend fun compactSession(
        aiClient: AiGateway,
        model: ModelSpec,
        session: ChatSession,
        messages: List<ChatMessage>,
        keepRecentCount: Int = 2
    ): Result<CompactionOutcome> {
        val safeKeep = keepRecentCount.coerceAtLeast(1)
        if (messages.size <= safeKeep) {
            return Result.failure(IllegalStateException("Sıkıştırmak için en az ${safeKeep + 1} mesaj gerekir."))
        }
        val toSummarize = messages.dropLast(safeKeep)
            .filter { it.createdAt > session.summaryCutoffCreatedAt }
        if (toSummarize.isEmpty()) {
            return Result.failure(IllegalStateException("Sıkıştırılacak yeni mesaj bulunmuyor."))
        }
        val cutoffCreatedAt = toSummarize.last().createdAt
        val transcript = buildString {
            if (session.summaryText.isNotBlank()) {
                appendLine("[Mevcut Oturum Özeti]")
                appendLine(session.summaryText.trim())
                appendLine()
            }
            appendLine("[Sıkıştırılacak Yeni Mesajlar]")
            toSummarize.forEach { msg ->
                val roleLabel = if (msg.role == MessageRole.USER) "Kullanıcı" else "Asistan"
                val clean = msg.content.trim().take(2_500)
                if (clean.isNotEmpty()) {
                    appendLine("$roleLabel: $clean")
                    appendLine()
                }
            }
        }.trim()

        val userReq = ChatMessage(
            sessionId = session.id,
            role = MessageRole.USER,
            content = transcript
        )
        return try {
            val result = aiClient.streamReply(
                model = model,
                history = listOf(userReq),
                systemPrompt = COMPACTION_SYSTEM_PROMPT,
                effort = ReasoningEffort.OFF,
                attachmentsByMessageId = emptyMap(),
                tools = emptyList(),
                toolTurns = emptyList(),
                onChunk = {}
            )
            val summary = result.text.trim()
            if (summary.isBlank()) {
                Result.failure(IllegalStateException("Model boş özet döndürdü; geçmiş değiştirilmedi."))
            } else {
                Result.success(CompactionOutcome(summaryText = summary, cutoffCreatedAt = cutoffCreatedAt))
            }
        } catch (c: CancellationException) {
            throw c
        } catch (err: Throwable) {
            val msg = AiError.classifyThrowable(err).userMessage
            Result.failure(IllegalStateException(msg, err))
        }
    }
}
