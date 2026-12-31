package com.titaniumai.app

import com.titaniumai.app.ai.JsonSafe
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.int
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.McpHttpResponse
import com.titaniumai.app.ai.McpHttpTransport
import com.titaniumai.app.ai.McpJsonRpcClient
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class McpJsonRpcClientTest {

    @Test
    fun buildJsonRpcRequestProducesValidEnvelope() {
        val raw = McpJsonRpcClient.buildJsonRpcRequest(
            id = 7,
            method = "tools/list",
            params = buildJsonObject { put("cursor", "abc") }
        )
        val obj = JsonSafe.parse(raw).asObj()
        assertNotNull(obj)
        assertEquals("2.0", obj.str("jsonrpc"))
        assertEquals(7, obj.int("id"))
        assertEquals("tools/list", obj.str("method"))
        assertEquals("abc", obj.obj("params").str("cursor"))
    }

    @Test
    fun parseJsonRpcPayloadHandlesPlainJsonAndSseStreams() {
        val direct = McpJsonRpcClient.parseJsonRpcPayload(
            rawBody = """{"jsonrpc":"2.0","id":1,"result":{"tools":[]}}""",
            contentType = "application/json"
        )
        assertNotNull(direct.obj("result"))

        val sseBody = """
            event: message
            data: {"jsonrpc":"2.0","method":"notifications/progress"}

            event: message
            data: {"jsonrpc":"2.0","id":2,"result":{"content":[{"type":"text","text":"tamam"}]}}
        """.trimIndent()
        val fromSse = McpJsonRpcClient.parseJsonRpcPayload(sseBody, "text/event-stream")
        assertEquals(2, fromSse.int("id"))
        assertNotNull(fromSse.obj("result"))
    }

    @Test
    fun discoverAndCallToolPropagatesSessionAndBearerToken() = runTest {
        val capturedHeaders = mutableListOf<Map<String, String>>()
        val transport = object : McpHttpTransport {
            override suspend fun post(
                url: String,
                body: String,
                headers: Map<String, String>
            ): McpHttpResponse {
                capturedHeaders.add(headers)
                val method = JsonSafe.parse(body).asObj().str("method")
                return when (method) {
                    "initialize" -> McpHttpResponse(
                        statusCode = 200,
                        contentType = "application/json",
                        body = """{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2025-03-26"}}""",
                        sessionId = "sess-42"
                    )
                    "notifications/initialized" -> McpHttpResponse(202, "application/json", "", "sess-42")
                    "tools/list" -> McpHttpResponse(
                        statusCode = 200,
                        contentType = "text/event-stream",
                        body = "event: message\ndata: {\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{\"tools\":[{\"name\":\"lookup\",\"description\":\"Ara\",\"inputSchema\":{\"type\":\"object\"}}]}}\n\n",
                        sessionId = "sess-42"
                    )
                    "tools/call" -> McpHttpResponse(
                        statusCode = 200,
                        contentType = "application/json",
                        body = """{"jsonrpc":"2.0","id":3,"result":{"content":[{"type":"text","text":"Sonuç 99"}],"isError":false}}""",
                        sessionId = "sess-42"
                    )
                    else -> McpHttpResponse(404, "application/json", "", null)
                }
            }
        }

        val client = McpJsonRpcClient(transport)
        val discovery = client.discoverTools("https://mcp.example.com/mcp", "secret-token")
        assertTrue(discovery.success)
        assertEquals("sess-42", discovery.sessionId)
        assertEquals(1, discovery.tools.size)
        assertEquals("lookup", discovery.tools.first().remoteName)
        assertEquals("Bearer secret-token", capturedHeaders.first()["Authorization"])
        assertEquals("sess-42", capturedHeaders.last()["Mcp-Session-Id"])

        val (execResult, _) = client.callTool(
            endpointUrl = "https://mcp.example.com/mcp",
            bearerToken = "secret-token",
            sessionId = discovery.sessionId,
            remoteToolName = "lookup",
            arguments = buildJsonObject { put("q", "kotlin") },
            serverName = "TestMCP"
        )
        assertFalse(execResult.isError)
        assertEquals("Sonuç 99", execResult.content)
    }
}
