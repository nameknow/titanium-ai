package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.data.KeyRotationPool
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.ResolvedEndpoint
import com.titaniumai.app.data.SecretStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

data class ImageGenHttpResponse(
    val statusCode: Int,
    val contentType: String,
    val bytes: ByteArray,
    val retryAfter: String? = null
)

typealias ImageGenHttpExecutor = suspend (
    url: String,
    headers: Map<String, String>,
    bodyJson: String
) -> ImageGenHttpResponse

data class ImageGenResult(
    val bytes: ByteArray,
    val mimeType: String,
    val modelName: String,
    val prompt: String
)

/**
 * Multi-provider image generation client supporting Hugging Face Inference Providers,
 * Cloudflare Workers AI, Google Gemini Imagen (header auth only), and OpenAI Images,
 * with automatic KeyRotationPool failover.
 */
object ImageGenProtocol {

    suspend fun generateWithPool(
        vault: SecretStore,
        model: ModelSpec,
        prompt: String,
        aspectRatio: String = "1:1",
        onFailoverNotice: (String) -> Unit = {},
        httpExecutor: ImageGenHttpExecutor = ::defaultPost
    ): ImageGenResult = withContext(Dispatchers.IO) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank()) {
            throw AiError.ConfigurationError("Görsel üretimi için açıklayıcı bir metin (prompt) girin.")
        }
        val candidates = KeyRotationPool.resolveCandidates(vault, model)
        if (candidates.isEmpty()) {
            throw AiError.ConfigurationError(
                "${model.provider.displayName} için API anahtarı bulunamadı. Sol menüden API sayfasına gidip anahtar ekleyin."
            )
        }
        val cfAccountId = vault.getCloudflareAccountId().trim()
        var lastError: AiError? = null
        for ((idx, endpoint) in candidates.withIndex()) {
            try {
                val res = generateSingle(model, cleanPrompt, aspectRatio, endpoint, cfAccountId, httpExecutor)
                KeyRotationPool.markKeySuccess(endpoint.poolKeyId)
                return@withContext res
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                val err = AiError.classifyThrowable(t)
                lastError = err
                val hasNext = idx + 1 < candidates.size
                if (hasNext && KeyRotationPool.isFailoverError(err)) {
                    KeyRotationPool.markKeyFailed(endpoint.poolKeyId, err)
                    onFailoverNotice("${model.provider.displayName}: ${endpoint.label} kotası nedeniyle sıradaki anahtara geçildi.")
                    continue
                }
                if (KeyRotationPool.isFailoverError(err)) {
                    KeyRotationPool.markKeyFailed(endpoint.poolKeyId, err)
                }
                throw err
            }
        }
        throw (lastError ?: AiError.ConfigurationError("Görsel üretimi için geçerli bir API anahtarı bulunamadı."))
    }

    internal suspend fun generateSingle(
        model: ModelSpec,
        prompt: String,
        aspectRatio: String,
        endpoint: ResolvedEndpoint,
        cloudflareAccountId: String,
        httpExecutor: ImageGenHttpExecutor = ::defaultPost
    ): ImageGenResult {
        val (url, headers, payload) = buildRequest(model, prompt, aspectRatio, endpoint, cloudflareAccountId)
        val resp = httpExecutor(url, headers, payload)
        if (resp.statusCode !in 200..299) {
            val errBody = runCatching { String(resp.bytes, Charsets.UTF_8) }.getOrDefault("")
            throw AiError.classifyHttpError(resp.statusCode, errBody, resp.retryAfter, model.provider.displayName, model.id)
        }
        val (imgBytes, mime) = parseImageResponse(model.provider, resp)
        if (imgBytes.isEmpty()) {
            throw AiError.ApiRequestError(resp.statusCode, "${model.displayName} boş görsel yanıtı döndürdü.")
        }
        return ImageGenResult(bytes = imgBytes, mimeType = mime, modelName = model.displayName, prompt = prompt)
    }

    internal fun buildRequest(
        model: ModelSpec,
        prompt: String,
        aspectRatio: String,
        endpoint: ResolvedEndpoint,
        cloudflareAccountId: String
    ): Triple<String, Map<String, String>, String> {
        val ratio = normalizeAspectRatio(aspectRatio)
        return when (model.provider) {
            ProviderId.HUGGINGFACE -> {
                val defaultChatBase = ProviderId.HUGGINGFACE.defaultBaseUrl.trimEnd('/')
                val customBase = endpoint.baseUrl.trim().trimEnd('/')
                val base = if (endpoint.isModelOverride && customBase.isNotBlank() && customBase != defaultChatBase) customBase
                else HF_INFERENCE_BASE_URL
                val url = if (base.endsWith(model.id)) base else "$base/${model.id}"
                val (w, h) = dimensionsForRatio(ratio)
                val body = buildJsonObject {
                    put("inputs", prompt)
                    put("parameters", buildJsonObject {
                        put("width", w)
                        put("height", h)
                    })
                }.toString()
                val headers = mapOf(
                    "Authorization" to "Bearer ${endpoint.apiKey}",
                    "Content-Type" to "application/json",
                    "Accept" to "image/png, image/jpeg, application/json"
                )
                Triple(url, headers, body)
            }
            ProviderId.CLOUDFLARE -> {
                val accountId = cloudflareAccountId.ifBlank {
                    throw AiError.ConfigurationError("Cloudflare Workers AI için API ekranından Account ID bilgisini girin.")
                }
                val base = endpoint.baseUrl.ifBlank { "https://api.cloudflare.com/client/v4" }.trimEnd('/')
                val url = "$base/accounts/$accountId/ai/run/${model.id}"
                val body = buildJsonObject {
                    put("prompt", prompt)
                }.toString()
                val headers = mapOf(
                    "Authorization" to "Bearer ${endpoint.apiKey}",
                    "Content-Type" to "application/json",
                    "Accept" to "application/json, image/png"
                )
                Triple(url, headers, body)
            }
            ProviderId.GEMINI -> {
                val base = endpoint.baseUrl.ifBlank { ProviderId.GEMINI.defaultBaseUrl }.trimEnd('/')
                val url = "$base/models/${model.id}:predict"
                val body = buildJsonObject {
                    put("instances", buildJsonArray {
                        add(buildJsonObject { put("prompt", prompt) })
                    })
                    put("parameters", buildJsonObject {
                        put("sampleCount", 1)
                        put("aspectRatio", ratio)
                    })
                }.toString()
                val headers = mapOf(
                    "x-goog-api-key" to endpoint.apiKey,
                    "Content-Type" to "application/json",
                    "Accept" to "application/json"
                )
                Triple(url, headers, body)
            }
            else -> {
                val base = endpoint.baseUrl.ifBlank { ProviderId.OPENAI.defaultBaseUrl }.trimEnd('/')
                val url = "$base/images/generations"
                val isGptImage = model.id.startsWith("gpt-image", ignoreCase = true)
                val body = buildJsonObject {
                    put("model", model.id)
                    put("prompt", prompt)
                    put("n", 1)
                    put("size", openAiSizeForRatio(ratio))
                    if (!isGptImage) put("response_format", "b64_json")
                }.toString()
                val headers = mapOf(
                    "Authorization" to "Bearer ${endpoint.apiKey}",
                    "Content-Type" to "application/json",
                    "Accept" to "application/json"
                )
                Triple(url, headers, body)
            }
        }
    }

    internal fun parseImageResponse(provider: ProviderId, resp: ImageGenHttpResponse): Pair<ByteArray, String> {
        val ct = resp.contentType.lowercase()
        if (ct.startsWith("image/")) {
            val mime = ct.substringBefore(";").trim().ifBlank { "image/png" }
            return resp.bytes to mime
        }
        val text = runCatching { String(resp.bytes, Charsets.UTF_8) }.getOrDefault("")
        val root = JsonSafe.parse(text).asObj()
            ?: throw AiError.ApiRequestError(resp.statusCode, "Görsel yanıtı ayrıştırılamadı.")
        val b64 = when (provider) {
            ProviderId.CLOUDFLARE -> root.obj("result").str("image") ?: root.str("image")
            ProviderId.GEMINI -> root.arr("predictions")?.firstOrNull().asObj().str("bytesBase64Encoded")
            else -> root.arr("data")?.firstOrNull().asObj().str("b64_json")
                ?: root.obj("result").str("image")
                ?: root.str("image")
        }?.trim().orEmpty()
        if (b64.isBlank()) {
            val errDetail = AiError.extractErrorDetail(text)
            throw AiError.ApiRequestError(resp.statusCode, errDetail.ifBlank { "Yanıtta görsel verisi bulunamadı." })
        }
        val cleanB64 = b64.substringAfter("base64,", b64)
        val decoded = decodeBase64(cleanB64)
        val mime = when {
            decoded.size >= 3 && decoded[0] == 0xFF.toByte() && decoded[1] == 0xD8.toByte() -> "image/jpeg"
            decoded.size >= 4 && decoded[0] == 0x52.toByte() && decoded[1] == 0x49.toByte() -> "image/webp"
            else -> "image/png"
        }
        return decoded to mime
    }

    internal fun decodeBase64(raw: String): ByteArray {
        val compact = raw.replace(Regex("\\s+"), "")
            .replace('-', '+')
            .replace('_', '/')
        val remainder = compact.length % 4
        val padded = if (remainder == 0) compact else compact + "=".repeat(4 - remainder)
        return runCatching { Base64.getDecoder().decode(padded) }
            .recoverCatching { Base64.getMimeDecoder().decode(raw) }
            .getOrElse { throw AiError.ApiRequestError(500, "Görsel Base64 verisi çözümlenemedi.") }
    }

    internal fun readBoundedBytes(input: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw AiError.ApiRequestError(413, "Görsel yanıtı izin verilen boyut sınırını (${maxBytes / (1024 * 1024)} MB) aştı.")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    internal fun normalizeAspectRatio(raw: String): String = when (raw.trim()) {
        "16:9", "9:16", "4:3", "3:4", "1:1" -> raw.trim()
        else -> "1:1"
    }

    private fun dimensionsForRatio(ratio: String): Pair<Int, Int> = when (ratio) {
        "16:9" -> 1024 to 576
        "9:16" -> 576 to 1024
        "4:3" -> 1024 to 768
        "3:4" -> 768 to 1024
        else -> 1024 to 1024
    }

    private fun openAiSizeForRatio(ratio: String): String = when (ratio) {
        "16:9", "4:3" -> "1536x1024"
        "9:16", "3:4" -> "1024x1536"
        else -> "1024x1024"
    }

    private fun defaultPost(url: String, headers: Map<String, String>, bodyJson: String): ImageGenHttpResponse {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 90_000
            doOutput = true
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            conn.outputStream.use { it.write(bodyJson.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val bytes = stream?.use { readBoundedBytes(it, MAX_IMAGE_RESPONSE_BYTES) } ?: ByteArray(0)
            ImageGenHttpResponse(code, conn.contentType.orEmpty(), bytes, conn.getHeaderField("Retry-After"))
        } finally {
            conn.disconnect()
        }
    }

    internal const val HF_INFERENCE_BASE_URL = "https://router.huggingface.co/hf-inference/models"
    internal const val MAX_IMAGE_RESPONSE_BYTES = 12 * 1024 * 1024
}
