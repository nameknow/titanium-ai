package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.data.ApiFormat
import com.titaniumai.app.data.KeystoreVault
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

object ModelDiscoveryClient {

    suspend fun fetchAvailableModels(
        vault: KeystoreVault,
        provider: ProviderId
    ): List<ModelSpec> = withContext(Dispatchers.IO) {
        val apiKey = vault.getApiKey(provider)
        if (provider.requiresApiKey && apiKey.isBlank()) {
            throw IllegalStateException("${provider.displayName} için önce API anahtarı kaydedin.")
        }
        val baseUrl = vault.getBaseUrl(provider).trimEnd('/')
        val endpoint = when (provider) {
            ProviderId.GEMINI -> "$baseUrl/models?key=$apiKey"
            ProviderId.OLLAMA -> "${baseUrl.removeSuffix("/v1")}/api/tags"
            else -> "$baseUrl/models"
        }
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 25_000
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
                throw IllegalStateException(msg?.ifBlank { null } ?: "HTTP ${conn.responseCode}")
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
                supportsReasoning = true,
                supportsVision = true,
                isCustom = true
            )
        }.take(40)
    }
}
