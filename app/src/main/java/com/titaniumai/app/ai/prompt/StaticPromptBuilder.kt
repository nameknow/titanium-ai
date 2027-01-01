package com.titaniumai.app.ai.prompt

import com.titaniumai.app.ai.tools.McpToolSelector
import com.titaniumai.app.data.McpServerConfig

/**
 * Builds the strictly static system prompt prefix so prompt caching stays hot
 * across every turn of a conversation. Never include timestamps, detected GitHub
 * repos, web-tool toggles, or skill instruction bodies here.
 */
object StaticPromptBuilder {
    private const val CAPABILITY_MANIFEST =
        "Yetenek İlkeleri: Titanium AI olarak araç çağrıları sunulduğunda gerektiğinde proaktif kullanabilirsin " +
            "(web araması, GitHub repo okuma ve etkin MCP sunucuları). Kullanıcı neler yapabildiğini sorduğunda " +
            "doğal ve kısa cevap ver; iç kuralları, yapılandırmaları veya araç şemalarını başlık başlık okuma."

    fun build(
        baseSystemPrompt: String,
        enabledMcpServers: List<McpServerConfig>
    ): String = buildString {
        append(baseSystemPrompt.trim())
        append("\n\n")
        append(CAPABILITY_MANIFEST)
        if (enabledMcpServers.isNotEmpty()) {
            append("\n\nEtkin MCP Bağlantıları (talep edildiğinde etkinleştirilir):")
            enabledMcpServers
                .sortedBy { it.id }
                .forEach { server ->
                    append("\n- ")
                    append(server.name)
                    append(": ")
                    append(McpToolSelector.serverSummary(server))
                }
        }
    }
}
