package com.titaniumai.app.data

import kotlinx.coroutines.flow.StateFlow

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
    fun getBaseUrl(provider: ProviderId): String
    fun getGitHubToken(): String
    fun getMcpToken(serverId: String): String
    fun hasMcpToken(serverId: String): Boolean
    fun saveMcpToken(serverId: String, token: String)
    fun deleteMcpToken(serverId: String)
}

interface SettingsRepository {
    val settings: StateFlow<AppSettings>
    fun update(transform: (AppSettings) -> AppSettings)
}
