package com.titaniumai.app.ai.prompt

import com.titaniumai.app.ai.tools.ResolvedSkills
import com.titaniumai.app.data.ThinkingStyle

/**
 * Builds turn-scoped ephemeral context attached ONLY to the latest user message,
 * keeping the static system prompt and earlier message prefixes untouched for caching.
 */
object DynamicTurnContextBuilder {
    const val INVENTION_DISCIPLINE_BLOCK =
        "[Keşif Modu — İlk İlkeler & Tersine Çevirme] Klişe ve ortalama cevapları ele. " +
            "Yanıtını şu 4 kısa eksende kur: " +
            "(1) Aksiyom: Problemi en temel gerçeğine indir. " +
            "(2) Tersine Çevirme: Herkesin doğru saydığı gizli varsayımı yakala ve tersine çevir. " +
            "(3) Yeni Mekanizma: En az 2 alışılmadık ama uygulanabilir yaklaşım üret, en güçlüsünü seç. " +
            "(4) Kırılma Noktası & İlk Adım: Fikrin en zayıf noktasını ve onu test edecek tek somut ilk adımı yaz."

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
