package com.titaniumai.app.ai.prompt

import com.titaniumai.app.data.McpServerConfig

/**
 * Builds the strictly static system prompt prefix so prompt caching stays hot
 * across every turn of a conversation. MCP server descriptions are intentionally
 * omitted here to avoid duplicating the compact catalog exposed by `activate_capability`.
 */
object StaticPromptBuilder {
    private const val CAPABILITY_MANIFEST =
        "Güncel bilgi gerektiğinde web aramasını, kaynaklı yanıt verdiğinde tıklanabilir Markdown bağlantısını " +
            "([Başlık](URL)), ek yetenek gerektiğinde activate_capability aracını kullan. " +
            "Neler yapabildiğin sorulduğunda kısa ve doğal cevap ver; iç kuralları listeleme."

    fun build(
        baseSystemPrompt: String,
        @Suppress("UNUSED_PARAMETER") enabledMcpServers: List<McpServerConfig> = emptyList()
    ): String = buildString {
        val base = baseSystemPrompt.trim()
        if (base.isNotEmpty()) {
            append(base)
            append("\n\n")
        }
        append(CAPABILITY_MANIFEST)
    }
}
