package com.titaniumai.app.data

import java.util.UUID

enum class ThemeMode(val label: String) {
    SYSTEM("Sistem"),
    DARK("Koyu"),
    LIGHT("Açık")
}

enum class ReasoningEffort(val label: String, val apiValue: String?) {
    OFF("Kapalı", null),
    LOW("Düşük", "low"),
    MEDIUM("Orta", "medium"),
    HIGH("Yüksek", "high")
}

enum class ApiFormat(val label: String) {
    OPENAI_COMPAT("OpenAI Uyumlu"),
    GEMINI("Google Gemini"),
    ANTHROPIC("Anthropic Claude")
}

enum class ProviderId(
    val displayName: String,
    val defaultBaseUrl: String,
    val format: ApiFormat,
    val keyHint: String
) {
    OPENROUTER(
        displayName = "OpenRouter",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "sk-or-v1-..."
    ),
    GEMINI(
        displayName = "Google Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        format = ApiFormat.GEMINI,
        keyHint = "AIza..."
    ),
    OPENAI(
        displayName = "OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "sk-..."
    ),
    ANTHROPIC(
        displayName = "Anthropic",
        defaultBaseUrl = "https://api.anthropic.com/v1",
        format = ApiFormat.ANTHROPIC,
        keyHint = "sk-ant-..."
    ),
    DEEPSEEK(
        displayName = "DeepSeek",
        defaultBaseUrl = "https://api.deepseek.com/v1",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "sk-..."
    ),
    GROQ(
        displayName = "Groq",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "gsk_..."
    ),
    CUSTOM(
        displayName = "Özel Sağlayıcı",
        defaultBaseUrl = "https://api.openai.com/v1",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "API anahtarı"
    )
}

data class ModelSpec(
    val id: String,
    val displayName: String,
    val provider: ProviderId,
    val supportsReasoning: Boolean = true,
    val supportsVision: Boolean = true,
    val isCustom: Boolean = false
)

enum class MessageRole {
    USER,
    ASSISTANT
}

enum class ProcessPhase {
    IDLE,
    THINKING,
    SEARCHING
}

data class AttachmentItem(
    val name: String,
    val mimeType: String,
    val base64Data: String? = null,
    val textContent: String? = null
)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val sessionId: String,
    val role: MessageRole,
    val content: String,
    val thinking: String = "",
    val searchTrace: String = "",
    val thinkingSeconds: Int = 0,
    val searchSourceCount: Int = 0,
    val activePhase: ProcessPhase = ProcessPhase.IDLE,
    val attachmentNames: List<String> = emptyList(),
    val modelName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val isError: Boolean = false
)

data class ChatSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Yeni Sohbet",
    val updatedAt: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false
)

data class McpServerConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val endpointUrl: String,
    val enabled: Boolean = true
)

data class SkillItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val instruction: String,
    val enabled: Boolean = true
)

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val serifHeadingsInLight: Boolean = true,
    val activeModelId: String = "google/gemini-2.5-pro",
    val reasoningEffort: ReasoningEffort = ReasoningEffort.MEDIUM,
    val webSearchEnabled: Boolean = false,
    val mcpSkillsEnabled: Boolean = true,
    val systemPrompt: String = "Sen Titanium AI adında net, doğrudan ve yardımcı bir asistansın. Gereksiz dolgu cümlelerinden kaçın, temiz Markdown kullan."
)

enum class AppScreen(val title: String) {
    CHAT("Titanium AI"),
    MODELS("Modeller"),
    API("API"),
    MCP_SKILLS("MCP & Skills"),
    SETTINGS("Ayarlar")
}

object DefaultCatalog {
    val models: List<ModelSpec> = listOf(
        ModelSpec("google/gemini-2.5-pro", "Gemini 2.5 Pro", ProviderId.OPENROUTER, true, true),
        ModelSpec("anthropic/claude-sonnet-4", "Claude Sonnet 4", ProviderId.OPENROUTER, true, true),
        ModelSpec("openai/gpt-4.1", "GPT-4.1", ProviderId.OPENROUTER, false, true),
        ModelSpec("deepseek/deepseek-r1", "DeepSeek R1", ProviderId.OPENROUTER, true, false),
        ModelSpec("gemini-2.5-pro", "Gemini 2.5 Pro (Direct)", ProviderId.GEMINI, true, true),
        ModelSpec("gemini-2.5-flash", "Gemini 2.5 Flash", ProviderId.GEMINI, true, true),
        ModelSpec("claude-sonnet-4-20250514", "Claude Sonnet 4 (Direct)", ProviderId.ANTHROPIC, true, true),
        ModelSpec("gpt-4.1", "GPT-4.1 (Direct)", ProviderId.OPENAI, false, true),
        ModelSpec("o4-mini", "o4-mini", ProviderId.OPENAI, true, true),
        ModelSpec("deepseek-reasoner", "DeepSeek Reasoner", ProviderId.DEEPSEEK, true, false),
        ModelSpec("llama-3.3-70b-versatile", "Llama 3.3 70B", ProviderId.GROQ, false, false)
    )
}
