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
    val supportedEfforts: List<ReasoningEffort> = defaultEffortsForMode(reasoningMode)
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
    val activeModelId: String = "ANTHROPIC:claude-sonnet-5-6",
    val reasoningEffort: ReasoningEffort = ReasoningEffort.OFF,
    val webSearchEnabled: Boolean = false,
    val webSearchMode: WebSearchMode = if (webSearchEnabled) WebSearchMode.FAST else WebSearchMode.OFF,
    val webSearchProvider: WebSearchProvider = WebSearchProvider.AUTO,
    val historyImageLimit: HistoryImageLimit = HistoryImageLimit.LAST_2,
    val mcpSkillsEnabled: Boolean = true,
    val onboardingDismissed: Boolean = false,
    val systemPrompt: String = "Sen Titanium AI adında keskin mantıklı, doğrudan ve yardımcı bir asistansın. Gereksiz dolgu cümlelerinden kaçın, temiz Markdown kullan."
) {
    val effectiveWebSearchMode: WebSearchMode
        get() = when {
            webSearchMode != WebSearchMode.OFF -> webSearchMode
            webSearchEnabled -> WebSearchMode.FAST
            else -> WebSearchMode.OFF
        }

    fun withWebSearchMode(mode: WebSearchMode): AppSettings =
        copy(webSearchMode = mode, webSearchEnabled = mode != WebSearchMode.OFF)
}

enum class AppScreen(val title: String) {
    CHAT("Titanium AI"),
    MODELS("Modeller"),
    COUNCIL("Modeller Konseyi"),
    API("API"),
    MCP_SKILLS("MCP & Skills"),
    DOCS("Docs"),
    SETTINGS("Ayarlar")
}

object DefaultCatalog {
    val models: List<ModelSpec> = listOf(
        // OpenRouter — Yalnızca doğrudan sağlayıcısı olmayan, açık ağırlıklı ve ücretsiz modeller
        ModelSpec("moonshotai/kimi-k3.2-flash", "Kimi K3.2 Flash", ProviderId.OPENROUTER, true, true, badge = "1M", contextWindow = 1_000_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("z-ai/glm-5.4", "GLM 5.4", ProviderId.OPENROUTER, true, true, badge = "F/P", contextWindow = 128_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("qwen/qwen4-max", "Qwen4 Max", ProviderId.OPENROUTER, true, true, badge = "Amiral", contextWindow = 256_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("minimax/minimax-m4", "MiniMax M4", ProviderId.OPENROUTER, true, true, badge = "1M", contextWindow = 1_000_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("meta-llama/llama-4-maverick", "Llama 4 Maverick", ProviderId.OPENROUTER, false, true, badge = "Açık", contextWindow = 1_000_000, reasoningMode = ReasoningMode.NONE),
        ModelSpec("nvidia/nemotron-3.5-super-vl:free", "Nemotron 3.5 Super VL", ProviderId.OPENROUTER, true, true, badge = "Ücretsiz", contextWindow = 128_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("z-ai/glm-5.3:free", "GLM 5.3", ProviderId.OPENROUTER, true, false, badge = "Ücretsiz", contextWindow = 128_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("qwen/qwen3-coder:free", "Qwen3 Coder", ProviderId.OPENROUTER, true, false, badge = "Ücretsiz", contextWindow = 256_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("meta-llama/llama-4-scout:free", "Llama 4 Scout", ProviderId.OPENROUTER, false, true, badge = "Ücretsiz", contextWindow = 512_000, reasoningMode = ReasoningMode.NONE),
        ModelSpec("stepfun/step-3.5-flash:free", "Step 3.5 Flash", ProviderId.OPENROUTER, true, false, badge = "Ücretsiz", contextWindow = 128_000, reasoningMode = ReasoningMode.OPTIONAL),

        // Google Gemini (Direct)
        ModelSpec("gemini-4-neon", "Gemini 4 Neon", ProviderId.GEMINI, true, true, badge = "Amiral", contextWindow = 1_000_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("gemini-4-carbon", "Gemini 4 Carbon", ProviderId.GEMINI, true, true, badge = "Amiral", contextWindow = 1_000_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("gemini-helium", "Gemini Helium", ProviderId.GEMINI, true, true, badge = "1M", contextWindow = 1_000_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("gemini-3.8-flash", "Gemini 3.8 Flash", ProviderId.GEMINI, true, true, badge = "F/P", contextWindow = 1_000_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite", ProviderId.GEMINI, false, true, badge = "Ultra F/P", contextWindow = 1_000_000, reasoningMode = ReasoningMode.NONE),

        // Anthropic (Direct)
        ModelSpec("claude-fable-5-2", "Claude Fable 5.2", ProviderId.ANTHROPIC, true, true, badge = "Derin", contextWindow = 200_000, reasoningMode = ReasoningMode.ADAPTIVE),
        ModelSpec("claude-opus-5-6", "Claude Opus 5.6", ProviderId.ANTHROPIC, true, true, badge = "Amiral", contextWindow = 200_000, reasoningMode = ReasoningMode.ADAPTIVE),
        ModelSpec("claude-sonnet-5-6", "Claude Sonnet 5.6", ProviderId.ANTHROPIC, true, true, badge = "Dengeli", contextWindow = 200_000, reasoningMode = ReasoningMode.ADAPTIVE),
        ModelSpec("claude-haiku-5-5", "Claude Haiku 5.5", ProviderId.ANTHROPIC, true, true, badge = "Hızlı F/P", contextWindow = 200_000, reasoningMode = ReasoningMode.ADAPTIVE),

        // OpenAI (Direct)
        ModelSpec("gpt-6.3-astra", "GPT-6.3 Astra", ProviderId.OPENAI, true, true, badge = "Amiral", contextWindow = 256_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("gpt-6.2-sol", "GPT-6.2 Sol", ProviderId.OPENAI, true, true, badge = "Kod", contextWindow = 256_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("gpt-6.1-terra", "GPT-6.1 Terra", ProviderId.OPENAI, true, true, badge = "F/P", contextWindow = 256_000, reasoningMode = ReasoningMode.OPTIONAL),

        // DeepSeek (Direct)
        ModelSpec("deepseek-flash", "DeepSeek V4.1 Flash", ProviderId.DEEPSEEK, true, true, badge = "En İyi F/P", contextWindow = 128_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("deepseek-v4-pro", "DeepSeek V4 Pro", ProviderId.DEEPSEEK, true, true, badge = "Amiral", contextWindow = 128_000, reasoningMode = ReasoningMode.OPTIONAL),

        // xAI (Direct)
        ModelSpec("grok-4.7", "Grok 4.7", ProviderId.XAI, true, true, badge = "Amiral", contextWindow = 256_000, reasoningMode = ReasoningMode.OPTIONAL),

        // Groq / Mistral / Ollama
        ModelSpec("openai/gpt-oss-120b", "GPT-OSS 120B (Groq)", ProviderId.GROQ, true, false, badge = "Hızlı", contextWindow = 131_072, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("mistral-5-flash", "Mistral 5 Flash", ProviderId.MISTRAL, true, true, badge = "F/P", contextWindow = 128_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("qwen3.8:27b", "Qwen 3.8 27B (Yerel)", ProviderId.OLLAMA, true, false, badge = "Yerel", contextWindow = 64_000, reasoningMode = ReasoningMode.OPTIONAL)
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
