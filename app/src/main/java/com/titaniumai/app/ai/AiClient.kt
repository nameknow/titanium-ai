package com.titaniumai.app.ai

import com.titaniumai.app.data.ApiFormat
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.ReasoningEffort
import com.titaniumai.app.data.SecretReadStatus
import com.titaniumai.app.data.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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

    suspend fun fetchAvailableModels(provider: ProviderId): List<ModelSpec>
}

class AiClient(
    private val vault: SecretStore,
    private val openAiProtocol: ChatProtocol = OpenAiProtocol(),
    private val geminiProtocol: ChatProtocol = GeminiProtocol(),
    private val anthropicProtocol: ChatProtocol = AnthropicProtocol()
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

        val request = ProtocolRequest(
            baseUrl = baseUrl,
            apiKey = apiKey,
            model = model,
            history = history,
            systemPrompt = systemPrompt,
            effort = effort,
            attachmentsByMessageId = attachmentsByMessageId,
            tools = tools,
            toolTurns = toolTurns
        )

        var emittedAnyText = false
        AiError.withRetry(
            maxRetries = 2,
            canRetry = { !emittedAnyText }
        ) {
            protocol.stream(request) { chunk ->
                if (chunk.textDelta.isNotEmpty() || chunk.thinkingDelta.isNotEmpty()) {
                    emittedAnyText = true
                }
                onChunk(chunk)
            }
        }
    }

    override suspend fun fetchAvailableModels(provider: ProviderId): List<ModelSpec> =
        ModelDiscoveryClient.fetchAvailableModels(vault, provider)
}
