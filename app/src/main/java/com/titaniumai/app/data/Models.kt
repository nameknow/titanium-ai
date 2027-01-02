package com.titaniumai.app.data

import com.titaniumai.app.ai.capabilities.ReasoningCapabilities
import com.titaniumai.app.ai.capabilities.ReasoningMode
import com.titaniumai.app.ai.capabilities.defaultEffortsForMode
import com.titaniumai.app.ai.trace.TraceStep
import kotlinx.serialization.Serializable
import java.util.UUID

enum class ThemeMode(val label: String) {
    DARK("Koyu"),
    LIGHT("Açık"),
    SYSTEM("Sistem")
}

enum class ReasoningEffort(val label: String, val apiValue: String?) {
    OFF("Kapalı", null),
    LOW("Düşük", "low"),
    MEDIUM("Orta", "medium"),
    HIGH("Yüksek", "high")
}

enum class ModelCategory(val label: String) {
    CHAT("Sohbet"),
    IMAGE_GEN("Görsel"),
    AUDIO("Ses")
}

enum class ApiFormat {
    OPENAI_COMPAT,
    GEMINI,
    ANTHROPIC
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
    KIMI(
        displayName = "Kimi (Moonshot)",
        defaultBaseUrl = "https://api.moonshot.ai/v1",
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
    NVIDIA(
        displayName = "NVIDIA NIM",
        defaultBaseUrl = "https://integrate.api.nvidia.com/v1",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "nvapi-..."
    ),
    QWEN(
        displayName = "Qwen (Alibaba)",
        defaultBaseUrl = "https://dashscope-intl.aliyuncs.com/compatible-mode/v1",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "sk-..."
    ),
    ZAI(
        displayName = "Z.AI (GLM)",
        defaultBaseUrl = "https://api.z.ai/api/paas/v4",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "Z.AI API anahtarı"
    ),
    MINIMAX(
        displayName = "MiniMax",
        defaultBaseUrl = "https://api.minimax.io/v1",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "MiniMax API anahtarı"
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
    HUGGINGFACE(
        displayName = "Hugging Face",
        defaultBaseUrl = "https://router.huggingface.co/v1",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "hf_..."
    ),
    CLOUDFLARE(
        displayName = "Cloudflare Workers AI",
        defaultBaseUrl = "https://api.cloudflare.com/client/v4",
        format = ApiFormat.OPENAI_COMPAT,
        keyHint = "Cloudflare API Token"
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
        keyHint = "Bearer anahtarı"
    )
}

data class ModelSpec(
    val id: String,
    val displayName: String,
    val provider: ProviderId,
    val supportsReasoning: Boolean = false,
    val supportsVision: Boolean = true,
    val isCustom: Boolean = false,
    val badge: String = "",
    val contextWindow: Int = 128_000,
    val reasoningMode: ReasoningMode = if (supportsReasoning) ReasoningMode.OPTIONAL else ReasoningMode.NONE,
    val supportedEfforts: List<ReasoningEffort> = defaultEffortsForMode(reasoningMode),
    val category: ModelCategory = ModelCategory.CHAT
) {
    val uniqueKey: String get() = "${provider.name}:$id"

    val reasoningCapabilities: ReasoningCapabilities
        get() = ReasoningCapabilities(
            mode = reasoningMode,
            supportedEfforts = supportedEfforts,
            supportsDisable = reasoningMode != ReasoningMode.MANDATORY,
            defaultEffort = if (reasoningMode == ReasoningMode.MANDATORY) ReasoningEffort.LOW else ReasoningEffort.OFF
        )

    fun matchesKey(keyOrLegacyId: String): Boolean =
        uniqueKey == keyOrLegacyId || id == keyOrLegacyId
}

enum class MessageRole {
    USER,
    ASSISTANT
}

enum class ProcessPhase {
    IDLE,
    RESPONDING,
    THINKING,
    SEARCHING,
    SYNTHESIZING
}

enum class McpTrustMode(val label: String) {
    ASK_ALWAYS("Her zaman sor"),
    TRUSTED("Güvenilen")
}

enum class WebSearchMode(val label: String) {
    OFF("Kapalı"),
    FAST("Hızlı"),
    DEEP("Derin")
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
    val contextDroppedCount: Int = 0,
    val thinkingForcedByModel: Boolean = false,
    val cachedInputTokens: Int = 0,
    val traceSteps: List<TraceStep> = emptyList()
)

data class ChatSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val updatedAt: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false,
    val projectId: String? = null,
    val summaryText: String = "",
    val summaryCutoffCreatedAt: Long = 0L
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
    val activeModelId: String = "ANTHROPIC:claude-sonnet-5-6",
    val defaultImageModelId: String = "HUGGINGFACE:black-forest-labs/FLUX.1-schnell",
    val reasoningEffort: ReasoningEffort = ReasoningEffort.OFF,
    val webSearchEnabled: Boolean = true,
    val webSearchMode: WebSearchMode = if (webSearchEnabled) WebSearchMode.DEEP else WebSearchMode.OFF,
    val webSearchProvider: WebSearchProvider = WebSearchProvider.AUTO,
    val historyImageLimit: HistoryImageLimit = HistoryImageLimit.LAST_2,
    val mcpSkillsEnabled: Boolean = true,
    val onboardingDismissed: Boolean = false,
    val systemPrompt: String = "Sen Titanium AI adında keskin mantıklı, doğrudan ve yardımcı bir asistansın. Gereksiz dolgu cümlelerinden kaçın, temiz Markdown kullan."
) {
    val effectiveWebSearchMode: WebSearchMode
        get() = when {
            webSearchMode != WebSearchMode.OFF -> webSearchMode
            webSearchEnabled -> WebSearchMode.DEEP
            else -> WebSearchMode.OFF
        }

    fun withWebSearchMode(mode: WebSearchMode): AppSettings =
        copy(webSearchMode = mode, webSearchEnabled = mode != WebSearchMode.OFF)
}

enum class AppScreen(val title: String) {
    CHAT("Titanium AI"),
    PROJECTS("Projeler"),
    MEMORY("Hafıza"),
    MODELS("Modeller"),
    API("API"),
    MCP_SKILLS("MCP & Skills"),
    DOCS("Docs"),
    SETTINGS("Ayarlar")
}
