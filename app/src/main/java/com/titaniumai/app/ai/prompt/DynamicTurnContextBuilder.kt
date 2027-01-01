package com.titaniumai.app.ai.prompt

import com.titaniumai.app.ai.tools.ResolvedSkills
import com.titaniumai.app.data.ThinkingStyle

/**
 * Builds turn-scoped ephemeral context attached ONLY to the latest user message,
 * keeping the static system prompt and earlier message prefixes untouched for caching.
 */
object DynamicTurnContextBuilder {
    const val INVENTION_DISCIPLINE_BLOCK =
        "[Keşif Modu — İlk İlkelerden Akıl Yürütme] " +
            "1) Varsayılan kalıpları sorgula, problemi temel fiziksel/mantıksal aksiyomlara indir. " +
            "2) En az 2 alışılmadık ama uygulanabilir yaklaşım üret. " +
            "3) Kısıt, maliyet ve hata modlarını somut rakamlarla test edip zayıf olanı ele. " +
            "4) En güçlü çözümü net prototip veya uygulama adımıyla sun."

    fun build(
        detectedRepo: Pair<String, String>?,
        resolvedSkills: ResolvedSkills,
        @Suppress("UNUSED_PARAMETER") hasWebTool: Boolean = false,
        preloadedMcpNames: List<String> = emptyList(),
        thinkingStyle: ThinkingStyle = ThinkingStyle.BALANCED
    ): String = buildList {
        if (thinkingStyle == ThinkingStyle.INVENTION) {
            add(INVENTION_DISCIPLINE_BLOCK)
        }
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
