package com.titaniumai.app.data

import kotlinx.coroutines.flow.StateFlow

sealed interface SecretReadStatus {
    data object Missing : SecretReadStatus
    data class Ok(val value: String) : SecretReadStatus
    data class DecryptFailed(val reason: String) : SecretReadStatus
}

interface ChatStore {
    fun listSessions(): List<ChatSession>
    fun searchSessionIdsByContent(rawQuery: String): Set<String>
    fun upsertSession(session: ChatSession)
    fun deleteSession(sessionId: String)
    fun clearAllChats()
    fun listMessages(sessionId: String): List<ChatMessage>
    fun upsertMessage(msg: ChatMessage)
    fun deleteMessage(messageId: String)
    fun deleteMessagesFrom(sessionId: String, fromCreatedAt: Long)
    fun saveTurnStart(session: ChatSession?, userMessage: ChatMessage)
    fun replaceMessagesFrom(
        sessionId: String,
        fromCreatedAt: Long,
        newUserMessage: ChatMessage,
        updatedSession: ChatSession?
    )
    fun allReferencedAttachmentPaths(): Set<String> = emptySet()
    fun listMcpServers(): List<McpServerConfig>
    fun upsertMcpServer(server: McpServerConfig)
    fun deleteMcpServer(id: String)
    fun listSkills(): List<SkillItem>
    fun upsertSkill(skill: SkillItem)
    fun deleteSkill(id: String)
    fun listCustomModels(): List<ModelSpec>
    fun upsertCustomModel(model: ModelSpec)
    fun deleteCustomModel(provider: ProviderId, modelId: String)
}

interface SecretStore {
    fun getApiKey(provider: ProviderId): String
    fun readApiKeyStatus(provider: ProviderId): SecretReadStatus {
        val key = getApiKey(provider)
        return if (key.isBlank()) SecretReadStatus.Missing else SecretReadStatus.Ok(key)
    }
    fun getApiKeyPool(provider: ProviderId): List<ApiKeyEntry> {
        val single = getApiKey(provider).trim()
        return if (single.isBlank()) emptyList() else listOf(ApiKeyEntry("legacy_${provider.name}", "Birincil", single))
    }
    fun getModelApiBinding(modelUniqueKey: String): ModelApiBinding? = null
    fun getCloudflareAccountId(): String = ""
    fun getBaseUrl(provider: ProviderId): String
    fun getGitHubToken(): String
    fun getBraveApiKey(): String = ""
    fun getTavilyApiKey(): String = ""
    fun getMcpToken(serverId: String): String
    fun hasMcpToken(serverId: String): Boolean
    fun saveMcpToken(serverId: String, token: String)
    fun deleteMcpToken(serverId: String)
}

interface SettingsRepository {
    val settings: StateFlow<AppSettings>
    fun update(transform: (AppSettings) -> AppSettings)
}
