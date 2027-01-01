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
        hasWebTool: Boolean,
        preloadedMcpNames: List<String> = emptyList()
    ): String = buildList {
        if (resolvedSkills.dynamicContextBlock.isNotBlank()) {
            add(resolvedSkills.dynamicContextBlock.trim())
        }
        if (hasWebTool) {
            add("Web Araması Notu: Güncel bilgi gerektiğinde web_search aracını çağır ve yanıtında yararlandığın her kaynağa tıklanabilir Markdown bağlantısı ([Kaynak Başlığı](https://...)) ile atıf yap.")
        }
        if (detectedRepo != null) {
            add("GitHub İnceleme Notu: Kullanıcı ${detectedRepo.first}/${detectedRepo.second} deposunu paylaştı. Önce github_repo_tree ile dosya ağacını gör, ardından önemli kaynak dosyalarını github_read_file ile okuyarak somut dosya adlarıyla analiz yap.")
        }
        if (preloadedMcpNames.isNotEmpty()) {
            add("Bu Tur İçin Hazır MCP Sunucuları: ${preloadedMcpNames.joinToString(", ")}.")
        }
    }.joinToString("\n\n")
}
