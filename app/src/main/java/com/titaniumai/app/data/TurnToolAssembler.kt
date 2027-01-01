package com.titaniumai.app.data

import com.titaniumai.app.ai.AgentTurn
import com.titaniumai.app.ai.AppTool
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.McpSessionManager
import com.titaniumai.app.ai.WebPageReader
import com.titaniumai.app.ai.WebSearcher
import com.titaniumai.app.ai.tools.CapabilityActivator
import com.titaniumai.app.ai.tools.McpToolSelector
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.Collections

internal class TurnToolAssembler(
    private val db: ChatStore,
    private val vault: SecretStore,
    private val webSearcher: WebSearcher,
    private val repoInspector: GitHubRepoInspector,
    private val mcpSessionManager: McpSessionManager,
    private val ioDispatcher: CoroutineDispatcher
) {
    suspend fun assemble(
        prompt: String,
        settings: AppSettings,
        activeMcpServers: List<McpServerConfig>,
        activeSkills: List<SkillItem>,
        explicitMcpIds: List<String>,
        preloadedSkillIds: Set<String>,
        detectedRepo: Pair<String, String>?,
        isContinuation: Boolean,
        turn: AgentTurn,
        onSearching: () -> Unit
    ): Pair<List<AppTool>, List<String>> {
        val tools = mutableListOf<AppTool>()
        val usedNames: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
        val preloadedNames = mutableListOf<String>()

        if (!isContinuation && settings.effectiveWebSearchMode == WebSearchMode.DEEP) {
            val webTool = webSearcher.asAppTool(settings.webSearchProvider)
            tools.add(webTool)
            usedNames.add(webTool.definition.name)
            val pageTool = WebPageReader(vault).asAppTool()
            tools.add(pageTool)
            usedNames.add(pageTool.definition.name)
        }
        if (detectedRepo != null) {
            val repoTools = repoInspector.createTools()
            tools.addAll(repoTools)
            repoTools.forEach { usedNames.add(it.definition.name) }
        }

        val preloadTargets = if (activeMcpServers.isEmpty()) {
            emptyList()
        } else if (isContinuation) {
            activeMcpServers.filter { mcpSessionManager.isCached(it.id) }
        } else {
            McpToolSelector.selectPreloadServers(prompt, activeMcpServers, explicitMcpIds)
        }
        val preloadIds = preloadTargets.map { it.id }.toSet()
        if (preloadTargets.isNotEmpty() && !isContinuation) onSearching()
        preloadTargets.forEach { server ->
            val (mcpTools, err) = loadMcpServerTools(server, usedNames)
            if (err != null) turn.addTraceLine(err) else {
                tools.addAll(mcpTools)
                preloadedNames.add(server.name)
            }
        }

        if (!isContinuation) {
            val unloadedServers = activeMcpServers.filterNot { it.id in preloadIds }
            val unloadedSkills = activeSkills.filterNot { it.id in preloadedSkillIds }
            CapabilityActivator.createToolOrNull(
                unloadedServers = unloadedServers,
                unloadedSkills = unloadedSkills,
                usedToolNames = usedNames,
                loadServerTools = { srv, names -> loadMcpServerTools(srv, names) }
            )?.let { tools.add(it) }
        }

        return tools to preloadedNames
    }

    private suspend fun loadMcpServerTools(
        server: McpServerConfig,
        usedNames: MutableSet<String>
    ): Pair<List<AppTool>, String?> {
        val token = vault.getMcpToken(server.id)
        val (mcpTools, err) = mcpSessionManager.buildAppTools(server, token, usedNames)
        if (err == null && mcpTools.size != server.discoveredToolCount) {
            withContext(ioDispatcher) {
                db.upsertMcpServer(server.copy(discoveredToolCount = mcpTools.size))
            }
        }
        return mcpTools to err
    }
}
