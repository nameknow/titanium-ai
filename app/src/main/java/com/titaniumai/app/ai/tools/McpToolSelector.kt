package com.titaniumai.app.ai.tools

import com.titaniumai.app.data.McpCatalog
import com.titaniumai.app.data.McpServerConfig

/**
 * Helper for hybrid lazy MCP preloading: selects only servers explicitly picked
 * via `/` chips or clearly referenced by name in natural language (outside URLs).
 * Autonomous on-demand activation is handled by `CapabilityActivator`.
 */
object McpToolSelector {

    fun serverSummary(server: McpServerConfig): String {
        val normUrl = server.endpointUrl.trim().trimEnd('/').lowercase()
        val entry = McpCatalog.entries.firstOrNull {
            it.id == server.id || it.endpointUrl.trim().trimEnd('/').lowercase() == normUrl
        }
        return entry?.description ?: "${server.name} MCP araçları"
    }

    fun selectPreloadServers(
        prompt: String,
        enabledServers: List<McpServerConfig>,
        explicitServerIds: List<String> = emptyList()
    ): List<McpServerConfig> {
        if (enabledServers.isEmpty()) return emptyList()
        val explicitSet = explicitServerIds.toSet()
        val promptNoUrls = SlashCommandParser.stripUrls(prompt)
        val promptSlug = SlashCommandParser.slugify(promptNoUrls)
        val promptWords = promptSlug.split('-').filter { it.isNotBlank() }.toSet()

        return enabledServers.filter { server ->
            if (server.id in explicitSet) return@filter true
            val nameSlug = SlashCommandParser.slugify(server.name)
            if (nameSlug.length < 3) return@filter false
            if (nameSlug.contains('-')) {
                promptSlug.contains(nameSlug)
            } else {
                nameSlug in promptWords
            }
        }
    }
}
