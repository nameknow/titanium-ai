package com.titaniumai.app.ai.prompt

import com.titaniumai.app.ai.ContextWindowManager
import com.titaniumai.app.data.ProjectItem
import com.titaniumai.app.data.ProjectNote

/**
 * Layer 2 of the 4-layer prompt-cache-friendly context engine.
 * Renders the active project's instruction and enabled pinned knowledge notes
 * in deterministic order, capped at MAX_PROJECT_CONTEXT_TOKENS (2,500 tokens).
 */
object ProjectContextBuilder {
    const val MAX_PROJECT_CONTEXT_TOKENS: Int = 2_500

    fun build(
        project: ProjectItem?,
        notes: List<ProjectNote>,
        maxTokens: Int = MAX_PROJECT_CONTEXT_TOKENS
    ): String {
        if (project == null) return ""
        val instruction = project.instruction.trim()
        val enabledNotes = notes
            .filter { it.enabled && (it.title.isNotBlank() || it.content.isNotBlank()) }
            .sortedWith(
                compareBy<ProjectNote> { it.sortOrder }
                    .thenBy { it.createdAt }
                    .thenBy { it.id }
            )
        if (instruction.isEmpty() && enabledNotes.isEmpty()) return ""

        val header = "[Aktif Proje: ${project.name.trim()}]"
        val sb = StringBuilder(header)
        var usedTokens = ContextWindowManager.estimateTokens(header)

        if (instruction.isNotEmpty()) {
            val block = "\nProje Talimatı:\n$instruction"
            val blockTokens = ContextWindowManager.estimateTokens(block)
            if (usedTokens + blockTokens <= maxTokens) {
                sb.append(block)
                usedTokens += blockTokens
            } else {
                val remainingTokens = (maxTokens - usedTokens - 12).coerceAtLeast(0)
                if (remainingTokens > 0) {
                    val clipped = clipToTokenBudget(instruction, remainingTokens)
                    if (clipped.isNotBlank()) {
                        sb.append("\nProje Talimatı:\n").append(clipped)
                        usedTokens = maxTokens
                    }
                }
            }
        }

        if (enabledNotes.isNotEmpty() && usedTokens < maxTokens) {
            val notesHeader = "\n\nSabit Bilgi Kartları:"
            val headerTokens = ContextWindowManager.estimateTokens(notesHeader)
            if (usedTokens + headerTokens < maxTokens) {
                sb.append(notesHeader)
                usedTokens += headerTokens
                for (note in enabledNotes) {
                    val title = note.title.trim().ifBlank { "Not" }
                    val body = note.content.trim()
                    val entry = "\n- $title: $body"
                    val entryTokens = ContextWindowManager.estimateTokens(entry)
                    if (usedTokens + entryTokens <= maxTokens) {
                        sb.append(entry)
                        usedTokens += entryTokens
                    } else {
                        val remaining = (maxTokens - usedTokens - 10).coerceAtLeast(0)
                        if (remaining >= 24) {
                            val clipped = clipToTokenBudget(body, remaining)
                            if (clipped.isNotBlank()) {
                                sb.append("\n- ").append(title).append(": ").append(clipped)
                            }
                        }
                        break
                    }
                }
            }
        }

        return sb.toString().trim()
    }

    private fun clipToTokenBudget(text: String, maxTokens: Int): String {
        if (maxTokens <= 0 || text.isBlank()) return ""
        val approxChars = (maxTokens * 2.8).toInt().coerceAtLeast(24)
        return if (text.length <= approxChars) text else text.take(approxChars).trimEnd() + "..."
    }
}
