package com.titaniumai.app.data

import android.os.SystemClock
import com.titaniumai.app.ai.AiClient
import com.titaniumai.app.ai.WebSearcher
import kotlinx.coroutines.CancellationException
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
    private val settingsStore: SettingsStore,
    private val aiClient: AiClient,
    private val webSearcher: WebSearcher
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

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

    private var activeJob: Job? = null

    init {
        refreshAll()
    }

    fun refreshAll() {
        scope.launch {
            val loadedSessions = withContext(Dispatchers.IO) { db.listSessions() }
            val loadedModels = withContext(Dispatchers.IO) { db.listCustomModels() }
            val loadedMcp = withContext(Dispatchers.IO) { db.listMcpServers() }
            val loadedSkills = withContext(Dispatchers.IO) { db.listSkills() }
            _sessions.value = loadedSessions
            _customModels.value = loadedModels
            _mcpServers.value = loadedMcp
            _skills.value = loadedSkills
        }
    }

    fun allModels(): List<ModelSpec> = DefaultCatalog.models + _customModels.value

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
        val model = allModels().firstOrNull { it.id == settings.activeModelId } ?: DefaultCatalog.models.first()

        val existingId = _activeSessionId.value
        val sessionId = existingId ?: ChatSession(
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
            attachmentNames = attachments.map { it.name }
        )
        val assistantMsg = ChatMessage(
            sessionId = sessionId,
            role = MessageRole.ASSISTANT,
            content = "",
            activePhase = if (settings.webSearchEnabled) ProcessPhase.SEARCHING else ProcessPhase.THINKING,
            modelName = model.displayName,
            createdAt = System.currentTimeMillis() + 1
        )

        val historyForModel = _messages.value + userMsg
        _messages.value = historyForModel + assistantMsg
        _isGenerating.value = true

        activeJob = scope.launch {
            withContext(Dispatchers.IO) {
                db.upsertMessage(userMsg)
                val updatedSession = _sessions.value.firstOrNull { it.id == sessionId }
                    ?.copy(updatedAt = System.currentTimeMillis())
                if (updatedSession != null) db.upsertSession(updatedSession)
                _sessions.value = db.listSessions()
            }

            var currentAssistant = assistantMsg
            val startMs = SystemClock.uptimeMillis()
            var searchContext = ""

            try {
                if (settings.webSearchEnabled && cleanText.isNotBlank()) {
                    val result = webSearcher.search(cleanText)
                    searchContext = result.snippets.joinToString("\n")
                    currentAssistant = currentAssistant.copy(
                        searchTrace = result.traceSummary,
                        searchSourceCount = result.snippets.size,
                        activePhase = ProcessPhase.THINKING
                    )
                    updateMessageInList(currentAssistant)
                }

                val composedSystem = buildSystemPrompt(settings, searchContext)
                val textBuf = StringBuilder()
                val thinkBuf = StringBuilder()
                var lastFlushMs = 0L
                var thinkingStartedMs = 0L
                var thinkingDoneSec = 0

                aiClient.streamReply(
                    model = model,
                    history = historyForModel,
                    systemPrompt = composedSystem,
                    effort = settings.reasoningEffort,
                    attachments = attachments
                ) { chunk ->
                    if (chunk.thinkingDelta.isNotEmpty()) {
                        if (thinkingStartedMs == 0L) thinkingStartedMs = SystemClock.uptimeMillis()
                        thinkBuf.append(chunk.thinkingDelta)
                    }
                    if (chunk.textDelta.isNotEmpty()) {
                        if (thinkingStartedMs > 0L && thinkingDoneSec == 0) {
                            thinkingDoneSec = ((SystemClock.uptimeMillis() - thinkingStartedMs) / 1000L)
                                .toInt().coerceAtLeast(1)
                        }
                        textBuf.append(chunk.textDelta)
                    }

                    val now = SystemClock.uptimeMillis()
                    if (lastFlushMs == 0L || now - lastFlushMs >= 40L) {
                        lastFlushMs = now
                        val phase = if (textBuf.isNotEmpty()) ProcessPhase.IDLE else ProcessPhase.THINKING
                        val snap = currentAssistant.copy(
                            content = textBuf.toString(),
                            thinking = thinkBuf.toString(),
                            thinkingSeconds = thinkingDoneSec,
                            activePhase = phase
                        )
                        currentAssistant = snap
                        scope.launch { updateMessageInList(snap) }
                    }
                }

                val elapsedSec = if (thinkingDoneSec > 0) thinkingDoneSec
                else if (thinkBuf.isNotEmpty()) ((SystemClock.uptimeMillis() - startMs) / 1000L).toInt().coerceAtLeast(1)
                else 0

                val finalMsg = currentAssistant.copy(
                    content = textBuf.toString().ifBlank { "Yanıt alınamadı." },
                    thinking = thinkBuf.toString(),
                    thinkingSeconds = elapsedSec,
                    activePhase = ProcessPhase.IDLE
                )
                updateMessageInList(finalMsg)
                withContext(Dispatchers.IO) { db.upsertMessage(finalMsg) }
            } catch (_: CancellationException) {
                val stopped = currentAssistant.copy(activePhase = ProcessPhase.IDLE)
                updateMessageInList(stopped)
                withContext(Dispatchers.IO) { db.upsertMessage(stopped) }
            } catch (e: Exception) {
                val errMsg = currentAssistant.copy(
                    content = e.message ?: "Beklenmeyen bir bağlantı hatası oluştu.",
                    activePhase = ProcessPhase.IDLE,
                    isError = true
                )
                updateMessageInList(errMsg)
                withContext(Dispatchers.IO) { db.upsertMessage(errMsg) }
            } finally {
                _isGenerating.value = false
                activeJob = null
            }
        }
    }

    fun regenerateLast() {
        val list = _messages.value
        val lastUser = list.lastOrNull { it.role == MessageRole.USER } ?: return
        val trimmed = list.dropLastWhile { it.role == MessageRole.ASSISTANT }
        _messages.value = trimmed.dropLast(1)
        sendMessage(lastUser.content, emptyList())
    }

    fun addCustomModel(model: ModelSpec) {
        scope.launch {
            withContext(Dispatchers.IO) { db.upsertCustomModel(model) }
            _customModels.value = withContext(Dispatchers.IO) { db.listCustomModels() }
        }
    }

    fun deleteCustomModel(id: String) {
        scope.launch {
            withContext(Dispatchers.IO) { db.deleteCustomModel(id) }
            _customModels.value = withContext(Dispatchers.IO) { db.listCustomModels() }
        }
    }

    fun upsertMcpServer(server: McpServerConfig) {
        scope.launch {
            withContext(Dispatchers.IO) { db.upsertMcpServer(server) }
            _mcpServers.value = withContext(Dispatchers.IO) { db.listMcpServers() }
        }
    }

    fun deleteMcpServer(id: String) {
        scope.launch {
            withContext(Dispatchers.IO) { db.deleteMcpServer(id) }
            _mcpServers.value = withContext(Dispatchers.IO) { db.listMcpServers() }
        }
    }

    fun upsertSkill(skill: SkillItem) {
        scope.launch {
            withContext(Dispatchers.IO) { db.upsertSkill(skill) }
            _skills.value = withContext(Dispatchers.IO) { db.listSkills() }
        }
    }

    fun deleteSkill(id: String) {
        scope.launch {
            withContext(Dispatchers.IO) { db.deleteSkill(id) }
            _skills.value = withContext(Dispatchers.IO) { db.listSkills() }
        }
    }

    private fun updateMessageInList(updated: ChatMessage) {
        _messages.value = _messages.value.map { if (it.id == updated.id) updated else it }
    }

    private fun buildSystemPrompt(settings: AppSettings, webSnippets: String): String = buildString {
        append(settings.systemPrompt.trim())
        if (settings.mcpSkillsEnabled) {
            val activeSkills = _skills.value.filter { it.enabled }
            if (activeSkills.isNotEmpty()) {
                append("\n\nAktif Beceriler:")
                activeSkills.forEach { append("\n- ${it.name}: ${it.instruction}") }
            }
            val activeMcps = _mcpServers.value.filter { it.enabled }
            if (activeMcps.isNotEmpty()) {
                append("\n\nTanımlı MCP Sunucuları:")
                activeMcps.forEach { append("\n- ${it.name} (${it.endpointUrl})") }
            }
        }
        if (webSnippets.isNotBlank()) {
            append("\n\nGüncel Web Araması Sonuçları:\n")
            append(webSnippets)
        }
    }
}
