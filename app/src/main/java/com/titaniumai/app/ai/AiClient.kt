package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.data.ApiFormat
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.KeystoreVault
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.ReasoningEffort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

data class StreamChunk(
    val textDelta: String = "",
    val thinkingDelta: String = ""
)

class AiClient(private val vault: KeystoreVault) {

    suspend fun streamReply(
        model: ModelSpec,
        history: List<ChatMessage>,
        systemPrompt: String,
        effort: ReasoningEffort,
        attachmentsByMessageId: Map<String, List<AttachmentItem>>,
        onChunk: (StreamChunk) -> Unit
    ) = withContext(Dispatchers.IO) {
        val apiKey = vault.getApiKey(model.provider)
        if (model.provider.requiresApiKey && apiKey.isBlank()) {
            throw IllegalStateException(
                "${model.provider.displayName} için API anahtarı bulunamadı. Sol menüden API sayfasına gidip anahtarınızı ekleyin."
            )
        }
        val baseUrl = vault.getBaseUrl(model.provider).trimEnd('/')
        if (baseUrl.isBlank()) {
            throw IllegalStateException(
                "${model.provider.displayName} için Base URL ayarlanmamış. API ekranından yerel sunucu adresinizi girin."
            )
        }

        when (model.provider.format) {
            ApiFormat.OPENAI_COMPAT -> streamOpenAiCompat(baseUrl, apiKey, model, history, systemPrompt, effort, attachmentsByMessageId, onChunk)
            ApiFormat.GEMINI -> streamGemini(baseUrl, apiKey, model, history, systemPrompt, effort, attachmentsByMessageId, onChunk)
            ApiFormat.ANTHROPIC -> streamAnthropic(baseUrl, apiKey, model, history, systemPrompt, effort, attachmentsByMessageId, onChunk)
        }
    }

    suspend fun fetchAvailableModels(provider: ProviderId): List<ModelSpec> =
        ModelDiscoveryClient.fetchAvailableModels(vault, provider)

    private suspend fun streamOpenAiCompat(
        baseUrl: String,
        apiKey: String,
        model: ModelSpec,
        history: List<ChatMessage>,
        systemPrompt: String,
        effort: ReasoningEffort,
        attachmentsByMessageId: Map<String, List<AttachmentItem>>,
        onChunk: (StreamChunk) -> Unit
    ) {
        val endpoint = if (baseUrl.endsWith("/chat/completions")) baseUrl else "$baseUrl/chat/completions"
        val body = buildJsonObject {
            put("model", model.id)
            put("stream", true)
            if (model.supportsReasoning && effort.apiValue != null && model.provider != ProviderId.GROQ) {
                put("reasoning_effort", effort.apiValue)
            }
            put("messages", buildOpenAiMessages(model, history, systemPrompt, attachmentsByMessageId))
        }.toString()

        val conn = openPost(endpoint, body) {
            if (apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("HTTP-Referer", "https://github.com/nameknow/titanium-ai")
            setRequestProperty("X-Title", "Titanium AI")
        }

        readSse(conn) { data ->
            if (data == "[DONE]") return@readSse
            val root = JsonSafe.parse(data).asObj() ?: return@readSse
            val delta = root.arr("choices")?.firstOrNull().asObj().obj("delta") ?: return@readSse
            val reasoning = delta.str("reasoning_content") ?: delta.str("reasoning").orEmpty()
            val text = delta.str("content").orEmpty()
            if (text.isNotEmpty() || reasoning.isNotEmpty()) {
                onChunk(StreamChunk(textDelta = text, thinkingDelta = reasoning))
            }
        }
    }

    private fun buildOpenAiMessages(
        model: ModelSpec,
        history: List<ChatMessage>,
        systemPrompt: String,
        attachmentsByMessageId: Map<String, List<AttachmentItem>>
    ): JsonArray = buildJsonArray {
        if (systemPrompt.isNotBlank()) {
            add(buildJsonObject {
                put("role", "system")
                put("content", systemPrompt)
            })
        }
        history.forEach { msg ->
            val role = if (msg.role == MessageRole.USER) "user" else "assistant"
            val msgAttachments = attachmentsByMessageId[msg.id].orEmpty()
            val images = if (model.supportsVision) {
                msgAttachments.filter { it.isImage && !it.base64Data.isNullOrBlank() }
            } else {
                emptyList()
            }
            val textWithFiles = appendTextAttachments(msg.content, msgAttachments)
            if (images.isEmpty()) {
                add(buildJsonObject {
                    put("role", role)
                    put("content", textWithFiles)
                })
            } else {
                add(buildJsonObject {
                    put("role", role)
                    put("content", buildJsonArray {
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", textWithFiles)
                        })
                        images.forEach { img ->
                            add(buildJsonObject {
                                put("type", "image_url")
                                put("image_url", buildJsonObject {
                                    put("url", "data:${img.mimeType};base64,${img.base64Data}")
                                })
                            })
                        }
                    })
                })
            }
        }
    }

    private suspend fun streamGemini(
        baseUrl: String,
        apiKey: String,
        model: ModelSpec,
        history: List<ChatMessage>,
        systemPrompt: String,
        effort: ReasoningEffort,
        attachmentsByMessageId: Map<String, List<AttachmentItem>>,
        onChunk: (StreamChunk) -> Unit
    ) {
        val modelPath = if (model.id.startsWith("models/")) model.id else "models/${model.id}"
        val endpoint = "$baseUrl/$modelPath:streamGenerateContent?alt=sse&key=$apiKey"
        val body = buildJsonObject {
            if (systemPrompt.isNotBlank()) {
                put("systemInstruction", buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", systemPrompt) })
                    })
                })
            }
            if (model.supportsReasoning && effort != ReasoningEffort.OFF) {
                val budget = when (effort) {
                    ReasoningEffort.LOW -> 1024
                    ReasoningEffort.MEDIUM -> 4096
                    ReasoningEffort.HIGH -> 8192
                    ReasoningEffort.OFF -> 0
                }
                put("generationConfig", buildJsonObject {
                    put("thinkingConfig", buildJsonObject {
                        put("includeThoughts", true)
                        put("thinkingBudget", budget)
                    })
                })
            }
            put("contents", buildJsonArray {
                history.forEach { msg ->
                    val role = if (msg.role == MessageRole.USER) "user" else "model"
                    val msgAttachments = attachmentsByMessageId[msg.id].orEmpty()
                    add(buildJsonObject {
                        put("role", role)
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", appendTextAttachments(msg.content, msgAttachments)) })
                            if (model.supportsVision) {
                                msgAttachments.filter { it.isImage && !it.base64Data.isNullOrBlank() }.forEach { img ->
                                    add(buildJsonObject {
                                        put("inlineData", buildJsonObject {
                                            put("mimeType", img.mimeType)
                                            put("data", img.base64Data ?: "")
                                        })
                                    })
                                }
                            }
                        })
                    })
                }
            })
        }.toString()

        val conn = openPost(endpoint, body) {}
        readSse(conn) { data ->
            val root = JsonSafe.parse(data).asObj() ?: return@readSse
            val parts = root.arr("candidates")?.firstOrNull().asObj().obj("content").arr("parts") ?: return@readSse
            parts.forEach { partEl ->
                val part = partEl.asObj() ?: return@forEach
                val text = part.str("text").orEmpty()
                if (text.isEmpty()) return@forEach
                val isThought = part.get("thought") == JsonPrimitive(true)
                if (isThought) onChunk(StreamChunk(thinkingDelta = text))
                else onChunk(StreamChunk(textDelta = text))
            }
        }
    }

    private suspend fun streamAnthropic(
        baseUrl: String,
        apiKey: String,
        model: ModelSpec,
        history: List<ChatMessage>,
        systemPrompt: String,
        effort: ReasoningEffort,
        attachmentsByMessageId: Map<String, List<AttachmentItem>>,
        onChunk: (StreamChunk) -> Unit
    ) {
        val endpoint = "$baseUrl/messages"
        val body = buildJsonObject {
            put("model", model.id)
            put("max_tokens", 8192)
            put("stream", true)
            if (systemPrompt.isNotBlank()) put("system", systemPrompt)
            if (model.supportsReasoning && effort != ReasoningEffort.OFF) {
                val budget = when (effort) {
                    ReasoningEffort.LOW -> 1024
                    ReasoningEffort.MEDIUM -> 2048
                    ReasoningEffort.HIGH -> 4096
                    ReasoningEffort.OFF -> 0
                }
                put("thinking", buildJsonObject {
                    put("type", "enabled")
                    put("budget_tokens", budget)
                })
            }
            put("messages", buildJsonArray {
                history.forEach { msg ->
                    val role = if (msg.role == MessageRole.USER) "user" else "assistant"
                    val msgAtt = attachmentsByMessageId[msg.id].orEmpty()
                    val text = appendTextAttachments(msg.content, msgAtt)
                    val imgs = if (model.supportsVision) msgAtt.filter { it.isImage && !it.base64Data.isNullOrBlank() } else emptyList()
                    add(buildJsonObject {
                        put("role", role)
                        if (imgs.isEmpty()) put("content", text)
                        else put("content", buildJsonArray {
                            imgs.forEach { img ->
                                add(buildJsonObject {
                                    put("type", "image")
                                    put("source", buildJsonObject {
                                        put("type", "base64"); put("media_type", img.mimeType); put("data", img.base64Data ?: "")
                                    })
                                })
                            }
                            add(buildJsonObject { put("type", "text"); put("text", text) })
                        })
                    })
                }
            })
        }.toString()

        val conn = openPost(endpoint, body) {
            setRequestProperty("x-api-key", apiKey)
            setRequestProperty("anthropic-version", "2023-06-01")
        }

        readSse(conn) { data ->
            val root = JsonSafe.parse(data).asObj() ?: return@readSse
            val delta = root.obj("delta") ?: return@readSse
            when (delta.str("type")) {
                "thinking_delta" -> onChunk(StreamChunk(thinkingDelta = delta.str("thinking").orEmpty()))
                "text_delta" -> onChunk(StreamChunk(textDelta = delta.str("text").orEmpty()))
            }
        }
    }

    private fun appendTextAttachments(baseText: String, attachments: List<AttachmentItem>): String {
        val textDocs = attachments.filter { !it.textContent.isNullOrBlank() }
        if (textDocs.isEmpty()) return baseText
        return buildString {
            append(baseText)
            textDocs.forEach { doc ->
                append("\n\n[Dosya: ${doc.name}]\n")
                append(doc.textContent)
            }
        }
    }

    private fun openPost(endpoint: String, body: String, configure: HttpURLConnection.() -> Unit): HttpURLConnection {
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 90_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "text/event-stream")
            configure()
        }
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        if (conn.responseCode !in 200..299) {
            val err = runCatching { conn.errorStream?.bufferedReader(Charsets.UTF_8)?.readText() }.getOrNull().orEmpty()
            conn.disconnect()
            val message = parseErrorMessage(err).ifBlank { "HTTP ${conn.responseCode} hatası alındı." }
            throw IllegalStateException(message)
        }
        return conn
    }

    private suspend fun readSse(conn: HttpURLConnection, onData: (String) -> Unit) {
        try {
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    coroutineContext.ensureActive()
                    val line = reader.readLine() ?: break
                    if (line.startsWith("data:")) {
                        val payload = line.removePrefix("data:").trim()
                        if (payload.isNotEmpty()) onData(payload)
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun parseErrorMessage(raw: String): String {
        val obj = JsonSafe.parse(raw).asObj() ?: return raw.take(240)
        return obj.obj("error").str("message") ?: obj.str("message") ?: obj.str("detail") ?: raw.take(240)
    }
}
