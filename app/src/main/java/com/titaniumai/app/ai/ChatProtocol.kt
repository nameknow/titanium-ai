package com.titaniumai.app.ai

import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ReasoningEffort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

data class TokenUsage(
    val inputTokens: Int = 0,
    val outputTokens: Int = 0
) {
    fun merge(other: TokenUsage?): TokenUsage {
        if (other == null) return this
        return TokenUsage(
            inputTokens = if (other.inputTokens > 0) other.inputTokens else inputTokens,
            outputTokens = if (other.outputTokens > 0) other.outputTokens else outputTokens
        )
    }

    operator fun plus(other: TokenUsage): TokenUsage = TokenUsage(
        inputTokens = inputTokens + other.inputTokens,
        outputTokens = outputTokens + other.outputTokens
    )
}

data class ToolCallRequest(
    val id: String,
    val name: String,
    val argumentsJson: String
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
    val toolTurns: List<ToolTurnRecord> = emptyList()
)

interface ChatProtocol {
    suspend fun stream(
        request: ProtocolRequest,
        onChunk: (StreamChunk) -> Unit
    ): ProtocolStreamResult
}

internal object ProtocolHttp {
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

    suspend fun openSsePost(
        endpoint: String,
        body: String,
        providerName: String,
        modelId: String,
        configure: HttpURLConnection.() -> Unit
    ): HttpURLConnection {
        coroutineContext.ensureActive()
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 90_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "text/event-stream")
            configure()
        }
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause != null) safeDisconnect(conn)
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            coroutineContext.ensureActive()
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = runCatching {
                    conn.errorStream?.bufferedReader(Charsets.UTF_8)?.readText()
                }.getOrNull().orEmpty()
                val retryAfter = conn.getHeaderField("Retry-After")
                conn.disconnect()
                throw AiError.classifyHttpError(code, err, retryAfter, providerName, modelId)
            }
            return conn
        } catch (t: Throwable) {
            safeDisconnect(conn)
            if (t is CancellationException) throw t
            if (!coroutineContext.isActive) throw CancellationException("İstek iptal edildi", t)
            throw AiError.classifyThrowable(t)
        } finally {
            cancelHandle?.dispose()
        }
    }

    suspend fun readSse(conn: HttpURLConnection, onEvent: (eventName: String, data: String) -> Unit) {
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause != null) safeDisconnect(conn)
        }
        try {
            coroutineContext.ensureActive()
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                var currentEvent = ""
                while (true) {
                    coroutineContext.ensureActive()
                    val line = reader.readLine() ?: break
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
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            if (!coroutineContext.isActive) throw CancellationException("Akış iptal edildi", t)
            throw AiError.classifyThrowable(t)
        } finally {
            cancelHandle?.dispose()
            safeDisconnect(conn)
        }
    }

    private fun safeDisconnect(conn: HttpURLConnection) {
        try {
            conn.disconnect()
        } catch (_: Throwable) {
        }
    }
}
