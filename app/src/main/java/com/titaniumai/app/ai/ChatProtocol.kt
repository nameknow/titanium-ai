package com.titaniumai.app.ai

import com.titaniumai.app.ai.capabilities.CacheFallbackOverride
import com.titaniumai.app.ai.capabilities.ReasoningFallbackOverride
import com.titaniumai.app.ai.capabilities.StreamOptionsFallbackOverride
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ReasoningEffort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class TokenUsage(
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val cachedInputTokens: Int = 0,
    val cacheWriteTokens: Int = 0
) {
    fun merge(other: TokenUsage?): TokenUsage {
        if (other == null) return this
        return TokenUsage(
            inputTokens = if (other.inputTokens > 0) other.inputTokens else inputTokens,
            outputTokens = if (other.outputTokens > 0) other.outputTokens else outputTokens,
            cachedInputTokens = if (other.cachedInputTokens > 0) other.cachedInputTokens else cachedInputTokens,
            cacheWriteTokens = if (other.cacheWriteTokens > 0) other.cacheWriteTokens else cacheWriteTokens
        )
    }

    operator fun plus(other: TokenUsage): TokenUsage = TokenUsage(
        inputTokens = inputTokens + other.inputTokens,
        outputTokens = outputTokens + other.outputTokens,
        cachedInputTokens = cachedInputTokens + other.cachedInputTokens,
        cacheWriteTokens = cacheWriteTokens + other.cacheWriteTokens
    )
}

data class ToolCallRequest(
    val id: String,
    val name: String,
    val argumentsJson: String,
    val thoughtSignature: String? = null,
    val providerCallId: String? = null
)

data class ToolCallOutput(
    val callId: String,
    val toolName: String,
    val content: String,
    val isError: Boolean = false
)

sealed interface ThinkingBlock {
    data class Thinking(val thinking: String, val signature: String) : ThinkingBlock
    data class RedactedThinking(val data: String) : ThinkingBlock
}

data class ToolTurnRecord(
    val assistantText: String = "",
    val assistantThinking: String = "",
    val assistantThinkingBlocks: List<ThinkingBlock> = emptyList(),
    val calls: List<ToolCallRequest>,
    val results: List<ToolCallOutput>
)

data class StreamChunk(
    val textDelta: String = "",
    val thinkingDelta: String = "",
    val usage: TokenUsage? = null
)

data class ProtocolStreamResult(
    val text: String,
    val thinking: String,
    val thinkingBlocks: List<ThinkingBlock> = emptyList(),
    val toolCalls: List<ToolCallRequest> = emptyList(),
    val usage: TokenUsage = TokenUsage(),
    val isTruncated: Boolean = false,
    val stopReason: String = ""
)

data class ProtocolRequest(
    val baseUrl: String,
    val apiKey: String,
    val model: ModelSpec,
    val history: List<ChatMessage>,
    val systemPrompt: String,
    val effort: ReasoningEffort,
    val attachmentsByMessageId: Map<String, List<AttachmentItem>>,
    val tools: List<ToolDefinition> = emptyList(),
    val toolTurns: List<ToolTurnRecord> = emptyList(),
    val reasoningFallback: ReasoningFallbackOverride = ReasoningFallbackOverride.NONE,
    val cacheFallback: CacheFallbackOverride = CacheFallbackOverride.NONE,
    val streamOptionsFallback: StreamOptionsFallbackOverride = StreamOptionsFallbackOverride.NONE,
    val dynamicTurnContext: String = "",
    val sessionId: String? = null
)

interface ChatProtocol {
    suspend fun stream(
        request: ProtocolRequest,
        onChunk: (StreamChunk) -> Unit
    ): ProtocolStreamResult
}

internal object ProtocolHttp {
    private val streamExecutor = java.util.concurrent.Executors.newCachedThreadPool { r ->
        Thread(r, "titanium-sse-io").apply { isDaemon = true }
    }

    fun appendTextAttachments(baseText: String, attachments: List<AttachmentItem>): String {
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

    fun appendDynamicTurnContext(baseText: String, dynamicTurnContext: String): String {
        val clean = dynamicTurnContext.trim()
        if (clean.isEmpty()) return baseText
        return if (baseText.isBlank()) clean else "$baseText\n\n$clean"
    }

    suspend fun openSsePost(
        endpoint: String,
        body: String,
        providerName: String,
        modelId: String,
        configure: HttpURLConnection.() -> Unit
    ): HttpURLConnection = suspendCancellableCoroutine { cont ->
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 90_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "text/event-stream")
            configure()
        }
        cont.invokeOnCancellation { disconnectAsync(conn) }
        streamExecutor.execute {
            try {
                if (!cont.isActive) {
                    safeDisconnect(conn)
                    return@execute
                }
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                if (!cont.isActive) {
                    safeDisconnect(conn)
                    return@execute
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    val err = runCatching {
                        conn.errorStream?.bufferedReader(Charsets.UTF_8)?.readText()
                    }.getOrNull().orEmpty()
                    val retryAfter = conn.getHeaderField("Retry-After")
                    safeDisconnect(conn)
                    val apiErr = AiError.classifyHttpError(code, err, retryAfter, providerName, modelId)
                    if (cont.isActive) cont.resumeWithException(apiErr)
                    return@execute
                }
                if (cont.isActive) cont.resume(conn) else safeDisconnect(conn)
            } catch (t: Throwable) {
                safeDisconnect(conn)
                if (cont.isActive) {
                    val mapped = if (t is CancellationException) t else AiError.classifyThrowable(t)
                    cont.resumeWithException(mapped)
                }
            }
        }
    }

    suspend fun readSse(conn: HttpURLConnection, onEvent: (eventName: String, data: String) -> Unit) =
        suspendCancellableCoroutine<Unit> { cont ->
            cont.invokeOnCancellation { disconnectAsync(conn) }
            streamExecutor.execute {
                try {
                    if (!cont.isActive) return@execute
                    BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                        var currentEvent = ""
                        while (cont.isActive) {
                            val line = reader.readLine() ?: break
                            if (!cont.isActive) break
                            when {
                                line.startsWith("event:") -> currentEvent = line.removePrefix("event:").trim()
                                line.startsWith("data:") -> {
                                    val payload = line.removePrefix("data:").trim()
                                    if (payload.isNotEmpty()) onEvent(currentEvent, payload)
                                }
                                line.isEmpty() -> currentEvent = ""
                            }
                        }
                    }
                    if (cont.isActive) cont.resume(Unit)
                } catch (t: Throwable) {
                    if (cont.isActive) {
                        val mapped = if (t is CancellationException) t else AiError.classifyThrowable(t)
                        cont.resumeWithException(mapped)
                    }
                } finally {
                    safeDisconnect(conn)
                }
            }
        }

    private fun disconnectAsync(conn: HttpURLConnection) {
        streamExecutor.execute { safeDisconnect(conn) }
    }

    private fun safeDisconnect(conn: HttpURLConnection) {
        try {
            conn.disconnect()
        } catch (_: Throwable) {
        }
    }
}
