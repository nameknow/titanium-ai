package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.asPrim
import com.titaniumai.app.ai.JsonSafe.int
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.capabilities.CapabilityDiscovery
import com.titaniumai.app.ai.capabilities.ReasoningCapabilities
import com.titaniumai.app.ai.capabilities.ReasoningMode
import com.titaniumai.app.data.ApiFormat
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL

data class ConnectionTestResult(
    val success: Boolean,
    val latencyMs: Long,
    val modelCount: Int = 0,
    val message: String
)

object ModelDiscoveryClient {

    suspend fun testConnection(
        vault: SecretStore,
        provider: ProviderId,
        apiKeyOverride: String? = null,
        baseUrlOverride: String? = null
    ): ConnectionTestResult = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        runCatching {
            val models = fetchAvailableModels(
                vault = vault,
                provider = provider,
                apiKeyOverride = apiKeyOverride,
                baseUrlOverride = baseUrlOverride
            )
            val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            ConnectionTestResult(
                success = true,
                latencyMs = elapsed,
                modelCount = models.size,
                message = "Yetkilendirme ve model listesi doğrulandı (${elapsed} ms · ${models.size} model)"
            )
        }.getOrElse { err ->
            val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            ConnectionTestResult(
                success = false,
                latencyMs = elapsed,
                message = err.message?.ifBlank { null } ?: "Bağlantı kurulamadı."
            )
        }
    }

    suspend fun fetchAvailableModels(
        vault: SecretStore,
        provider: ProviderId,
        apiKeyOverride: String? = null,
        baseUrlOverride: String? = null
    ): List<ModelSpec> = withContext(Dispatchers.IO) {
        val apiKey = (apiKeyOverride ?: vault.getApiKey(provider)).trim()
        if (provider.requiresApiKey && apiKey.isBlank()) {
            throw IllegalStateException("${provider.displayName} için önce API anahtarı girin.")
        }
        val baseUrl = (baseUrlOverride ?: vault.getBaseUrl(provider)).trim().trimEnd('/')
        if (baseUrl.isBlank()) {
            throw IllegalStateException(
                "${provider.displayName} için Base URL boş. Örnek: http://bilgisayar.local:11434/v1"
            )
        }
        val endpoint = when (provider) {
            ProviderId.GEMINI -> "$baseUrl/models"
            ProviderId.OLLAMA -> "${baseUrl.removeSuffix("/v1")}/api/tags"
            ProviderId.CLOUDFLARE -> {
                val acc = vault.getCloudflareAccountId().trim()
                if (acc.isBlank()) throw IllegalStateException("Cloudflare Workers AI için önce Account ID girin.")
                "$baseUrl/accounts/$acc/ai/models/search"
            }
            else -> "$baseUrl/models"
        }
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/json")
            when (provider.format) {
                ApiFormat.ANTHROPIC -> {
                    setRequestProperty("x-api-key", apiKey)
                    setRequestProperty("anthropic-version", "2023-06-01")
                }
                ApiFormat.OPENAI_COMPAT -> {
                    if (apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer $apiKey")
                }
                ApiFormat.GEMINI -> {
                    if (apiKey.isNotBlank()) setRequestProperty("x-goog-api-key", apiKey)
                }
            }
        }
        val raw = try {
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = runCatching { conn.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty()
                val retryAfter = conn.getHeaderField("Retry-After")
                throw AiError.classifyHttpError(code, err, retryAfter, provider.displayName)
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (t: Throwable) {
            throw AiError.classifyThrowable(t)
        } finally {
            conn.disconnect()
        }

        val root = JsonSafe.parse(raw).asObj() ?: return@withContext emptyList()
        val array = root.arr("data") ?: root.arr("models") ?: root.arr("result") ?: return@withContext emptyList()
        array.take(60).mapIndexedNotNull { idx, el ->
            val item = el.asObj() ?: return@mapIndexedNotNull null
            val rawId = item.str("id") ?: item.str("name") ?: return@mapIndexedNotNull null
            val cleanId = rawId.removePrefix("models/")
            val label = item.str("displayName") ?: item.str("name")?.removePrefix("models/") ?: cleanId
            val baseCaps = CapabilityDiscovery.inferFromDiscoveryItem(provider, cleanId, item)
            val resolvedCaps = if (provider == ProviderId.OLLAMA && idx < 12) {
                probeOllamaShow(baseUrl, apiKey, cleanId) ?: baseCaps
            } else {
                baseCaps
            }
            ModelSpec(
                id = cleanId,
                displayName = label.take(48),
                provider = provider,
                supportsReasoning = resolvedCaps.mode != ReasoningMode.NONE,
                supportsVision = inferVision(cleanId, item),
                isCustom = true,
                contextWindow = inferContextWindow(cleanId, item),
                reasoningMode = resolvedCaps.mode,
                supportedEfforts = resolvedCaps.supportedEfforts
            )
        }
    }

    private fun probeOllamaShow(baseUrl: String, apiKey: String, modelId: String): ReasoningCapabilities? =
        runCatching {
            val showUrl = "${baseUrl.removeSuffix("/v1")}/api/show"
            val payload = buildJsonObject { put("name", modelId) }.toString()
            val conn = (URL(showUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 2_000
                readTimeout = 2_000
                setRequestProperty("Content-Type", "application/json")
                if (apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer $apiKey")
            }
            try {
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode !in 200..299) return null
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val obj = JsonSafe.parse(body).asObj() ?: return null
                CapabilityDiscovery.parseOllamaShowCapabilities(obj)
            } finally {
                conn.disconnect()
            }
        }.getOrNull()

    internal fun inferVision(modelId: String, item: JsonObject): Boolean {
        val arch = item.obj("architecture")
        val inputModalities = arch.arr("input_modalities") ?: item.arr("input_modalities")
        if (inputModalities != null) {
            return inputModalities.any { it.asPrim()?.content?.equals("image", ignoreCase = true) == true }
        }
        val modality = arch.str("modality")?.lowercase().orEmpty()
        if (modality.isNotBlank()) {
            return modality.contains("image") || modality.contains("vision") || modality.contains("multimodal")
        }
        val supportedActions = item.arr("supportedGenerationMethods")
        val lower = modelId.lowercase()
        if (supportedActions != null && lower.contains("embedding")) return false
        return when {
            lower.contains("embed") || lower.contains("whisper") || lower.contains("tts") -> false
            lower.contains("vl") || lower.contains("vision") || lower.contains("pixtral") -> true
            lower.contains("claude-3") || lower.contains("claude-4") || lower.contains("claude-5") ||
                lower.contains("claude-sonnet") || lower.contains("claude-opus") || lower.contains("claude-haiku") -> true
            lower.contains("gemini") -> true
            lower.contains("gpt-4o") || lower.contains("gpt-4.1") || lower.contains("gpt-5") || lower.contains("gpt-6") -> true
            lower.contains("grok-2-vision") || lower.contains("grok-3") || lower.contains("grok-4") -> true
            else -> false
        }
    }

    internal fun inferReasoning(modelId: String, item: JsonObject): Boolean =
        CapabilityDiscovery.inferFromDiscoveryItem(ProviderId.OPENROUTER, modelId, item).mode != ReasoningMode.NONE

    internal fun inferContextWindow(modelId: String, item: JsonObject): Int {
        val direct = item.int("context_length")
            ?: item.int("inputTokenLimit")
            ?: item.int("max_context_length")
            ?: item.obj("top_provider").int("context_length")
        if (direct != null && direct >= 2048) return direct
        val lower = modelId.lowercase()
        return when {
            lower.contains("gemini") || lower.contains("kimi") || lower.contains("minimax") -> 1_000_000
            lower.contains("claude") -> 200_000
            lower.contains("gpt-5") || lower.contains("gpt-6") || lower.contains("grok-4") -> 256_000
            else -> 128_000
        }
    }
}
