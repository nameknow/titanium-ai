package com.titaniumai.app

import com.sun.net.httpserver.HttpServer
import com.titaniumai.app.ai.AgentLoop
import com.titaniumai.app.ai.DefaultMcpHttpTransport
import com.titaniumai.app.ai.JsonSafe
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.McpHttpResponse
import com.titaniumai.app.ai.McpHttpTransport
import com.titaniumai.app.ai.McpJsonRpcClient
import com.titaniumai.app.ai.McpSessionManager
import com.titaniumai.app.ai.ProtocolStreamResult
import com.titaniumai.app.ai.ToolApprovalDecision
import com.titaniumai.app.ai.ToolCallRequest
import com.titaniumai.app.data.McpServerConfig
import com.titaniumai.app.data.McpTrustMode
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

class McpSessionAndCollisionTest {

    private fun fakeTransport(
        initCounter: AtomicInteger,
        listCounter: AtomicInteger,
        callCounter: AtomicInteger = AtomicInteger(0),
        serverTag: String,
        toolNames: List<String> = listOf("search")
    ): McpHttpTransport = object : McpHttpTransport {
        override suspend fun post(
            url: String,
            body: String,
            headers: Map<String, String>
        ): McpHttpResponse {
            val req = JsonSafe.parse(body).asObj()
            val method = req.str("method")
            return when (method) {
                "initialize" -> {
                    val count = initCounter.incrementAndGet()
                    McpHttpResponse(
                        statusCode = 200,
                        contentType = "application/json",
                        body = """{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2025-03-26"}}""",
                        sessionId = "sess-$serverTag-$count"
                    )
                }
                "notifications/initialized" -> McpHttpResponse(202, "application/json", "", headers["Mcp-Session-Id"])
                "tools/list" -> {
                    listCounter.incrementAndGet()
                    val toolsJson = toolNames.joinToString(",") { name ->
                        """{"name":"$name","description":"$serverTag $name","inputSchema":{"type":"object","properties":{"q":{"type":"string"}}}}"""
                    }
                    McpHttpResponse(
                        statusCode = 200,
                        contentType = "application/json",
                        body = """{"jsonrpc":"2.0","id":2,"result":{"tools":[$toolsJson]}}""",
                        sessionId = headers["Mcp-Session-Id"]
                    )
                }
                "tools/call" -> {
                    callCounter.incrementAndGet()
                    val sid = headers["Mcp-Session-Id"].orEmpty()
                    McpHttpResponse(
                        statusCode = 200,
                        contentType = "application/json",
                        body = """{"jsonrpc":"2.0","id":3,"result":{"content":[{"type":"text","text":"from:$serverTag:$sid"}],"isError":false}}""",
                        sessionId = sid
                    )
                }
                else -> McpHttpResponse(404, "application/json", "", null)
            }
        }
    }

    @Test
    fun identicallyNamedToolsFromTwoServersNeverCollideAndRespect64CharLimit() = runTest {
        val longName = "very_long_remote_tool_name_that_exceeds_sixty_four_characters_easily_v1"
        val initA = AtomicInteger(); val listA = AtomicInteger()
        val initB = AtomicInteger(); val listB = AtomicInteger()

        val clientA = McpJsonRpcClient(fakeTransport(initA, listA, serverTag = "alpha", toolNames = listOf("search", longName, "foo-bar", "foo_bar")))
        val clientB = McpJsonRpcClient(fakeTransport(initB, listB, serverTag = "beta", toolNames = listOf("search", longName)))

        val serverA = McpServerConfig(id = "srv-id-alpha", name = "Docs", endpointUrl = "https://a.example/mcp", trustMode = McpTrustMode.TRUSTED)
        val serverB = McpServerConfig(id = "srv-id-beta", name = "Docs", endpointUrl = "https://b.example/mcp", trustMode = McpTrustMode.TRUSTED)

        val sharedNames = mutableSetOf<String>()
        val (toolsA, errA) = McpSessionManager(clientA).buildAppTools(serverA, usedToolNames = sharedNames)
        val (toolsB, errB) = McpSessionManager(clientB).buildAppTools(serverB, usedToolNames = sharedNames)

        assertEquals(null, errA)
        assertEquals(null, errB)
        val allTools = toolsA + toolsB
        val exposedNames = allTools.map { it.definition.name }
        assertEquals("All exposed tool names must be unique", exposedNames.size, exposedNames.toSet().size)
        assertTrue("Every tool name must be <= 64 chars", exposedNames.all { it.length <= McpJsonRpcClient.MAX_TOOL_NAME_LENGTH })
        assertNotEquals(toolsA[0].definition.name, toolsB[0].definition.name)

        // AgentLoop routes calls cleanly to both alpha and beta without silent overwrite
        var step = 0
        var outputs = listOf<String>()
        AgentLoop().run(
            tools = listOf(toolsA[0], toolsB[0]),
            onChunk = {},
            onTraceUpdate = {}
        ) { _, turns, _ ->
            step++
            if (step == 1) {
                ProtocolStreamResult(
                    "", "",
                    toolCalls = listOf(
                        ToolCallRequest("c1", toolsA[0].definition.name, """{"q":"1"}"""),
                        ToolCallRequest("c2", toolsB[0].definition.name, """{"q":"2"}""")
                    )
                )
            } else {
                outputs = turns.single().results.map { it.content }
                ProtocolStreamResult("Bitti", "")
            }
        }
        assertEquals(listOf("from:alpha:sess-alpha-1", "from:beta:sess-beta-1"), outputs)
    }

    @Test
    fun sessionManagerCachesDiscoveryAcrossTurnsAndRefreshesOnDemand() = runTest {
        val initCount = AtomicInteger()
        val listCount = AtomicInteger()
        val callCount = AtomicInteger()
        val manager = McpSessionManager(McpJsonRpcClient(fakeTransport(initCount, listCount, callCount, serverTag = "cached")))
        val server = McpServerConfig(id = "srv-cache", name = "CacheSrv", endpointUrl = "https://cache.example/mcp", trustMode = McpTrustMode.TRUSTED)

        val (tools1, _) = manager.buildAppTools(server, bearerToken = "tok-1")
        val (tools2, _) = manager.buildAppTools(server, bearerToken = "tok-1")
        val (tools3, _) = manager.buildAppTools(server, bearerToken = "tok-1")
        assertEquals(1, initCount.get())
        assertEquals(1, listCount.get())

        val execRes = tools2.single().execute(buildJsonObject {})
        assertEquals("from:cached:sess-cached-1", execRes.content)
        assertEquals(1, callCount.get())
        assertEquals(tools1.single().definition.name, tools3.single().definition.name)

        // Manual refresh triggers fresh initialize + tools/list
        val refreshed = manager.refresh(server, bearerToken = "tok-1")
        assertTrue(refreshed.success)
        assertEquals(2, initCount.get())
        assertEquals(2, listCount.get())

        // Changing bearer token forces rediscovery automatically
        manager.buildAppTools(server, bearerToken = "tok-2")
        assertEquals(3, initCount.get())
        assertEquals(3, listCount.get())
    }

    @Test
    fun boundedTransportEnforces1MbResponseCap() = runBlocking {
        val exact1Mb = ByteArray(DefaultMcpHttpTransport.MAX_RESPONSE_BYTES) { 'a'.code.toByte() }
        val okText = DefaultMcpHttpTransport.readBoundedUtf8(ByteArrayInputStream(exact1Mb))
        assertEquals(DefaultMcpHttpTransport.MAX_RESPONSE_BYTES, okText.length)

        val over1Mb = ByteArray(DefaultMcpHttpTransport.MAX_RESPONSE_BYTES + 1) { 'b'.code.toByte() }
        val err = runCatching {
            DefaultMcpHttpTransport.readBoundedUtf8(ByteArrayInputStream(over1Mb))
        }.exceptionOrNull()
        assertTrue(err is IllegalStateException)
        assertTrue(err!!.message!!.contains("1 MB"))

        // Also verify end-to-end HTTP bounded read with a small custom cap
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/mcp") { ex ->
            val reqBytes = ex.requestBody.use { it.readBytes() }
            assertTrue(reqBytes.isNotEmpty())
            val payload = "x".repeat(2048).toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }
        server.start()
        try {
            val transport = DefaultMcpHttpTransport(maxResponseBytes = 512)
            val httpErr = runCatching {
                transport.post("http://127.0.0.1:${server.address.port}/mcp", "{}", emptyMap())
            }.exceptionOrNull()
            assertTrue(httpErr is IllegalStateException)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun trustPolicyEnforcesAskAlwaysApprovalAndTrustedBypass() = runTest {
        val initT = AtomicInteger(); val listT = AtomicInteger(); val callT = AtomicInteger()
        val initA = AtomicInteger(); val listA = AtomicInteger(); val callA = AtomicInteger()

        val trustedSrv = McpServerConfig(id = "s-trust", name = "TrustedSrv", endpointUrl = "https://t.example/mcp", trustMode = McpTrustMode.TRUSTED)
        val askSrv = McpServerConfig(id = "s-ask", name = "AskSrv", endpointUrl = "https://a.example/mcp", trustMode = McpTrustMode.ASK_ALWAYS)

        val (trustedTools, _) = McpSessionManager(McpJsonRpcClient(fakeTransport(initT, listT, callT, "trusted"))).buildAppTools(trustedSrv)
        val (askTools, _) = McpSessionManager(McpJsonRpcClient(fakeTransport(initA, listA, callA, "ask", listOf("read", "write")))).buildAppTools(askSrv)

        // 1) TRUSTED server never triggers approval prompt
        var promptCount = 0
        var step = 0
        AgentLoop().run(
            tools = trustedTools,
            onApprovalRequired = { promptCount++; ToolApprovalDecision.DENY },
            onChunk = {},
            onTraceUpdate = {}
        ) { _, _, _ ->
            step++
            if (step == 1) ProtocolStreamResult("", "", toolCalls = listOf(ToolCallRequest("c1", trustedTools.single().definition.name, "{}")))
            else ProtocolStreamResult("ok", "")
        }
        assertEquals(0, promptCount)
        assertEquals(1, callT.get())

        // 2) ASK_ALWAYS + DENY blocks execution and notifies model with isError = true
        step = 0
        var deniedOutputIsError = false
        AgentLoop().run(
            tools = askTools,
            onApprovalRequired = { promptCount++; ToolApprovalDecision.DENY },
            onChunk = {},
            onTraceUpdate = {}
        ) { _, turns, _ ->
            step++
            if (step == 1) ProtocolStreamResult("", "", toolCalls = listOf(ToolCallRequest("c1", askTools[0].definition.name, "{}")))
            else {
                deniedOutputIsError = turns.single().results.single().isError
                ProtocolStreamResult("reddedildi", "")
            }
        }
        assertEquals(1, promptCount)
        assertEquals(0, callA.get())
        assertTrue(deniedOutputIsError)

        // 3) ASK_ALWAYS + TRUST_SERVER prompts once and skips prompt for second tool on same server
        promptCount = 0
        step = 0
        AgentLoop().run(
            tools = askTools,
            onApprovalRequired = { promptCount++; ToolApprovalDecision.TRUST_SERVER },
            onChunk = {},
            onTraceUpdate = {}
        ) { _, turns, _ ->
            step++
            when (step) {
                1 -> ProtocolStreamResult("", "", toolCalls = listOf(ToolCallRequest("c1", askTools[0].definition.name, "{}")))
                2 -> ProtocolStreamResult("", "", toolCalls = listOf(ToolCallRequest("c2", askTools[1].definition.name, "{}")))
                else -> {
                    assertFalse(turns.last().results.single().isError)
                    ProtocolStreamResult("onaylı", "")
                }
            }
        }
        assertEquals(1, promptCount)
        assertEquals(2, callA.get())
    }
}
