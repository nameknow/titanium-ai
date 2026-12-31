package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.bool
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.data.McpServerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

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

class DefaultMcpHttpTransport : McpHttpTransport {
    override suspend fun post(
        url: String,
        body: String,
        headers: Map<String, String>
    ): McpHttpResponse = withContext(Dispatchers.IO) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 30_000
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = runCatching {
                stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull().orEmpty()
            McpHttpResponse(
                statusCode = code,
                contentType = conn.contentType.orEmpty(),
                body = text,
                sessionId = conn.getHeaderField("Mcp-Session-Id")
                    ?: conn.getHeaderField("mcp-session-id")
            )
        } finally {
            conn.disconnect()
        }
    }
}

data class McpDiscoveredTool(
    val remoteName: String,
    val description: String,
    val inputSchemaJson: String
)

data class McpDiscoveryResult(
    val success: Boolean,
    val tools: List<McpDiscoveredTool> = emptyList(),
    val sessionId: String? = null,
    val latencyMs: Long = 0L,
    val message: String
)

class McpJsonRpcClient(
    private val transport: McpHttpTransport = DefaultMcpHttpTransport()
) {
    private val requestId = AtomicInteger(1)

    suspend fun discoverTools(
        endpointUrl: String,
        bearerToken: String = ""
    ): McpDiscoveryResult {
        val started = System.currentTimeMillis()
        return runCatching {
            val sessionId = initialize(endpointUrl, bearerToken)
            sendInitializedNotification(endpointUrl, bearerToken, sessionId)
            val tools = listTools(endpointUrl, bearerToken, sessionId)
            val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            McpDiscoveryResult(
                success = true,
                tools = tools,
                sessionId = sessionId,
                latencyMs = elapsed,
                message = "Bağlandı (${elapsed} ms · ${tools.size} araç keşfedildi)"
            )
        }.getOrElse { err ->
            val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            McpDiscoveryResult(
                success = false,
                latencyMs = elapsed,
                message = err.message?.ifBlank { null } ?: "MCP sunucusuna bağlanılamadı."
            )
        }
    }

    suspend fun buildAppTools(
        server: McpServerConfig,
        bearerToken: String = ""
    ): Pair<List<AppTool>, String?> {
        val discovery = discoverTools(server.endpointUrl, bearerToken)
        if (!discovery.success) {
            return emptyList<AppTool>() to "MCP (${server.name}): ${discovery.message}"
        }
        val prefix = sanitizePrefix(server.name)
        var activeSessionId = discovery.sessionId
        val appTools = discovery.tools.map { discovered ->
            val exposedName = "mcp_${prefix}_${sanitizePrefix(discovered.remoteName)}".take(64)
            val def = ToolDefinition(
                name = exposedName,
                description = "[MCP: ${server.name}] ${discovered.description.ifBlank { discovered.remoteName }}",
                inputSchemaJson = discovered.inputSchemaJson
            )
            object : AppTool {
                override val definition: ToolDefinition = def
                override suspend fun execute(args: JsonObject): ToolExecutionResult {
                    val (result, updatedSession) = callTool(
                        endpointUrl = server.endpointUrl,
                        bearerToken = bearerToken,
                        sessionId = activeSessionId,
                        remoteToolName = discovered.remoteName,
                        arguments = args,
                        serverName = server.name
                    )
                    if (!updatedSession.isNullOrBlank()) activeSessionId = updatedSession
                    return result
                }
            }
        }
        return appTools to null
    }

    suspend fun initialize(endpointUrl: String, bearerToken: String = ""): String? {
        val params = buildJsonObject {
            put("protocolVersion", PROTOCOL_VERSION)
            put("capabilities", buildJsonObject {})
            put("clientInfo", buildJsonObject {
                put("name", "TitaniumAI")
                put("version", "3.0.0")
            })
        }
        val resp = sendRpc(endpointUrl, bearerToken, null, "initialize", params)
        val rpcObj = parseJsonRpcPayload(resp.body, resp.contentType)
            ?: throw IllegalStateException("MCP initialize yanıtı ayrıştırılamadı.")
        rpcObj.obj("error")?.let { err ->
            throw IllegalStateException(err.str("message") ?: "MCP initialize reddedildi.")
        }
        return resp.sessionId
    }

    suspend fun listTools(
        endpointUrl: String,
        bearerToken: String = "",
        sessionId: String? = null
    ): List<McpDiscoveredTool> {
        val resp = sendRpc(endpointUrl, bearerToken, sessionId, "tools/list", buildJsonObject {})
        val rpcObj = parseJsonRpcPayload(resp.body, resp.contentType)
            ?: throw IllegalStateException("MCP tools/list yanıtı ayrıştırılamadı.")
        rpcObj.obj("error")?.let { err ->
            throw IllegalStateException(err.str("message") ?: "MCP tools/list hatası.")
        }
        val toolsArr = rpcObj.obj("result").arr("tools") ?: return emptyList()
        return toolsArr.mapNotNull { el ->
            val item = el.asObj() ?: return@mapNotNull null
            val name = item.str("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val desc = item.str("description").orEmpty()
            val schema = item.obj("inputSchema")?.toString() ?: """{"type":"object","properties":{}}"""
            McpDiscoveredTool(name, desc, schema)
        }
    }

    suspend fun callTool(
        endpointUrl: String,
        bearerToken: String = "",
        sessionId: String? = null,
        remoteToolName: String,
        arguments: JsonObject,
        serverName: String = "MCP"
    ): Pair<ToolExecutionResult, String?> {
        val params = buildJsonObject {
            put("name", remoteToolName)
            put("arguments", arguments)
        }
        val resp = sendRpc(endpointUrl, bearerToken, sessionId, "tools/call", params)
        val rpcObj = parseJsonRpcPayload(resp.body, resp.contentType)
            ?: return ToolExecutionResult(
                content = "MCP sunucusu ($serverName) geçersiz yanıt döndürdü.",
                summary = "$serverName/$remoteToolName yanıtı okunamadı",
                isError = true
            ) to resp.sessionId

        rpcObj.obj("error")?.let { err ->
            val msg = err.str("message") ?: "JSON-RPC hatası"
            return ToolExecutionResult(
                content = "MCP hatası ($serverName/$remoteToolName): $msg",
                summary = "$serverName/$remoteToolName hata: $msg",
                isError = true
            ) to resp.sessionId
        }

        val resultObj = rpcObj.obj("result")
        val isErr = resultObj.bool("isError") == true
        val textParts = resultObj.arr("content")?.mapNotNull { partEl ->
            val p = partEl.asObj() ?: return@mapNotNull null
            p.str("text") ?: p.str("data")
        }.orEmpty()
        val combined = textParts.joinToString("\n").ifBlank { resultObj?.toString().orEmpty() }.take(16_000)
        return ToolExecutionResult(
            content = combined.ifBlank { "(Boş yanıt)" },
            summary = if (isErr) "$serverName/$remoteToolName hata döndürdü" else "$serverName/$remoteToolName tamamlandı",
            sources = listOf("MCP: $serverName / $remoteToolName"),
            isError = isErr
        ) to resp.sessionId
    }

    private suspend fun sendInitializedNotification(
        endpointUrl: String,
        bearerToken: String,
        sessionId: String?
    ) {
        val payload = buildJsonObject {
            put("jsonrpc", "2.0")
            put("method", "notifications/initialized")
        }.toString()
        runCatching {
            transport.post(endpointUrl, payload, buildHeaders(bearerToken, sessionId))
        }.getOrNull()
    }

    private suspend fun sendRpc(
        endpointUrl: String,
        bearerToken: String,
        sessionId: String?,
        method: String,
        params: JsonObject?
    ): McpHttpResponse {
        val cleanUrl = endpointUrl.trim()
        if (cleanUrl.isBlank()) throw IllegalStateException("MCP sunucu URL adresi boş.")
        val body = buildJsonRpcRequest(requestId.getAndIncrement(), method, params)
        val resp = transport.post(cleanUrl, body, buildHeaders(bearerToken, sessionId))
        if (resp.statusCode !in 200..299) {
            val detail = AiError.extractErrorDetail(resp.body)
            val msg = when (resp.statusCode) {
                401, 403 -> "MCP yetkilendirme hatası (HTTP ${resp.statusCode}). Bearer Token gerekli veya geçersiz."
                404 -> "MCP endpoint bulunamadı (HTTP 404). URL adresini kontrol edin."
                else -> detail.ifBlank { "HTTP ${resp.statusCode} hatası." }
            }
            throw IllegalStateException(msg)
        }
        return resp
    }

    private fun buildHeaders(bearerToken: String, sessionId: String?): Map<String, String> = buildMap {
        put("Content-Type", "application/json")
        put("Accept", "application/json, text/event-stream")
        if (bearerToken.isNotBlank()) put("Authorization", "Bearer ${bearerToken.trim()}")
        if (!sessionId.isNullOrBlank()) put("Mcp-Session-Id", sessionId)
    }

    private fun sanitizePrefix(raw: String): String =
        raw.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "server" }

    companion object {
        const val PROTOCOL_VERSION = "2025-03-26"

        fun buildJsonRpcRequest(id: Int, method: String, params: JsonObject? = null): String = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", method)
            if (params != null) put("params", params)
        }.toString()

        fun parseJsonRpcPayload(rawBody: String, contentType: String = ""): JsonObject? {
            val trimmed = rawBody.trim()
            if (trimmed.isEmpty()) return null
            val looksSse = contentType.contains("text/event-stream", ignoreCase = true) ||
                trimmed.startsWith("event:") ||
                trimmed.startsWith("data:")
            if (!looksSse) {
                return JsonSafe.parse(trimmed).asObj()
            }
            var fallback: JsonObject? = null
            trimmed.replace("\r\n", "\n").split("\n").forEach { line ->
                if (line.startsWith("data:")) {
                    val data = line.removePrefix("data:").trim()
                    if (data.isNotEmpty() && data != "[DONE]") {
                        val parsed = JsonSafe.parse(data).asObj()
                        if (parsed != null) {
                            fallback = parsed
                            if (parsed.containsKey("result") || parsed.containsKey("error")) {
                                return parsed
                            }
                        }
                    }
                }
            }
            return fallback
        }
    }
}
