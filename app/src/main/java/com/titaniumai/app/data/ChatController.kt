package com.titaniumai.app.data

import com.titaniumai.app.ai.AiClient
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.McpDiscoveryResult
import com.titaniumai.app.ai.McpJsonRpcClient
import com.titaniumai.app.ai.WebSearcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ChatController(
    private val db: ChatDatabase,
    private val vault: KeystoreVault,
    private val settingsStore: SettingsStore,
    private val aiClient: AiClient,
    private val webSearcher: WebSearcher,
    private val repoInspector: GitHubRepoInspector,
    private val mcpClient: McpJsonRpcClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val turnExecutor = ChatTurnExecutor(db, vault, aiClient, webSearcher, repoInspector, mcpClient)

    private val _sessions = MutableStateFlow<List<ChatSession>>(emptyList())
    val sessions: StateFlow<List<ChatSession>> = _sessions.asStateFlow()

    private val _activeSessionId = MutableStateFlow<String?>(null)
    val activeSessionId: StateFlow<String?> = _activeSessionId.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _customModels = MutableStateFlow<List<ModelSpec>>(emptyList())
    val customModels: StateFlow<List<ModelSpec>> = _customModels.asStateFlow()

    private val _mcpServers = MutableStateFlow<List<McpServerConfig>>(emptyList())
    val mcpServers: StateFlow<List<McpServerConfig>> = _mcpServers.asStateFlow()

    private val _skills = MutableStateFlow<List<SkillItem>>(emptyList())
    val skills: StateFlow<List<SkillItem>> = _skills.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private var activeJob: Job? = null

    init {
        refreshAll()
    }

    fun clearNotice() {
        _notice.value = null
    }

    fun showNotice(message: String) {
        _notice.value = message
    }

    fun refreshAll() {
        scope.launch {
            _sessions.value = withContext(Dispatchers.IO) { db.listSessions() }
            _customModels.value = withContext(Dispatchers.IO) { db.listCustomModels() }
            _mcpServers.value = withContext(Dispatchers.IO) { db.listMcpServers() }
            _skills.value = withContext(Dispatchers.IO) { db.listSkills() }
        }
    }

    fun allModels(): List<ModelSpec> = DefaultCatalog.models + _customModels.value

    fun activeModel(): ModelSpec {
        val id = settingsStore.settings.value.activeModelId
        return allModels().firstOrNull { it.id == id } ?: DefaultCatalog.models.first()
    }

    fun startNewChat() {
        stopGeneration()
        _activeSessionId.value = null
        _messages.value = emptyList()
    }

    fun selectSession(sessionId: String) {
        stopGeneration()
        _activeSessionId.value = sessionId
        scope.launch {
            _messages.value = withContext(Dispatchers.IO) { db.listMessages(sessionId) }
        }
    }

    fun deleteSession(sessionId: String) {
        if (_activeSessionId.value == sessionId) startNewChat()
        scope.launch {
            withContext(Dispatchers.IO) { db.deleteSession(sessionId) }
            _sessions.value = withContext(Dispatchers.IO) { db.listSessions() }
        }
    }

    fun clearAllChats() {
        startNewChat()
        scope.launch {
            withContext(Dispatchers.IO) { db.clearAllChats() }
            _sessions.value = emptyList()
        }
    }

    suspend fun searchMatchingSessionIds(query: String): Set<String> = withContext(Dispatchers.IO) {
        db.searchSessionIdsByContent(query)
    }

    suspend fun loadChatsForExport(): List<Pair<ChatSession, List<ChatMessage>>> = withContext(Dispatchers.IO) {
        db.listSessions().map { session -> session to db.listMessages(session.id) }
    }

    fun stopGeneration() {
        activeJob?.cancel()
        activeJob = null
        _isGenerating.value = false
    }

    fun sendMessage(prompt: String, attachments: List<AttachmentItem>) {
        val cleanText = prompt.trim()
        if (cleanText.isEmpty() && attachments.isEmpty()) return
        if (_isGenerating.value) return

        val settings = settingsStore.settings.value
        val model = activeModel()
        AttachmentProcessor.validateVisionSupport(attachments, model.supportsVision, model.displayName)?.let { err ->
            _notice.value = err
            return
        }

        val sessionId = _activeSessionId.value ?: ChatSession(
            title = cleanText.ifBlank { attachments.firstOrNull()?.name ?: "Yeni Sohbet" }.take(44)
        ).also { created ->
            _activeSessionId.value = created.id
            scope.launch(Dispatchers.IO) { db.upsertSession(created) }
            _sessions.value = listOf(created) + _sessions.value
        }.id

        val userMsg = ChatMessage(
            sessionId = sessionId,
            role = MessageRole.USER,
            content = cleanText.ifBlank { "Ekli içerikleri incele." },
            attachmentNames = attachments.map { it.name },
            attachments = attachments.mapNotNull { it.toStored() }
        )
        val detectedRepo = repoInspector.detectRepoRef(cleanText)
        val activeMcps = if (settings.mcpSkillsEnabled) _mcpServers.value.filter { it.enabled } else emptyList()
        val needsResearch = settings.webSearchEnabled || detectedRepo != null || activeMcps.isNotEmpty()
        val assistantMsg = ChatMessage(
            sessionId = sessionId,
            role = MessageRole.ASSISTANT,
            content = "",
            activePhase = if (needsResearch) ProcessPhase.SEARCHING else ProcessPhase.THINKING,
            modelName = model.displayName,
            createdAt = System.currentTimeMillis() + 1
        )

        val historyForModel = _messages.value + userMsg
        _messages.value = historyForModel + assistantMsg
        _isGenerating.value = true

        activeJob = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    db.upsertMessage(userMsg)
                    val updatedSession = _sessions.value.firstOrNull { it.id == sessionId }
                        ?.copy(updatedAt = System.currentTimeMillis())
                    if (updatedSession != null) db.upsertSession(updatedSession)
                    _sessions.value = db.listSessions()
                }
                turnExecutor.executeTurn(
                    model = model,
                    settings = settings,
                    activeSkills = _skills.value.filter { it.enabled },
                    activeMcpServers = activeMcps,
                    historyForModel = historyForModel,
                    targetAssistant = assistantMsg,
                    preloadedAttachments = mapOf(userMsg.id to attachments),
                    detectedRepo = detectedRepo,
                    isContinuation = false,
                    onUpdate = { snap -> scope.launch { updateMessageInList(snap) } }
                )
                _mcpServers.value = withContext(Dispatchers.IO) { db.listMcpServers() }
            } finally {
                _isGenerating.value = false
                activeJob = null
            }
        }
    }

    fun continueInterrupted(messageId: String) {
        if (_isGenerating.value) return
        val list = _messages.value
        val idx = list.indexOfFirst { it.id == messageId && it.role == MessageRole.ASSISTANT }
        if (idx < 0) return
        val partialMsg = list[idx]
        val settings = settingsStore.settings.value
        val model = activeModel()

        val resuming = partialMsg.copy(
            activePhase = ProcessPhase.THINKING,
            isInterrupted = false,
            isError = false,
            errorMessage = ""
        )
        updateMessageInList(resuming)
        _isGenerating.value = true

        val continuationPrompt = ChatMessage(
            sessionId = partialMsg.sessionId,
            role = MessageRole.USER,
            content = "Önceki yanıt yarıda kesildi. Tekrar etmeden kaldığın yerden doğrudan devam et."
        )
        val historyForModel = list.take(idx + 1) + continuationPrompt

        activeJob = scope.launch {
            try {
                turnExecutor.executeTurn(
                    model = model,
                    settings = settings,
                    activeSkills = _skills.value.filter { it.enabled },
                    activeMcpServers = emptyList(),
                    historyForModel = historyForModel,
                    targetAssistant = resuming,
                    preloadedAttachments = emptyMap(),
                    detectedRepo = null,
                    isContinuation = true,
                    onUpdate = { snap -> scope.launch { updateMessageInList(snap) } }
                )
            } finally {
                _isGenerating.value = false
                activeJob = null
            }
        }
    }

    fun editAndResend(messageId: String, updatedText: String) {
        val clean = updatedText.trim()
        if (clean.isEmpty() || _isGenerating.value) return
        val list = _messages.value
        val idx = list.indexOfFirst { it.id == messageId && it.role == MessageRole.USER }
        if (idx < 0) return
        val target = list[idx]
        val hydrated = target.attachments.mapNotNull { AttachmentProcessor.hydrate(it) }
        _messages.value = list.take(idx)
        scope.launch(Dispatchers.IO) { db.deleteMessagesFrom(target.sessionId, target.createdAt) }
        sendMessage(clean, hydrated)
    }

    fun deleteMessage(messageId: String) {
        if (_isGenerating.value) return
        val target = _messages.value.firstOrNull { it.id == messageId } ?: return
        _messages.value = _messages.value.filterNot { it.id == messageId }
        scope.launch(Dispatchers.IO) {
            AttachmentProcessor.deleteFiles(target.attachments.map { it.filePath })
            db.deleteMessage(messageId)
        }
    }

    suspend fun syncProviderModels(provider: ProviderId): Result<Int> = runCatching {
        val fetched = aiClient.fetchAvailableModels(provider)
        val existingIds = allModels().map { "${it.provider.name}:${it.id}" }.toSet()
        val added = fetched.filter { "${it.provider.name}:${it.id}" !in existingIds }
        withContext(Dispatchers.IO) { added.forEach { db.upsertCustomModel(it) } }
        _customModels.value = withContext(Dispatchers.IO) { db.listCustomModels() }
        added.size
    }

    fun regenerateLast() {
        val list = _messages.value
        val lastUser = list.lastOrNull { it.role == MessageRole.USER } ?: return
        val hydrated = lastUser.attachments.mapNotNull { AttachmentProcessor.hydrate(it) }
        val trimmed = list.dropLastWhile { it.role == MessageRole.ASSISTANT }
        _messages.value = trimmed.dropLast(1)
        scope.launch(Dispatchers.IO) { db.deleteMessagesFrom(lastUser.sessionId, lastUser.createdAt) }
        sendMessage(lastUser.content, hydrated)
    }

    fun addCustomModel(model: ModelSpec) = launchRefreshModels { db.upsertCustomModel(model) }
    fun deleteCustomModel(id: String) = launchRefreshModels { db.deleteCustomModel(id) }

    fun upsertMcpServer(server: McpServerConfig, bearerToken: String? = null) {
        scope.launch {
            if (bearerToken != null) vault.saveMcpToken(server.id, bearerToken)
            withContext(Dispatchers.IO) { db.upsertMcpServer(server) }
            _mcpServers.value = withContext(Dispatchers.IO) { db.listMcpServers() }
        }
    }

    fun deleteMcpServer(id: String) {
        scope.launch {
            vault.deleteMcpToken(id)
            withContext(Dispatchers.IO) { db.deleteMcpServer(id) }
            _mcpServers.value = withContext(Dispatchers.IO) { db.listMcpServers() }
        }
    }

    fun getMcpToken(serverId: String): String = vault.getMcpToken(serverId)
    fun hasMcpToken(serverId: String): Boolean = vault.hasMcpToken(serverId)
    fun saveMcpToken(serverId: String, token: String) = vault.saveMcpToken(serverId, token)

    suspend fun discoverMcpServer(server: McpServerConfig, tokenOverride: String? = null): McpDiscoveryResult {
        val token = tokenOverride ?: vault.getMcpToken(server.id)
        if (tokenOverride != null) vault.saveMcpToken(server.id, tokenOverride)
        val result = mcpClient.discoverTools(server.endpointUrl, token)
        if (result.success) {
            withContext(Dispatchers.IO) { db.upsertMcpServer(server.copy(discoveredToolCount = result.tools.size)) }
            _mcpServers.value = withContext(Dispatchers.IO) { db.listMcpServers() }
        }
        return result
    }

    fun upsertSkill(skill: SkillItem) = launchRefreshSkills { db.upsertSkill(skill) }
    fun deleteSkill(id: String) = launchRefreshSkills { db.deleteSkill(id) }

    private fun launchRefreshModels(action: () -> Unit) {
        scope.launch {
            withContext(Dispatchers.IO) { action() }
            _customModels.value = withContext(Dispatchers.IO) { db.listCustomModels() }
        }
    }

    private fun launchRefreshSkills(action: () -> Unit) {
        scope.launch {
            withContext(Dispatchers.IO) { action() }
            _skills.value = withContext(Dispatchers.IO) { db.listSkills() }
        }
    }

    private fun updateMessageInList(updated: ChatMessage) {
        _messages.value = _messages.value.map { if (it.id == updated.id) updated else it }
    }
}
