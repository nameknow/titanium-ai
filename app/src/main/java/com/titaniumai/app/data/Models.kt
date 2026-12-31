package com.titaniumai.app.data

import kotlinx.serialization.Serializable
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
    val keyHint: String,
    val requiresApiKey: Boolean = true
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
    ANTHROPIC(
        displayName = "Anthropic",
        defaultBaseUrl = "https://api.anthropic.com/v1",
        format = ApiFormat.ANTHROPIC,
        keyHint = "sk-ant-..."
    ),
    OPENAI(
        displayName = "OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "sk-..."
    ),
    DEEPSEEK(
        displayName = "DeepSeek",
        defaultBaseUrl = "https://api.deepseek.com",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "sk-..."
    ),
    XAI(
        displayName = "xAI (Grok)",
        defaultBaseUrl = "https://api.grok.com/v1",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "xai-..."
    ),
    GROQ(
        displayName = "Groq",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "gsk_..."
    ),
    MISTRAL(
        displayName = "Mistral",
        defaultBaseUrl = "https://api.mistral.ai/v1",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "Mistral API anahtarı"
    ),
    PERPLEXITY(
        displayName = "Perplexity",
        defaultBaseUrl = "https://api.perplexity.ai/orchestrator/v1",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "pplx-..."
    ),
    TOGETHER(
        displayName = "Together AI",
        defaultBaseUrl = "https://api.together.ai/v1",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "Together API anahtarı"
    ),
    FIREWORKS(
        displayName = "Fireworks AI",
        defaultBaseUrl = "https://api.fireworks.ai/inference/v1",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "fw_..."
    ),
    OLLAMA(
        displayName = "Ollama (Yerel)",
        defaultBaseUrl = "",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "İsteğe bağlı (yerel)",
        requiresApiKey = false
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
    val isCustom: Boolean = false,
    val badge: String = "",
    val contextWindow: Int = 128_000
) {
    val uniqueKey: String get() = "${provider.name}:$id"

    fun matchesKey(keyOrLegacyId: String): Boolean =
        uniqueKey == keyOrLegacyId || id == keyOrLegacyId
}

enum class MessageRole {
    USER,
    ASSISTANT
}

enum class ProcessPhase {
    IDLE,
    THINKING,
    SEARCHING
}

enum class McpTrustMode(val label: String) {
    ASK_ALWAYS("Her zaman sor"),
    TRUSTED("Güvenilen")
}

enum class WebSearchProvider(val label: String) {
    AUTO("Otomatik"),
    BRAVE("Brave"),
    TAVILY("Tavily"),
    DUCKDUCKGO("DuckDuckGo")
}

enum class HistoryImageLimit(val label: String, val maxImages: Int?) {
    LAST_1("Son 1", 1),
    LAST_2("Son 2", 2),
    LAST_3("Son 3", 3),
    ALL("Tümü", null)
}

data class AttachmentItem(
    val name: String,
    val mimeType: String,
    val base64Data: String? = null,
    val textContent: String? = null,
    val filePath: String? = null,
    val wasTruncated: Boolean = false
) {
    val isImage: Boolean get() = mimeType.startsWith("image/", ignoreCase = true)

    fun toStored(): StoredAttachment? = filePath?.takeIf { it.isNotBlank() }?.let {
        StoredAttachment(name = name, mimeType = mimeType, filePath = it)
    }
}

@Serializable
data class StoredAttachment(
    val name: String,
    val mimeType: String,
    val filePath: String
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
    val attachments: List<StoredAttachment> = emptyList(),
    val modelName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val isError: Boolean = false,
    val isInterrupted: Boolean = false,
    val isTruncated: Boolean = false,
    val errorMessage: String = "",
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val contextOptimized: Boolean = false,
    val contextDroppedCount: Int = 0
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
    val enabled: Boolean = true,
    val discoveredToolCount: Int = 0,
    val trustMode: McpTrustMode = McpTrustMode.ASK_ALWAYS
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
    val activeModelId: String = "OPENROUTER:anthropic/claude-sonnet-5.6",
    val reasoningEffort: ReasoningEffort = ReasoningEffort.MEDIUM,
    val webSearchEnabled: Boolean = false,
    val webSearchProvider: WebSearchProvider = WebSearchProvider.AUTO,
    val historyImageLimit: HistoryImageLimit = HistoryImageLimit.LAST_2,
    val mcpSkillsEnabled: Boolean = true,
    val onboardingDismissed: Boolean = false,
    val systemPrompt: String = "Sen Titanium AI adında keskin mantıklı, doğrudan ve yardımcı bir asistansın. Gereksiz dolgu cümlelerinden kaçın, temiz Markdown kullan."
)

enum class AppScreen(val title: String) {
    CHAT("Titanium AI"),
    MODELS("Modeller"),
    API("API"),
    MCP_SKILLS("MCP & Skills"),
    DOCS("Docs"),
    SETTINGS("Ayarlar")
}

object DefaultCatalog {
    val models: List<ModelSpec> = listOf(
        // OpenRouter — Aralık 2026 Amiral Gemisi, Dengeli, F/P ve Ücretsiz
        ModelSpec("anthropic/claude-opus-5.6", "Claude Opus 5.6", ProviderId.OPENROUTER, true, true, badge = "Amiral", contextWindow = 200_000),
        ModelSpec("anthropic/claude-sonnet-5.6", "Claude Sonnet 5.6", ProviderId.OPENROUTER, true, true, badge = "Dengeli", contextWindow = 200_000),
        ModelSpec("anthropic/claude-haiku-5.5", "Claude Haiku 5.5", ProviderId.OPENROUTER, true, true, badge = "Hızlı F/P", contextWindow = 200_000),
        ModelSpec("google/gemini-4-neon", "Gemini 4 Neon", ProviderId.OPENROUTER, true, true, badge = "Amiral", contextWindow = 1_000_000),
        ModelSpec("google/gemini-helium", "Gemini Helium", ProviderId.OPENROUTER, true, true, badge = "1M", contextWindow = 1_000_000),
        ModelSpec("google/gemini-3.8-flash", "Gemini 3.8 Flash", ProviderId.OPENROUTER, true, true, badge = "F/P", contextWindow = 1_000_000),
        ModelSpec("openai/gpt-6.3-astra", "GPT-6.3 Astra", ProviderId.OPENROUTER, true, true, badge = "Amiral", contextWindow = 256_000),
        ModelSpec("openai/gpt-6.2-sol", "GPT-6.2 Sol", ProviderId.OPENROUTER, true, true, badge = "Kod", contextWindow = 256_000),
        ModelSpec("openai/gpt-6.1-terra", "GPT-6.1 Terra", ProviderId.OPENROUTER, true, true, badge = "F/P", contextWindow = 128_000),
        ModelSpec("deepseek/deepseek-v4.1-flash", "DeepSeek V4.1 Flash", ProviderId.OPENROUTER, true, true, badge = "En İyi F/P", contextWindow = 128_000),
        ModelSpec("x-ai/grok-4.7", "Grok 4.7", ProviderId.OPENROUTER, true, true, badge = "Amiral", contextWindow = 256_000),
        ModelSpec("mistralai/mistral-5-flash", "Mistral 5 Flash", ProviderId.OPENROUTER, true, true, badge = "F/P", contextWindow = 128_000),
        ModelSpec("moonshotai/kimi-k3.2-flash", "Kimi K3.2 Flash", ProviderId.OPENROUTER, true, true, badge = "1M", contextWindow = 1_000_000),
        ModelSpec("z-ai/glm-5.4", "GLM 5.4", ProviderId.OPENROUTER, true, true, badge = "F/P", contextWindow = 128_000),
        ModelSpec("qwen/qwen4-max", "Qwen4 Max", ProviderId.OPENROUTER, true, true, badge = "Amiral", contextWindow = 256_000),
        ModelSpec("minimax/minimax-m4", "MiniMax M4", ProviderId.OPENROUTER, true, true, badge = "1M", contextWindow = 1_000_000),
        ModelSpec("openai/gpt-oss-120b", "GPT-OSS 120B", ProviderId.OPENROUTER, true, false, badge = "Çok Hızlı", contextWindow = 128_000),
        ModelSpec("nvidia/nemotron-3.5-super-vl:free", "Nemotron 3.5 Super VL", ProviderId.OPENROUTER, true, true, badge = "Ücretsiz", contextWindow = 128_000),
        ModelSpec("z-ai/glm-5.3:free", "GLM 5.3", ProviderId.OPENROUTER, true, false, badge = "Ücretsiz", contextWindow = 128_000),

        // Google Gemini (Direct)
        ModelSpec("gemini-4-neon", "Gemini 4 Neon", ProviderId.GEMINI, true, true, badge = "Amiral", contextWindow = 1_000_000),
        ModelSpec("gemini-4-carbon", "Gemini 4 Carbon", ProviderId.GEMINI, true, true, badge = "Amiral", contextWindow = 1_000_000),
        ModelSpec("gemini-helium", "Gemini Helium", ProviderId.GEMINI, true, true, badge = "1M", contextWindow = 1_000_000),
        ModelSpec("gemini-3.8-flash", "Gemini 3.8 Flash", ProviderId.GEMINI, true, true, badge = "F/P", contextWindow = 1_000_000),
        ModelSpec("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite", ProviderId.GEMINI, false, true, badge = "Ultra F/P", contextWindow = 1_000_000),

        // Anthropic (Direct)
        ModelSpec("claude-fable-5-2", "Claude Fable 5.2", ProviderId.ANTHROPIC, true, true, badge = "Derin", contextWindow = 200_000),
        ModelSpec("claude-opus-5-6", "Claude Opus 5.6", ProviderId.ANTHROPIC, true, true, badge = "Amiral", contextWindow = 200_000),
        ModelSpec("claude-sonnet-5-6", "Claude Sonnet 5.6", ProviderId.ANTHROPIC, true, true, badge = "Dengeli", contextWindow = 200_000),
        ModelSpec("claude-haiku-5-5", "Claude Haiku 5.5", ProviderId.ANTHROPIC, true, true, badge = "Hızlı F/P", contextWindow = 200_000),

        // OpenAI (Direct)
        ModelSpec("gpt-6.3-astra", "GPT-6.3 Astra", ProviderId.OPENAI, true, true, badge = "Amiral", contextWindow = 256_000),
        ModelSpec("gpt-6.2-sol", "GPT-6.2 Sol", ProviderId.OPENAI, true, true, badge = "Kod", contextWindow = 256_000),
        ModelSpec("gpt-6.1-terra", "GPT-6.1 Terra", ProviderId.OPENAI, true, true, badge = "F/P", contextWindow = 128_000),

        // DeepSeek (Direct)
        ModelSpec("deepseek-flash", "DeepSeek V4.1 Flash", ProviderId.DEEPSEEK, true, true, badge = "En İyi F/P", contextWindow = 128_000),
        ModelSpec("deepseek-v4-pro", "DeepSeek V4 Pro", ProviderId.DEEPSEEK, true, true, badge = "Amiral", contextWindow = 128_000),

        // xAI (Direct)
        ModelSpec("grok-4.7", "Grok 4.7", ProviderId.XAI, true, true, badge = "Amiral", contextWindow = 256_000),

        // Groq / Mistral / Ollama
        ModelSpec("openai/gpt-oss-120b", "GPT-OSS 120B (Groq)", ProviderId.GROQ, true, false, badge = "Hızlı", contextWindow = 128_000),
        ModelSpec("mistral-5-flash", "Mistral 5 Flash", ProviderId.MISTRAL, true, true, badge = "F/P", contextWindow = 128_000),
        ModelSpec("qwen3.8:27b", "Qwen 3.8 27B (Yerel)", ProviderId.OLLAMA, true, false, badge = "Yerel", contextWindow = 64_000)
    )

    fun defaultModelForProvider(provider: ProviderId): ModelSpec =
        models.firstOrNull { it.provider == provider } ?: models.first()

    fun resolveModel(available: List<ModelSpec>, storedKey: String): ModelSpec {
        val exact = available.firstOrNull { it.uniqueKey == storedKey }
        if (exact != null) return exact
        val legacy = available.firstOrNull { it.id == storedKey }
        return legacy ?: available.firstOrNull() ?: models.first()
    }
}
