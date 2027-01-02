package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.bool
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.agent.AgentBudgetConfig
import com.titaniumai.app.ai.trace.TraceStepType
import com.titaniumai.app.data.McpServerConfig
import com.titaniumai.app.data.McpTrustMode
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.CRC32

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
        return try {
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
        } catch (c: CancellationException) {
            throw c
        } catch (err: Throwable) {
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
        bearerToken: String = "",
        usedToolNames: MutableSet<String> = mutableSetOf()
    ): Pair<List<AppTool>, String?> {
        val discovery = discoverTools(server.endpointUrl, bearerToken)
        if (!discovery.success) {
            return emptyList<AppTool>() to "MCP (${server.name}): ${discovery.message}"
        }
        return buildAppToolsFromDiscovery(
            server = server,
            discovery = discovery,
            bearerToken = bearerToken,
            usedToolNames = usedToolNames
        ) to null
    }

    fun buildAppToolsFromDiscovery(
        server: McpServerConfig,
        discovery: McpDiscoveryResult,
        bearerToken: String = "",
        usedToolNames: MutableSet<String> = mutableSetOf(),
        initialSessionId: String? = discovery.sessionId,
        onSessionUpdated: (String) -> Unit = {}
    ): List<AppTool> {
        var activeSessionId = initialSessionId
        return discovery.tools.map { discovered ->
            val exposedName = buildUniqueToolName(server, discovered.remoteName, usedToolNames)
            val def = ToolDefinition(
                name = exposedName,
                description = "[MCP: ${server.name}] ${McpSchemaTrimmer.trimDescription(discovered.description, discovered.remoteName)}",
                inputSchemaJson = discovered.inputSchemaJson
            )
            val approvalMeta = ToolApprovalMeta(
                serverId = server.id,
                serverName = server.name,
                remoteToolName = discovered.remoteName,
                requiresApproval = server.trustMode == McpTrustMode.ASK_ALWAYS
            )
            val toolReadOnly = (server.trustMode == McpTrustMode.TRUSTED) && isReadOnlyToolName(discovered.remoteName)
            object : AppTool {
                override val isReadOnly: Boolean = toolReadOnly
                override val canReadPrivateData: Boolean = true
                override val traceType: TraceStepType = TraceStepType.MCP
                override val definition: ToolDefinition = def
                override val approvalMetadata: ToolApprovalMeta = approvalMeta
                override suspend fun execute(args: JsonObject): ToolExecutionResult {
                    val (result, updatedSession) = callTool(
                        endpointUrl = server.endpointUrl,
                        bearerToken = bearerToken,
                        sessionId = activeSessionId,
                        remoteToolName = discovered.remoteName,
                        arguments = args,
                        serverName = server.name
                    )
                    if (!updatedSession.isNullOrBlank()) {
                        activeSessionId = updatedSession
                        onSessionUpdated(updatedSession)
                    }
                    return result
                }
            }
        }
    }

    suspend fun initialize(endpointUrl: String, bearerToken: String = ""): String? {
        val params = buildJsonObject {
            put("protocolVersion", PROTOCOL_VERSION)
            put("capabilities", buildJsonObject {})
            put("clientInfo", buildJsonObject {
                put("name", "TitaniumAI")
                put("version", "5.1.0")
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
            val desc = McpSchemaTrimmer.trimDescription(item.str("description").orEmpty(), name)
            val schema = McpSchemaTrimmer.trimSchema(item.obj("inputSchema"))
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
                summary = "$serverName · $remoteToolName yanıtı okunamadı",
                isError = true, traceType = TraceStepType.MCP
            ) to resp.sessionId

        rpcObj.obj("error")?.let { err ->
            val msg = err.str("message") ?: "JSON-RPC hatası"
            return ToolExecutionResult(
                content = "MCP hatası ($serverName/$remoteToolName): $msg",
                summary = "$serverName · $remoteToolName hata: $msg",
                isError = true, traceType = TraceStepType.MCP
            ) to resp.sessionId
        }

        val resultObj = rpcObj.obj("result")
        val isErr = resultObj.bool("isError") == true
        val textParts = resultObj.arr("content")?.mapNotNull { partEl ->
            val p = partEl.asObj() ?: return@mapNotNull null
            p.str("text") ?: p.str("data")
        }.orEmpty()
        val combined = textParts.joinToString("\n").ifBlank { resultObj?.toString().orEmpty() }
            .take(AgentBudgetConfig.DEFAULT_MAX_SINGLE_OUTPUT_CHARS)
        return ToolExecutionResult(
            content = combined.ifBlank { "(Boş yanıt)" },
            summary = if (isErr) "$serverName · $remoteToolName hata döndürdü" else "$serverName · $remoteToolName tamamlandı",
            sources = listOf("MCP: $serverName / $remoteToolName"),
            isError = isErr, traceType = TraceStepType.MCP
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
        try {
            transport.post(endpointUrl, payload, buildHeaders(bearerToken, sessionId))
        } catch (c: CancellationException) {
            throw c
        } catch (_: Throwable) {
        }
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

    companion object {
        const val PROTOCOL_VERSION = "2025-03-26"
        const val MAX_TOOL_NAME_LENGTH = 64
        private val READ_ONLY_PREFIXES = listOf(
            "get", "list", "read", "search", "fetch", "find",
            "query", "describe", "inspect", "lookup", "show", "view", "check", "count", "resolve"
        )
        private val MUTATING_TOKENS = setOf(
            "write", "delete", "remove", "update", "create", "insert", "drop", "alter",
            "exec", "execute", "run", "post", "put", "patch", "send", "publish", "deploy",
            "modify", "edit", "set", "add", "push", "commit", "merge", "close", "archive",
            "revoke", "reset", "clear", "trigger", "start", "stop", "kill", "cancel", "approve", "reject"
        )

        internal fun isReadOnlyToolName(remoteName: String): Boolean {
            val tokens = remoteName.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
            if (tokens.isEmpty()) return false
            return tokens.first() in READ_ONLY_PREFIXES && tokens.none { it in MUTATING_TOKENS }
        }

        internal fun sanitizeSlug(raw: String): String =
            raw.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "srv" }

        internal fun shortServerTag(serverId: String): String {
            val crc = CRC32().apply { update(serverId.toByteArray(Charsets.UTF_8)) }.value
            return (crc and 0xFFFFL).toString(16).padStart(4, '0')
        }

        internal fun buildUniqueToolName(
            server: McpServerConfig,
            remoteName: String,
            usedNames: MutableSet<String>
        ): String {
            val tag = shortServerTag(server.id)
            val srvSlug = sanitizeSlug(server.name).take(14)
            val toolSlug = sanitizeSlug(remoteName)
            val prefix = "mcp_${srvSlug}_${tag}_"
            val maxToolPart = (MAX_TOOL_NAME_LENGTH - prefix.length).coerceAtLeast(4)
            val base = (prefix + toolSlug.take(maxToolPart)).take(MAX_TOOL_NAME_LENGTH)
            if (usedNames.add(base)) return base
            var counter = 2
            while (true) {
                val suffix = "_$counter"
                val candidate = base.take(MAX_TOOL_NAME_LENGTH - suffix.length) + suffix
                if (usedNames.add(candidate)) return candidate
                counter++
            }
        }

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
            if (!looksSse) return JsonSafe.parse(trimmed).asObj()
            var fallback: JsonObject? = null
            trimmed.replace("\r\n", "\n").split("\n").forEach { line ->
                if (line.startsWith("data:")) {
                    val data = line.removePrefix("data:").trim()
                    if (data.isNotEmpty() && data != "[DONE]") {
                        val parsed = JsonSafe.parse(data).asObj()
                        if (parsed != null) {
                            fallback = parsed
                            if (parsed.containsKey("result") || parsed.containsKey("error")) return parsed
                        }
                    }
                }
            }
            return fallback
        }
    }
}
