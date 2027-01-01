package com.titaniumai.app.ai.tools

import com.titaniumai.app.ai.AppTool
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolExecutionResult
import com.titaniumai.app.ai.trace.TraceStepType
import com.titaniumai.app.data.McpServerConfig
import com.titaniumai.app.data.SkillItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Unified hybrid capability activation meta-tool (`activate_capability`).
 * - Fast path: MCPs/Skills explicitly selected via `/` chips or clear natural-language
 *   matches are preloaded before the first request and excluded from this catalog.
 * - Autonomous path: any remaining enabled MCP servers or Skills are listed here in a
 *   compact, deterministically sorted catalog so the model can activate them on demand.
 * - Zero overhead: returns `null` when both unloaded lists are empty (0 tokens sent).
 */
object CapabilityActivator {
    const val TOOL_NAME = "activate_capability"
    private const val MAX_MCP_SUMMARY_CHARS = 56

    fun createToolOrNull(
        unloadedServers: List<McpServerConfig>,
        unloadedSkills: List<SkillItem>,
        usedToolNames: MutableSet<String>,
        preloadedServers: List<McpServerConfig> = emptyList(),
        loadServerTools: suspend (McpServerConfig, MutableSet<String>) -> Pair<List<AppTool>, String?>
    ): AppTool? {
        if (unloadedServers.isEmpty() && unloadedSkills.isEmpty()) return null

        val sortedServers = unloadedServers.sortedBy { it.id }
        val sortedSkills = unloadedSkills.sortedBy { it.id }
        val catalogParts = buildList {
            sortedServers.forEach { srv ->
                val summary = McpToolSelector.serverSummary(srv).trim().take(MAX_MCP_SUMMARY_CHARS)
                add("mcp: ${srv.id} (${srv.name}: $summary)")
            }
            sortedSkills.forEach { skill ->
                add("skill: ${skill.id} (${skill.name})")
            }
        }
        val def = ToolDefinition(
            name = TOOL_NAME,
            description = "Ek MCP araçlarını veya beceri talimatlarını etkinleştirir. Katalog: ${catalogParts.joinToString("; ")}",
            inputSchemaJson = """{"type":"object","properties":{"type":{"type":"string","enum":["mcp","skill"]},"id":{"type":"string"}},"required":["type","id"]}"""
        )

        val activatedMcpIds: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
        val activatedSkillIds: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
        val serverLocks = ConcurrentHashMap<String, Mutex>()

        return object : AppTool {
            override val definition: ToolDefinition = def
            override val isReadOnly: Boolean = true
            override val traceType: TraceStepType = TraceStepType.CAPABILITY

            override suspend fun execute(args: JsonObject): ToolExecutionResult {
                val type = args.str("type")?.trim()?.lowercase().orEmpty()
                val rawId = args.str("id")?.trim().orEmpty()
                if (type.isBlank() || rawId.isBlank()) {
                    return ToolExecutionResult(
                        content = "Hata: 'type' ('mcp' veya 'skill') ve 'id' parametreleri zorunludur.",
                        summary = "Eksik yetenek parametresi",
                        isError = true,
                        traceType = TraceStepType.CAPABILITY
                    )
                }
                return when (type) {
                    "mcp" -> activateMcp(rawId, sortedServers, preloadedServers, activatedMcpIds, serverLocks, usedToolNames, loadServerTools)
                    "skill" -> activateSkill(rawId, sortedSkills, activatedSkillIds)
                    else -> ToolExecutionResult(
                        content = "Hata: Geçersiz yetenek türü '$type'. Yalnızca 'mcp' veya 'skill' desteklenir.",
                        summary = "Geçersiz yetenek türü: $type",
                        isError = true,
                        traceType = TraceStepType.CAPABILITY
                    )
                }
            }
        }
    }

    private fun normalizeMcpLookupSlug(raw: String): String {
        val stripped = raw.trim().lowercase()
            .removePrefix("mcp_")
            .replace(Regex("_[0-9a-f]{4}$"), "")
        return SlashCommandParser.slugify(stripped)
    }

    private fun matchesMcp(server: McpServerConfig, rawId: String, slug: String): Boolean =
        server.id.equals(rawId, ignoreCase = true) ||
            server.name.equals(rawId, ignoreCase = true) ||
            SlashCommandParser.slugify(server.name) == slug ||
            normalizeMcpLookupSlug(server.name) == slug ||
            normalizeMcpLookupSlug(server.id) == slug

    private suspend fun activateMcp(
        rawId: String,
        servers: List<McpServerConfig>,
        preloadedServers: List<McpServerConfig>,
        activatedIds: MutableSet<String>,
        serverLocks: ConcurrentHashMap<String, Mutex>,
        usedToolNames: MutableSet<String>,
        loadServerTools: suspend (McpServerConfig, MutableSet<String>) -> Pair<List<AppTool>, String?>
    ): ToolExecutionResult {
        val slug = normalizeMcpLookupSlug(rawId)
        preloadedServers.firstOrNull { matchesMcp(it, rawId, slug) }?.let { already ->
            return ToolExecutionResult(
                content = "${already.name} sunucusunun araçları bu turda zaten yüklü; araçlarını doğrudan çağırabilirsin.",
                summary = "${already.name} zaten yüklü",
                isError = false,
                traceType = TraceStepType.CAPABILITY
            )
        }
        val target = servers.firstOrNull { matchesMcp(it, rawId, slug) } ?: return ToolExecutionResult(
            content = "Hata: '$rawId' ile eşleşen aktif MCP sunucusu bulunamadı. Geçerli kimlikler: ${servers.joinToString(", ") { it.id }}",
            summary = "Bilinmeyen MCP: $rawId",
            isError = true,
            traceType = TraceStepType.CAPABILITY
        )

        val lock = serverLocks.computeIfAbsent(target.id) { Mutex() }
        return lock.withLock {
            if (target.id in activatedIds) {
                return@withLock ToolExecutionResult(
                    content = "${target.name} bağlantısı zaten etkinleştirildi; mevcut araçları kullanabilirsin.",
                    summary = "${target.name} zaten etkin",
                    isError = false,
                    traceType = TraceStepType.CAPABILITY
                )
            }

            val (loadedTools, err) = try {
                loadServerTools(target, usedToolNames)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                emptyList<AppTool>() to (t.message?.takeIf { it.isNotBlank() } ?: "Bağlantı hatası")
            }
            if (err != null) {
                return@withLock ToolExecutionResult(
                    content = "MCP sunucusu (${target.name}) etkinleştirilemedi: $err",
                    summary = "${target.name} bağlantı hatası",
                    isError = true,
                    traceType = TraceStepType.CAPABILITY
                )
            }
            if (loadedTools.isEmpty()) {
                return@withLock ToolExecutionResult(
                    content = "${target.name} sunucusunda kullanılabilir araç bulunamadı.",
                    summary = "${target.name} bağlantısı etkinleştirildi (0 araç)",
                    isError = false,
                    traceType = TraceStepType.CAPABILITY
                )
            }
            activatedIds.add(target.id)
            val names = loadedTools.joinToString(", ") { it.definition.name }
            ToolExecutionResult(
                content = "${target.name} bağlantısı etkinleştirildi (${loadedTools.size} araç). Kullanılabilir araçlar: $names",
                summary = "${target.name} bağlantısı etkinleştirildi (${loadedTools.size} araç)",
                sources = listOf("MCP: ${target.name}"),
                discoveredTools = loadedTools,
                traceType = TraceStepType.CAPABILITY
            )
        }
    }

    private fun activateSkill(
        rawId: String,
        skills: List<SkillItem>,
        activatedIds: MutableSet<String>
    ): ToolExecutionResult {
        val slug = SlashCommandParser.slugify(rawId)
        val target = skills.firstOrNull {
            it.id.equals(rawId, ignoreCase = true) ||
                it.name.equals(rawId, ignoreCase = true) ||
                SlashCommandParser.slugify(it.name) == slug ||
                SlashCommandParser.slugify(it.id.removePrefix("skill_")) == slug
        } ?: return ToolExecutionResult(
            content = "Hata: '$rawId' ile eşleşen aktif beceri bulunamadı. Geçerli kimlikler: ${skills.joinToString(", ") { it.id }}",
            summary = "Bilinmeyen beceri: $rawId",
            isError = true,
            traceType = TraceStepType.CAPABILITY
        )

        if (!activatedIds.add(target.id)) {
            return ToolExecutionResult(
                content = "${target.name} becerisi zaten etkinleştirildi; önceki talimatı uygula.",
                summary = "${target.name} zaten etkin",
                isError = false,
                traceType = TraceStepType.CAPABILITY
            )
        }

        val instruction = SkillResolver.clipInstruction(target.instruction)
        return ToolExecutionResult(
            content = "[Beceri: ${target.name}]\n$instruction",
            summary = "${target.name} becerisi etkinleştirildi",
            isError = false,
            traceType = TraceStepType.CAPABILITY
        )
    }
}
