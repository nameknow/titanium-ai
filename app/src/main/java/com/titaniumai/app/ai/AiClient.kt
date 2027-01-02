package com.titaniumai.app.ai

import com.titaniumai.app.ai.capabilities.CapabilityFallback
import com.titaniumai.app.ai.capabilities.CapabilityFallbackCache
import com.titaniumai.app.ai.capabilities.ReasoningFallbackOverride
import com.titaniumai.app.data.ApiFormat
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.KeyRotationPool
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.ReasoningEffort
import com.titaniumai.app.data.ResolvedEndpoint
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
        model = model, history = history, systemPrompt = systemPrompt, effort = effort,
        attachmentsByMessageId = attachmentsByMessageId, tools = tools, toolTurns = toolTurns, onChunk = onChunk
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
        model, history, systemPrompt, effort, attachmentsByMessageId, tools, toolTurns, StreamOptions(), onChunk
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
        val candidates = KeyRotationPool.resolveCandidates(vault, model, sessionId = options.sessionId)
        if (candidates.isEmpty()) {
            val status = vault.readApiKeyStatus(model.provider)
            if (status is SecretReadStatus.DecryptFailed) {
                throw AiError.ConfigurationError(
                    "${model.provider.displayName} API anahtarı Keystore ile çözülemedi. Sol menüden API sayfasına gidip anahtarınızı yeniden girin."
                )
            }
            throw AiError.ConfigurationError(
                "${model.provider.displayName} için API anahtarı bulunamadı. Sol menüden API sayfasına gidip anahtarınızı ekleyin."
            )
        }

        var lastError: AiError? = null
        for ((idx, endpoint) in candidates.withIndex()) {
            if (endpoint.baseUrl.isBlank()) {
                throw AiError.ConfigurationError(
                    "${model.provider.displayName} için Base URL ayarlanmamış. API ekranından sunucu adresini girin."
                )
            }
            var emittedAnyOutput = false
            try {
                val res = executeWithEndpoint(
                    endpoint = endpoint, model = model, history = history, systemPrompt = systemPrompt,
                    effort = effort, attachmentsByMessageId = attachmentsByMessageId, tools = tools,
                    toolTurns = toolTurns, options = options, allowRetries = candidates.size == 1,
                    onOutputEmitted = { emittedAnyOutput = true }, onChunk = onChunk
                )
                KeyRotationPool.markKeySuccess(endpoint.poolKeyId)
                return@withContext res
            } catch (c: CancellationException) {
                throw c
            } catch (err: AiError) {
                lastError = err
                val hasNext = idx + 1 < candidates.size
                if (!emittedAnyOutput && hasNext && KeyRotationPool.isFailoverError(err)) {
                    KeyRotationPool.markKeyFailed(endpoint.poolKeyId, err)
                    val nextLabel = candidates[idx + 1].label
                    options.onFallbackNotice("${model.provider.displayName}: ${endpoint.label} kotası/hatası nedeniyle '$nextLabel' anahtarına geçildi.")
                    continue
                }
                if (KeyRotationPool.isFailoverError(err)) {
                    KeyRotationPool.markKeyFailed(endpoint.poolKeyId, err)
                }
                throw err
            }
        }
        throw (lastError ?: AiError.ConfigurationError("${model.provider.displayName} için kullanılabilir API anahtarı yok."))
    }

    private suspend fun executeWithEndpoint(
        endpoint: ResolvedEndpoint,
        model: ModelSpec,
        history: List<ChatMessage>,
        systemPrompt: String,
        effort: ReasoningEffort,
        attachmentsByMessageId: Map<String, List<AttachmentItem>>,
        tools: List<ToolDefinition>,
        toolTurns: List<ToolTurnRecord>,
        options: StreamOptions,
        allowRetries: Boolean,
        onOutputEmitted: () -> Unit,
        onChunk: (StreamChunk) -> Unit
    ): ProtocolStreamResult {
        val protocol = when (endpoint.format) {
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
        var emittedText = false
        var emittedAnyChunk = false

        while (true) {
            val request = ProtocolRequest(
                baseUrl = endpoint.baseUrl, apiKey = endpoint.apiKey, model = model, history = history,
                systemPrompt = systemPrompt, effort = effort, attachmentsByMessageId = attachmentsByMessageId,
                tools = tools, toolTurns = toolTurns, reasoningFallback = reasoningOverride,
                cacheFallback = cacheOverride, streamOptionsFallback = streamOptionsOverride,
                dynamicTurnContext = options.dynamicTurnContext, sessionId = options.sessionId
            )
            try {
                return AiError.withRetry(maxRetries = if (allowRetries) 2 else 0, canRetry = { !emittedAnyChunk }) {
                    protocol.stream(request) { chunk ->
                        if (chunk.textDelta.isNotEmpty()) emittedText = true
                        if (chunk.textDelta.isNotEmpty() || chunk.thinkingDelta.isNotEmpty()) {
                            emittedAnyChunk = true
                            onOutputEmitted()
                        }
                        onChunk(chunk)
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (err: AiError) {
                if (emittedText) throw err
                if (CapabilityFallback.isStreamOptionsParamError(err) && streamOptionsRetries < 1) {
                    val next = CapabilityFallback.nextStreamOptionsFallback(streamOptionsOverride) ?: throw err
                    streamOptionsOverride = next; fallbackCache.setStreamOptionsOverride(model.uniqueKey, next)
                    streamOptionsRetries++; continue
                }
                if (CapabilityFallback.isCacheParamError(err) && cacheRetries < 1) {
                    val next = CapabilityFallback.nextCacheFallback(err, cacheOverride) ?: throw err
                    cacheOverride = next; fallbackCache.setCacheOverride(model.uniqueKey, next)
                    cacheRetries++; continue
                }
                if (CapabilityFallback.isReasoningParamError(err) && reasoningRetries < 2) {
                    val next = CapabilityFallback.nextReasoningFallback(model, reasoningOverride) ?: throw err
                    reasoningOverride = next
                    if (options.reasoningOverride == null) fallbackCache.setReasoningOverride(model.uniqueKey, next)
                    if (effort == ReasoningEffort.OFF && next == ReasoningFallbackOverride.DROP_REASONING && options.reasoningOverride == null) {
                        options.onFallbackNotice("${model.displayName} düşünme kapatma parametresini desteklemiyor; varsayılan ayar ile devam edildi.")
                    }
                    reasoningRetries++; continue
                }
                throw err
            }
        }
    }

    override suspend fun fetchAvailableModels(provider: ProviderId): List<ModelSpec> =
        ModelDiscoveryClient.fetchAvailableModels(vault, provider)
}
