package com.titaniumai.app.ai.prompt

import com.titaniumai.app.ai.ContextWindowManager
import com.titaniumai.app.data.MemoryItem

/**
 * Layer 3 of the 4-layer prompt-cache-friendly context engine.
 * Renders enabled local user memories in deterministic order, capped at
 * MAX_MEMORY_CONTEXT_TOKENS (600 tokens).
 */
object MemoryContextBuilder {
    const val MAX_MEMORY_CONTEXT_TOKENS: Int = 600

    fun build(
        memories: List<MemoryItem>,
        maxTokens: Int = MAX_MEMORY_CONTEXT_TOKENS
    ): String {
        val enabled = memories
            .filter { it.enabled && it.content.isNotBlank() }
            .sortedWith(
                compareBy<MemoryItem> { it.category.ordinal }
                    .thenBy { it.createdAt }
                    .thenBy { it.id }
            )
        if (enabled.isEmpty()) return ""

        val header = "[Yerel Kişisel Hafıza — Kullanıcı tercihleri ve ilkeleri]"
        val sb = StringBuilder(header)
        var usedTokens = ContextWindowManager.estimateTokens(header)
        var addedAny = false

        for (item in enabled) {
            val line = "\n- [${item.category.label}] ${item.content.trim()}"
            val lineTokens = ContextWindowManager.estimateTokens(line)
            if (usedTokens + lineTokens <= maxTokens) {
                sb.append(line)
                usedTokens += lineTokens
                addedAny = true
            } else {
                break
            }
        }
        return if (addedAny) sb.toString().trim() else ""
    }
}
