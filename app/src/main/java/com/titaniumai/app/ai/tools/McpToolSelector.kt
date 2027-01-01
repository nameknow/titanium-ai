package com.titaniumai.app.ai.tools

import com.titaniumai.app.ai.AppTool
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolExecutionResult
import com.titaniumai.app.data.McpCatalog
import com.titaniumai.app.data.McpServerConfig
import kotlinx.serialization.json.JsonObject

/**
 * Hybrid Lazy MCP selector:
 * - Fast path: preloads ONLY servers explicitly picked via `/` chips or clearly
 *   referenced by name in natural language (outside URLs).
 * - Autonomous path: exposes a single lightweight `activate_mcp_server` meta-tool
 *   so the model can pull any enabled server's schemas on demand without sending
 *   all MCP schemas on simple chats.
 */
object McpToolSelector {
    const val ACTIVATE_TOOL_NAME = "activate_mcp_server"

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

    fun createActivateServerTool(
        unloadedServers: List<McpServerConfig>,
        usedToolNames: MutableSet<String>,
        loadServerTools: suspend (McpServerConfig, MutableSet<String>) -> Pair<List<AppTool>, String?>
    ): AppTool {
        val catalogLines = unloadedServers
            .sortedBy { it.id }
            .joinToString("; ") { srv -> "${srv.id} (${srv.name}: ${serverSummary(srv).take(72)})" }

        val def = ToolDefinition(
            name = ACTIVATE_TOOL_NAME,
            description = "İhtiyaç duyduğunda bir MCP sunucusunun araçlarını dinamik olarak yükler. Kullanılabilir sunucular: $catalogLines",
            inputSchemaJson = """{"type":"object","properties":{"server_id":{"type":"string","description":"Yüklenecek MCP sunucusunun ID veya adı"}},"required":["server_id"]}"""
        )

        val activatedIds: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())
        return object : AppTool {
            override val definition: ToolDefinition = def
            override val isReadOnly: Boolean = true

            override suspend fun execute(args: JsonObject): ToolExecutionResult {
                val rawQuery = args.str("server_id")?.trim().orEmpty()
                if (rawQuery.isBlank()) {
                    return ToolExecutionResult(
                        content = "Hata: 'server_id' parametresi gereklidir.",
                        summary = "Eksik server_id",
                        isError = true
                    )
                }
                val querySlug = SlashCommandParser.slugify(rawQuery)
                val target = unloadedServers.firstOrNull {
                    it.id.equals(rawQuery, ignoreCase = true) ||
                        it.name.equals(rawQuery, ignoreCase = true) ||
                        SlashCommandParser.slugify(it.name) == querySlug ||
                        SlashCommandParser.slugify(it.id.removePrefix("mcp_")) == querySlug
                } ?: return ToolExecutionResult(
                    content = "Hata: '$rawQuery' eşleşen aktif bir MCP sunucusu bulunamadı. Geçerli kimlikler: ${unloadedServers.joinToString(", ") { it.id }}",
                    summary = "Bilinmeyen MCP: $rawQuery",
                    isError = true
                )

                if (!activatedIds.add(target.id)) {
                    return ToolExecutionResult(
                        content = "${target.name} araçları zaten yüklü; mevcut araçları doğrudan kullanabilirsin.",
                        summary = "${target.name} zaten yüklü",
                        isError = false
                    )
                }

                val (loadedTools, err) = loadServerTools(target, usedToolNames)
                if (err != null) {
                    activatedIds.remove(target.id)
                    return ToolExecutionResult(
                        content = "MCP sunucusu (${target.name}) yüklenemedi: $err",
                        summary = "${target.name} bağlantı hatası",
                        isError = true
                    )
                }
                if (loadedTools.isEmpty()) {
                    return ToolExecutionResult(
                        content = "${target.name} sunucusunda kullanılabilir araç bulunamadı.",
                        summary = "${target.name}: 0 araç",
                        isError = false
                    )
                }
                val names = loadedTools.joinToString(", ") { it.definition.name }
                return ToolExecutionResult(
                    content = "${target.name} etkinleştirildi (${loadedTools.size} araç). Bir sonraki adımda şu araçları çağırabilirsin: $names",
                    summary = "${target.name} araçları yüklendi (${loadedTools.size} araç)",
                    sources = listOf("MCP: ${target.name}"),
                    discoveredTools = loadedTools
                )
            }
        }
    }
}
