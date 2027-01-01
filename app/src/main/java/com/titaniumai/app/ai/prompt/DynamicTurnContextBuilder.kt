package com.titaniumai.app.ai.prompt

import com.titaniumai.app.ai.tools.ResolvedSkills

/**
 * Builds turn-scoped ephemeral context attached ONLY to the latest user message,
 * keeping the static system prompt and earlier message prefixes untouched for caching.
 */
object DynamicTurnContextBuilder {
    fun build(
        detectedRepo: Pair<String, String>?,
        resolvedSkills: ResolvedSkills,
        @Suppress("UNUSED_PARAMETER") hasWebTool: Boolean = false,
        preloadedMcpNames: List<String> = emptyList()
    ): String = buildList {
        if (resolvedSkills.dynamicContextBlock.isNotBlank()) {
            add(resolvedSkills.dynamicContextBlock.trim())
        }
        if (detectedRepo != null) {
            add("GitHub: ${detectedRepo.first}/${detectedRepo.second}. Önce github_repo_tree, sonra github_read_file (gerekirse start_line/end_line) kullan.")
        }
        if (preloadedMcpNames.isNotEmpty()) {
            add("Hazır MCP: ${preloadedMcpNames.joinToString(", ")}.")
        }
    }.joinToString("\n\n")
}
