package com.titaniumai.app.ai

import com.titaniumai.app.ai.capabilities.CapabilityFallback
import com.titaniumai.app.ai.capabilities.CapabilityFallbackCache
import com.titaniumai.app.ai.capabilities.ReasoningFallbackOverride
import com.titaniumai.app.ai.capabilities.StreamOptionsFallbackOverride
import com.titaniumai.app.data.ApiFormat
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.ReasoningEffort
import com.titaniumai.app.data.SecretReadStatus
import com.titaniumai.app.data.SecretStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class StreamOptions(
    val dynamicTurnContext: String = "",
    val sessionId: String? = null,
    val reasoningOverride: ReasoningFallbackOverride? = null,
    val onFallbackNotice: (String) -> Unit = {}
)

interface AiGateway {
    suspend fun streamReply(
        model: ModelSpec,
        history: List<ChatMessage>,
        systemPrompt: String,
        effort: ReasoningEffort,
        attachmentsByMessageId: Map<String, List<AttachmentItem>>,
        tools: List<ToolDefinition> = emptyList(),
        toolTurns: List<ToolTurnRecord> = emptyList(),
        onChunk: (StreamChunk) -> Unit
    ): ProtocolStreamResult

    suspend fun streamReply(
        model: ModelSpec,
        history: List<ChatMessage>,
        systemPrompt: String,
        effort: ReasoningEffort,
        attachmentsByMessageId: Map<String, List<AttachmentItem>>,
        tools: List<ToolDefinition>,
        toolTurns: List<ToolTurnRecord>,
        options: StreamOptions,
        onChunk: (StreamChunk) -> Unit
    ): ProtocolStreamResult = streamReply(
        model = model,
        history = history,
        systemPrompt = systemPrompt,
        effort = effort,
        attachmentsByMessageId = attachmentsByMessageId,
        tools = tools,
        toolTurns = toolTurns,
        onChunk = onChunk
    )

    suspend fun fetchAvailableModels(provider: ProviderId): List<ModelSpec>
}

class AiClient(
    private val vault: SecretStore,
    private val openAiProtocol: ChatProtocol = OpenAiProtocol(),
    private val geminiProtocol: ChatProtocol = GeminiProtocol(),
    private val anthropicProtocol: ChatProtocol = AnthropicProtocol(),
    private val fallbackCache: CapabilityFallbackCache = CapabilityFallbackCache()
) : AiGateway {

    override suspend fun streamReply(
        model: ModelSpec,
        history: List<ChatMessage>,
        systemPrompt: String,
        effort: ReasoningEffort,
        attachmentsByMessageId: Map<String, List<AttachmentItem>>,
        tools: List<ToolDefinition>,
        toolTurns: List<ToolTurnRecord>,
        onChunk: (StreamChunk) -> Unit
    ): ProtocolStreamResult = streamReply(
        model = model,
        history = history,
        systemPrompt = systemPrompt,
        effort = effort,
        attachmentsByMessageId = attachmentsByMessageId,
        tools = tools,
        toolTurns = toolTurns,
        options = StreamOptions(),
        onChunk = onChunk
    )

    override suspend fun streamReply(
        model: ModelSpec,
        history: List<ChatMessage>,
        systemPrompt: String,
        effort: ReasoningEffort,
        attachmentsByMessageId: Map<String, List<AttachmentItem>>,
        tools: List<ToolDefinition>,
        toolTurns: List<ToolTurnRecord>,
        options: StreamOptions,
        onChunk: (StreamChunk) -> Unit
    ): ProtocolStreamResult = withContext(Dispatchers.IO) {
        val keyStatus = vault.readApiKeyStatus(model.provider)
        val apiKey = when (keyStatus) {
            is SecretReadStatus.DecryptFailed -> throw AiError.ConfigurationError(
                "${model.provider.displayName} API anahtarı Keystore ile çözülemedi. Sol menüden API sayfasına gidip anahtarınızı yeniden girin."
            )
            is SecretReadStatus.Ok -> keyStatus.value
            SecretReadStatus.Missing -> ""
        }
        if (model.provider.requiresApiKey && apiKey.isBlank()) {
            throw AiError.ConfigurationError(
                "${model.provider.displayName} için API anahtarı bulunamadı. Sol menüden API sayfasına gidip anahtarınızı ekleyin."
            )
        }
        val baseUrl = vault.getBaseUrl(model.provider).trimEnd('/')
        if (baseUrl.isBlank()) {
            throw AiError.ConfigurationError(
                "${model.provider.displayName} için Base URL ayarlanmamış. API ekranından sunucu adresini girin."
            )
        }

        val protocol = when (model.provider.format) {
            ApiFormat.OPENAI_COMPAT -> openAiProtocol
            ApiFormat.GEMINI -> geminiProtocol
            ApiFormat.ANTHROPIC -> anthropicProtocol
        }

        var streamOptionsOverride = fallbackCache.streamOptionsOverride(model.uniqueKey)
        var cacheOverride = fallbackCache.cacheOverride(model.uniqueKey)
        var reasoningOverride = options.reasoningOverride ?: fallbackCache.reasoningOverride(model.uniqueKey)
        var streamOptionsRetries = 0
        var cacheRetries = 0
        var reasoningRetries = 0
        var emittedAnyText = false

        while (true) {
            val request = ProtocolRequest(
                baseUrl = baseUrl,
                apiKey = apiKey,
                model = model,
                history = history,
                systemPrompt = systemPrompt,
                effort = effort,
                attachmentsByMessageId = attachmentsByMessageId,
                tools = tools,
                toolTurns = toolTurns,
                reasoningFallback = reasoningOverride,
                cacheFallback = cacheOverride,
                streamOptionsFallback = streamOptionsOverride,
                dynamicTurnContext = options.dynamicTurnContext,
                sessionId = options.sessionId
            )
            try {
                return@withContext AiError.withRetry(
                    maxRetries = 2,
                    canRetry = { !emittedAnyText }
                ) {
                    protocol.stream(request) { chunk ->
                        if (chunk.textDelta.isNotEmpty()) {
                            emittedAnyText = true
                        }
                        onChunk(chunk)
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (err: AiError) {
                if (emittedAnyText) throw err
                if (CapabilityFallback.isStreamOptionsParamError(err) && streamOptionsRetries < 1) {
                    val nextStreamOpts = CapabilityFallback.nextStreamOptionsFallback(streamOptionsOverride) ?: throw err
                    streamOptionsOverride = nextStreamOpts
                    fallbackCache.setStreamOptionsOverride(model.uniqueKey, nextStreamOpts)
                    streamOptionsRetries++
                    continue
                }
                if (CapabilityFallback.isCacheParamError(err) && cacheRetries < 1) {
                    val nextCache = CapabilityFallback.nextCacheFallback(err, cacheOverride) ?: throw err
                    cacheOverride = nextCache
                    fallbackCache.setCacheOverride(model.uniqueKey, nextCache)
                    cacheRetries++
                    continue
                }
                if (CapabilityFallback.isReasoningParamError(err) && reasoningRetries < 2) {
                    val nextReasoning = CapabilityFallback.nextReasoningFallback(model, reasoningOverride) ?: throw err
                    reasoningOverride = nextReasoning
                    if (options.reasoningOverride == null) {
                        fallbackCache.setReasoningOverride(model.uniqueKey, nextReasoning)
                    }
                    if (effort == ReasoningEffort.OFF && nextReasoning == ReasoningFallbackOverride.DROP_REASONING && options.reasoningOverride == null) {
                        options.onFallbackNotice("${model.displayName} düşünme kapatma parametresini desteklemiyor; varsayılan ayar ile devam edildi.")
                    }
                    reasoningRetries++
                    continue
                }
                throw err
            }
        }
        @Suppress("UNREACHABLE_CODE")
        error("Unreachable")
    }

    override suspend fun fetchAvailableModels(provider: ProviderId): List<ModelSpec> =
        ModelDiscoveryClient.fetchAvailableModels(vault, provider)
}
