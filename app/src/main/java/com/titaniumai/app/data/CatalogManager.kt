package com.titaniumai.app.data

import com.titaniumai.app.ai.AiGateway
import com.titaniumai.app.ai.McpDiscoveryResult
import com.titaniumai.app.ai.McpSessionManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class CatalogManager(
    private val db: ChatStore,
    private val vault: SecretStore,
    private val aiClient: AiGateway,
    private val mcpSessionManager: McpSessionManager,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher
) {
    private val _customModels = MutableStateFlow<List<ModelSpec>>(emptyList())
    val customModels: StateFlow<List<ModelSpec>> = _customModels.asStateFlow()

    private val _mcpServers = MutableStateFlow<List<McpServerConfig>>(emptyList())
    val mcpServers: StateFlow<List<McpServerConfig>> = _mcpServers.asStateFlow()

    private val _skills = MutableStateFlow<List<SkillItem>>(emptyList())
    val skills: StateFlow<List<SkillItem>> = _skills.asStateFlow()

    private val _councils = MutableStateFlow<List<AgentCouncil>>(emptyList())
    val councils: StateFlow<List<AgentCouncil>> = _councils.asStateFlow()

    suspend fun refresh() {
        _customModels.value = withContext(ioDispatcher) { db.listCustomModels() }
        _mcpServers.value = withContext(ioDispatcher) { db.listMcpServers() }
        _skills.value = withContext(ioDispatcher) { db.listSkills() }
        _councils.value = withContext(ioDispatcher) { db.listCouncils() }
    }

    suspend fun refreshMcpServers() {
        _mcpServers.value = withContext(ioDispatcher) { db.listMcpServers() }
    }

    fun allModels(): List<ModelSpec> = DefaultCatalog.models + _customModels.value

    fun configuredProviders(): Set<ProviderId> = ProviderId.entries.filter { provider ->
        if (!provider.requiresApiKey) vault.getBaseUrl(provider).isNotBlank()
        else vault.getApiKey(provider).isNotBlank()
    }.toSet()

    suspend fun syncProviderModels(provider: ProviderId): Result<Int> = runCatching {
        val fetched = aiClient.fetchAvailableModels(provider)
        val existingKeys = allModels().map { it.uniqueKey }.toSet()
        val added = fetched.filter { it.uniqueKey !in existingKeys }
        withContext(ioDispatcher) { added.forEach { db.upsertCustomModel(it) } }
        _customModels.value = withContext(ioDispatcher) { db.listCustomModels() }
        added.size
    }

    fun addCustomModel(model: ModelSpec) = launchModels { db.upsertCustomModel(model) }

    fun deleteCustomModel(provider: ProviderId, modelId: String) =
        launchModels { db.deleteCustomModel(provider, modelId) }

    fun upsertMcpServer(server: McpServerConfig, bearerToken: String? = null) {
        scope.launch {
            if (bearerToken != null) {
                vault.saveMcpToken(server.id, bearerToken)
                mcpSessionManager.invalidate(server.id)
            }
            withContext(ioDispatcher) { db.upsertMcpServer(server) }
            _mcpServers.value = withContext(ioDispatcher) { db.listMcpServers() }
        }
    }

    fun trustMcpServer(serverId: String) {
        val current = _mcpServers.value.firstOrNull { it.id == serverId } ?: return
        if (current.trustMode == McpTrustMode.TRUSTED) return
        upsertMcpServer(current.copy(trustMode = McpTrustMode.TRUSTED))
    }

    fun deleteMcpServer(id: String) {
        scope.launch {
            vault.deleteMcpToken(id)
            mcpSessionManager.invalidate(id)
            withContext(ioDispatcher) { db.deleteMcpServer(id) }
            _mcpServers.value = withContext(ioDispatcher) { db.listMcpServers() }
        }
    }

    fun saveMcpToken(serverId: String, token: String) {
        vault.saveMcpToken(serverId, token)
        scope.launch { mcpSessionManager.invalidate(serverId) }
    }

    suspend fun discoverMcpServer(
        server: McpServerConfig,
        tokenOverride: String? = null,
        forceRefresh: Boolean = true
    ): McpDiscoveryResult {
        val token = tokenOverride ?: vault.getMcpToken(server.id)
        if (tokenOverride != null) vault.saveMcpToken(server.id, tokenOverride)
        val result = mcpSessionManager.getOrDiscover(server, token, forceRefresh = forceRefresh)
        if (result.success) {
            withContext(ioDispatcher) { db.upsertMcpServer(server.copy(discoveredToolCount = result.tools.size)) }
            _mcpServers.value = withContext(ioDispatcher) { db.listMcpServers() }
        }
        return result
    }

    fun upsertSkill(skill: SkillItem) = launchSkills { db.upsertSkill(skill) }
    fun deleteSkill(id: String) = launchSkills { db.deleteSkill(id) }

    fun upsertCouncil(council: AgentCouncil) = launchCouncils { db.upsertCouncil(council) }
    fun deleteCouncil(id: String) = launchCouncils { db.deleteCouncil(id) }

    private fun launchModels(action: () -> Unit) {
        scope.launch {
            withContext(ioDispatcher) { action() }
            _customModels.value = withContext(ioDispatcher) { db.listCustomModels() }
        }
    }

    private fun launchSkills(action: () -> Unit) {
        scope.launch {
            withContext(ioDispatcher) { action() }
            _skills.value = withContext(ioDispatcher) { db.listSkills() }
        }
    }

    private fun launchCouncils(action: () -> Unit) {
        scope.launch {
            withContext(ioDispatcher) { action() }
            _councils.value = withContext(ioDispatcher) { db.listCouncils() }
        }
    }
}
