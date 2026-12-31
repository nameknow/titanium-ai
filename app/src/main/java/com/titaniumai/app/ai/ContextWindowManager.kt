package com.titaniumai.app.ai

import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.MessageRole

data class ContextWindowPlan(
    val messages: List<ChatMessage>,
    val systemPrompt: String,
    val estimatedInputTokens: Int,
    val budgetLimitTokens: Int,
    val wasTrimmed: Boolean,
    val droppedMessageCount: Int
)

object ContextWindowManager {
    const val BUDGET_RATIO: Double = 0.80
    private const val MESSAGE_OVERHEAD_TOKENS: Int = 12
    private const val IMAGE_TOKENS_ESTIMATE: Int = 850
    private const val SUMMARY_RESERVE_TOKENS: Int = 220

    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0
        return (text.length + 3) / 4
    }

    fun estimateMessageTokens(
        message: ChatMessage,
        attachments: List<AttachmentItem> = emptyList()
    ): Int {
        var total = MESSAGE_OVERHEAD_TOKENS + estimateTokens(message.content)
        attachments.forEach { att ->
            if (att.isImage) {
                total += IMAGE_TOKENS_ESTIMATE
            } else if (!att.textContent.isNullOrBlank()) {
                total += estimateTokens(att.textContent)
            }
        }
        return total
    }

    fun fitToWindow(
        history: List<ChatMessage>,
        systemPrompt: String,
        contextWindow: Int,
        attachmentsByMessageId: Map<String, List<AttachmentItem>> = emptyMap()
    ): ContextWindowPlan {
        val safeWindow = contextWindow.coerceAtLeast(1024)
        val budget = (safeWindow * BUDGET_RATIO).toInt().coerceAtLeast(512)
        val sysTokens = estimateTokens(systemPrompt)
        val perMessageTokens = history.map { msg ->
            estimateMessageTokens(msg, attachmentsByMessageId[msg.id].orEmpty())
        }
        val totalTokens = sysTokens + perMessageTokens.sum()

        if (totalTokens <= budget || history.size <= 1) {
            return ContextWindowPlan(
                messages = history,
                systemPrompt = systemPrompt,
                estimatedInputTokens = totalTokens,
                budgetLimitTokens = budget,
                wasTrimmed = false,
                droppedMessageCount = 0
            )
        }

        val kept = mutableListOf<ChatMessage>()
        val targetForHistory = (budget - sysTokens - SUMMARY_RESERVE_TOKENS).coerceAtLeast(128)
        var running = 0

        for (i in history.lastIndex downTo 0) {
            val msg = history[i]
            val cost = perMessageTokens[i]
            if (kept.isEmpty() || running + cost <= targetForHistory) {
                kept.add(msg)
                running += cost
            } else {
                break
            }
        }
        kept.reverse()

        val droppedCount = history.size - kept.size
        if (droppedCount <= 0) {
            return ContextWindowPlan(
                messages = history,
                systemPrompt = systemPrompt,
                estimatedInputTokens = totalTokens,
                budgetLimitTokens = budget,
                wasTrimmed = false,
                droppedMessageCount = 0
            )
        }

        val dropped = history.take(droppedCount)
        val summaryHeader = buildCompactSummary(dropped)
        val updatedSystem = if (systemPrompt.isBlank()) {
            summaryHeader
        } else {
            "$systemPrompt\n\n$summaryHeader"
        }
        val finalEstimated = estimateTokens(updatedSystem) + running

        return ContextWindowPlan(
            messages = kept,
            systemPrompt = updatedSystem,
            estimatedInputTokens = finalEstimated,
            budgetLimitTokens = budget,
            wasTrimmed = true,
            droppedMessageCount = droppedCount
        )
    }

    private fun buildCompactSummary(dropped: List<ChatMessage>): String = buildString {
        append("[Bağlam Özeti — ")
        append(dropped.size)
        append(" eski mesaj bağlam sınırı için sıkıştırıldı]\n")
        val highlights = dropped.takeLast(4)
        highlights.forEach { msg ->
            val prefix = if (msg.role == MessageRole.USER) "Kullanıcı" else "Asistan"
            val snippet = msg.content.replace(Regex("\\s+"), " ").trim().take(120)
            if (snippet.isNotBlank()) {
                append("- ")
                append(prefix)
                append(": ")
                append(snippet)
                append('\n')
            }
        }
    }.trim()
}
