package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.asPrim
import com.titaniumai.app.ai.JsonSafe.int
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.data.ApiFormat
import com.titaniumai.app.data.KeystoreVault
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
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
        vault: KeystoreVault,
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
                message = "Bağlantı başarılı (${elapsed} ms · ${models.size} model)"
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
        vault: KeystoreVault,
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
                "${provider.displayName} için Base URL boş. Örnek: http://192.168.1.x:11434/v1"
            )
        }
        val endpoint = when (provider) {
            ProviderId.GEMINI -> "$baseUrl/models?key=$apiKey"
            ProviderId.OLLAMA -> "${baseUrl.removeSuffix("/v1")}/api/tags"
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
                ApiFormat.GEMINI -> Unit
            }
        }
        val raw = try {
            if (conn.responseCode !in 200..299) {
                val err = runCatching { conn.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty()
                val msg = JsonSafe.parse(err).asObj()?.let {
                    it.obj("error").str("message") ?: it.str("message") ?: it.str("detail")
                }
                val friendly = when (conn.responseCode) {
                    401, 403 -> "Yetkilendirme hatası (HTTP ${conn.responseCode}). API anahtarınızı kontrol edin."
                    404 -> "Endpoint bulunamadı (HTTP 404). Base URL adresini kontrol edin."
                    429 -> "İstek limiti aşıldı (HTTP 429). Biraz sonra tekrar deneyin."
                    else -> msg?.ifBlank { null } ?: "HTTP ${conn.responseCode} hatası."
                }
                throw IllegalStateException(friendly)
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }

        val root = JsonSafe.parse(raw).asObj() ?: return@withContext emptyList()
        val array = root.arr("data") ?: root.arr("models") ?: return@withContext emptyList()
        array.mapNotNull { el ->
            val item = el.asObj() ?: return@mapNotNull null
            val rawId = item.str("id") ?: item.str("name") ?: return@mapNotNull null
            val cleanId = rawId.removePrefix("models/")
            val label = item.str("displayName") ?: item.str("name")?.removePrefix("models/") ?: cleanId
            ModelSpec(
                id = cleanId,
                displayName = label.take(48),
                provider = provider,
                supportsReasoning = inferReasoning(cleanId, item),
                supportsVision = inferVision(cleanId, item),
                isCustom = true,
                contextWindow = inferContextWindow(cleanId, item)
            )
        }.take(60)
    }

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

    internal fun inferReasoning(modelId: String, item: JsonObject): Boolean {
        val supportedParams = item.arr("supported_parameters")
        if (supportedParams != null) {
            if (supportedParams.any {
                    val p = it.asPrim()?.content?.lowercase().orEmpty()
                    p == "reasoning" || p == "include_reasoning" || p == "reasoning_effort"
                }
            ) return true
        }
        val lower = modelId.lowercase()
        return lower.contains("reason") || lower.contains("think") || lower.contains("r1") ||
            lower.contains("o1") || lower.contains("o3") || lower.contains("o4") ||
            lower.contains("claude-3-7") || lower.contains("claude-4") || lower.contains("claude-5") ||
            lower.contains("gemini-2.5") || lower.contains("gemini-3") || lower.contains("gemini-4") ||
            lower.contains("gpt-5") || lower.contains("gpt-6") || lower.contains("deepseek-v4") ||
            lower.contains("grok-3") || lower.contains("grok-4") || lower.contains("qwen3") || lower.contains("qwen4")
    }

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
