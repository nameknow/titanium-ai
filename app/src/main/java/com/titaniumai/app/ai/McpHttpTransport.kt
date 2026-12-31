package com.titaniumai.app.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

data class McpHttpResponse(
    val statusCode: Int,
    val contentType: String,
    val body: String,
    val sessionId: String?
)

interface McpHttpTransport {
    suspend fun post(
        url: String,
        body: String,
        headers: Map<String, String>
    ): McpHttpResponse
}

class DefaultMcpHttpTransport(
    private val maxResponseBytes: Int = MAX_RESPONSE_BYTES
) : McpHttpTransport {
    override suspend fun post(
        url: String,
        body: String,
        headers: Map<String, String>
    ): McpHttpResponse = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 30_000
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause != null) {
                try { conn.disconnect() } catch (_: Throwable) {}
            }
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            coroutineContext.ensureActive()
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = if (stream != null) readBoundedUtf8(stream, maxResponseBytes) else ""
            McpHttpResponse(
                statusCode = code,
                contentType = conn.contentType.orEmpty(),
                body = text,
                sessionId = conn.getHeaderField("Mcp-Session-Id")
                    ?: conn.getHeaderField("mcp-session-id")
            )
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            if (!coroutineContext.isActive) throw CancellationException("MCP isteği iptal edildi", t)
            throw t
        } finally {
            cancelHandle?.dispose()
            try { conn.disconnect() } catch (_: Throwable) {}
        }
    }

    companion object {
        const val MAX_RESPONSE_BYTES: Int = 1024 * 1024

        internal fun readBoundedUtf8(input: InputStream, maxBytes: Int = MAX_RESPONSE_BYTES): String {
            input.use { stream ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) {
                        throw IllegalStateException("MCP sunucu yanıtı 1 MB sınırını aştı.")
                    }
                    out.write(buf, 0, read)
                }
                return out.toString(Charsets.UTF_8.name())
            }
        }
    }
}
