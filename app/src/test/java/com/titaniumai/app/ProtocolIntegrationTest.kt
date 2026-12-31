package com.titaniumai.app

import com.sun.net.httpserver.HttpServer
import com.titaniumai.app.ai.AnthropicProtocol
import com.titaniumai.app.ai.GeminiProtocol
import com.titaniumai.app.ai.JsonSafe
import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.OpenAiProtocol
import com.titaniumai.app.ai.ProtocolRequest
import com.titaniumai.app.ai.ThinkingBlock
import com.titaniumai.app.ai.ToolCallOutput
import com.titaniumai.app.ai.ToolCallRequest
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolTurnRecord
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.ReasoningEffort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class ProtocolIntegrationTest {

    private fun startServer(handler: (com.sun.net.httpserver.HttpExchange) -> Unit): Pair<HttpServer, String> {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newCachedThreadPool()
        server.createContext("/") { ex -> handler(ex) }
        server.start()
        return server to "http://127.0.0.1:${server.address.port}"
    }

    @Test
    fun openAiStreamsReasoningContentToolCallsAndDetectsLengthTruncation() = runBlocking {
        val capturedAuth = AtomicReference<String>()
        val sse = listOf(
            """data: {"choices":[{"delta":{"reasoning_content":"Planlıyorum..."}}]}""",
            """data: {"choices":[{"delta":{"content":"Merhaba "}}]}""",
            """data: {"choices":[{"delta":{"content":"dünya","tool_calls":[{"index":0,"id":"call_1","function":{"name":"web_search","arguments":"{\"query\":"}}]}}]}""",
            """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"kotlin\"}"}}]},"finish_reason":"length"}]}""",
            """data: {"usage":{"prompt_tokens":120,"completion_tokens":45}}""",
            """data: [DONE]"""
        ).joinToString("\n\n") + "\n\n"

        val (server, baseUrl) = startServer { ex ->
            capturedAuth.set(ex.requestHeaders.getFirst("Authorization"))
            val ignored = ex.requestBody.readBytes()
            assertTrue(ignored.isNotEmpty())
            val bytes = sse.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=utf-8")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        try {
            val model = ModelSpec("openai/gpt-6.2-sol", "GPT", ProviderId.OPENAI, supportsReasoning = true)
            val result = OpenAiProtocol().stream(
                ProtocolRequest(
                    baseUrl = baseUrl,
                    apiKey = "sk-test-123",
                    model = model,
                    history = listOf(ChatMessage(sessionId = "s1", role = MessageRole.USER, content = "Selam")),
                    systemPrompt = "Kısa yaz.",
                    effort = ReasoningEffort.MEDIUM,
                    attachmentsByMessageId = emptyMap()
                )
            ) {}

            assertEquals("Bearer sk-test-123", capturedAuth.get())
            assertEquals("Planlıyorum...", result.thinking)
            assertEquals("Merhaba dünya", result.text)
            assertTrue(result.isTruncated)
            assertEquals("length", result.stopReason)
            assertEquals(120, result.usage.inputTokens)
            assertEquals(45, result.usage.outputTokens)
            assertEquals(1, result.toolCalls.size)
            assertEquals("web_search", result.toolCalls.single().name)
            assertEquals("""{"query":"kotlin"}""", result.toolCalls.single().argumentsJson)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun geminiUsesApiKeyHeaderSanitizesNestedSchemasAndDetectsMaxTokens() = runBlocking {
        val capturedUri = AtomicReference<String>()
        val capturedKeyHeader = AtomicReference<String>()
        val capturedBody = AtomicReference<String>()
        val sse = listOf(
            """data: {"candidates":[{"content":{"parts":[{"text":"Düşünce adımı","thought":true},{"text":"Kısmi yanıt"}]}}]}""",
            """data: {"candidates":[{"finishReason":"MAX_TOKENS","content":{"parts":[{"text":" devam"}]}}],"usageMetadata":{"promptTokenCount":80,"candidatesTokenCount":30,"thoughtsTokenCount":12}}"""
        ).joinToString("\n\n") + "\n\n"

        val (server, baseUrl) = startServer { ex ->
            capturedUri.set(ex.requestURI.toString())
            capturedKeyHeader.set(ex.requestHeaders.getFirst("x-goog-api-key"))
            capturedBody.set(ex.requestBody.readBytes().toString(Charsets.UTF_8))
            val bytes = sse.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=utf-8")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        try {
            val nestedTool = ToolDefinition(
                name = "query_db",
                description = "Sorgular",
                inputSchemaJson = """
                    {
                      "${'$'}schema": "https://json-schema.org/draft/2020-12/schema",
                      "type": "object",
                      "additionalProperties": false,
                      "properties": {
                        "filter": {
                          "type": "object",
                          "additionalProperties": false,
                          "examples": [{"k":"v"}],
                          "properties": {
                            "tags": {
                              "type": "array",
                              "items": {
                                "type": "object",
                                "${'$'}id": "tag-item",
                                "additionalProperties": false,
                                "properties": { "name": { "type": "string" } }
                              }
                            }
                          }
                        }
                      }
                    }
                """.trimIndent()
            )
            val model = ModelSpec("gemini-3.8-flash", "Gemini", ProviderId.GEMINI, supportsReasoning = true)
            val result = GeminiProtocol().stream(
                ProtocolRequest(
                    baseUrl = baseUrl,
                    apiKey = "AIza-header-secret",
                    model = model,
                    history = listOf(ChatMessage(sessionId = "s1", role = MessageRole.USER, content = "Test")),
                    systemPrompt = "Sys",
                    effort = ReasoningEffort.LOW,
                    attachmentsByMessageId = emptyMap(),
                    tools = listOf(nestedTool)
                )
            ) {}

            assertEquals("AIza-header-secret", capturedKeyHeader.get())
            assertFalse(capturedUri.get().contains("key="))
            assertTrue(capturedUri.get().contains("alt=sse"))

            val reqRoot = JsonSafe.parse(capturedBody.get()).asObj()
            val params = reqRoot.arr("tools")?.firstOrNull().asObj()
                .arr("functionDeclarations")?.firstOrNull().asObj()
                .obj("parameters")
            assertNotNull(params)
            val paramsStr = params.toString()
            assertFalse(paramsStr.contains("\$schema"))
            assertFalse(paramsStr.contains("additionalProperties"))
            assertFalse(paramsStr.contains("examples"))
            assertFalse(paramsStr.contains("\$id"))
            val itemsObj = params.obj("properties").obj("filter").obj("properties").obj("tags").obj("items")
            assertEquals("object", itemsObj.str("type"))
            assertEquals("string", itemsObj.obj("properties").obj("name").str("type"))

            assertEquals("Düşünce adımı", result.thinking)
            assertEquals("Kısmi yanıt devam", result.text)
            assertTrue(result.isTruncated)
            assertEquals("MAX_TOKENS", result.stopReason)
            assertEquals(80, result.usage.inputTokens)
            assertEquals(42, result.usage.outputTokens)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun anthropicPreservesThinkingBlocksAcrossToolTurnsAndDetectsMaxTokens() = runBlocking {
        val capturedBodies = mutableListOf<String>()
        val step1Sse = listOf(
            """data: {"type":"message_start","message":{"usage":{"input_tokens":150}}}""",
            """data: {"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":""}}""",
            """data: {"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"Derin analiz"}}""",
            """data: {"type":"content_block_delta","index":0,"delta":{"type":"signature_delta","signature":"sig_part_1"}}""",
            """data: {"type":"content_block_delta","index":0,"delta":{"type":"signature_delta","signature":"_part_2"}}""",
            """data: {"type":"content_block_start","index":1,"content_block":{"type":"redacted_thinking","data":"enc_blob_xyz"}}""",
            """data: {"type":"content_block_start","index":2,"content_block":{"type":"tool_use","id":"toolu_1","name":"lookup"}}""",
            """data: {"type":"content_block_delta","index":2,"delta":{"type":"input_json_delta","partial_json":"{\"q\":\"abc\"}"}}""",
            """data: {"type":"message_delta","delta":{"stop_reason":"tool_use"},"usage":{"output_tokens":60}}"""
        ).joinToString("\n\n") + "\n\n"

        val step2Sse = listOf(
            """data: {"type":"message_start","message":{"usage":{"input_tokens":220}}}""",
            """data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Uzun yanıt kesildi"}}""",
            """data: {"type":"message_delta","delta":{"stop_reason":"max_tokens"},"usage":{"output_tokens":4096}}"""
        ).joinToString("\n\n") + "\n\n"

        val (server, baseUrl) = startServer { ex ->
            val bodyStr = ex.requestBody.readBytes().toString(Charsets.UTF_8)
            synchronized(capturedBodies) { capturedBodies.add(bodyStr) }
            val respSse = if (capturedBodies.size == 1) step1Sse else step2Sse
            val bytes = respSse.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=utf-8")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        try {
            val protocol = AnthropicProtocol()
            val model = ModelSpec("claude-sonnet-5-6", "Claude", ProviderId.ANTHROPIC, supportsReasoning = true)
            val history = listOf(ChatMessage(sessionId = "s1", role = MessageRole.USER, content = "Ara"))

            val step1 = protocol.stream(
                ProtocolRequest(baseUrl, "sk-ant-key", model, history, "Sys", ReasoningEffort.MEDIUM, emptyMap())
            ) {}
            assertEquals(2, step1.thinkingBlocks.size)
            val tb0 = step1.thinkingBlocks[0] as ThinkingBlock.Thinking
            assertEquals("Derin analiz", tb0.thinking)
            assertEquals("sig_part_1_part_2", tb0.signature)
            val tb1 = step1.thinkingBlocks[1] as ThinkingBlock.RedactedThinking
            assertEquals("enc_blob_xyz", tb1.data)
            assertEquals(1, step1.toolCalls.size)
            assertFalse(step1.isTruncated)

            val toolTurn = ToolTurnRecord(
                assistantText = step1.text,
                assistantThinking = step1.thinking,
                assistantThinkingBlocks = step1.thinkingBlocks,
                calls = step1.toolCalls,
                results = listOf(ToolCallOutput("toolu_1", "lookup", "sonuç"))
            )
            val step2 = protocol.stream(
                ProtocolRequest(baseUrl, "sk-ant-key", model, history, "Sys", ReasoningEffort.MEDIUM, emptyMap(), toolTurns = listOf(toolTurn))
            ) {}
            assertTrue(step2.isTruncated)
            assertEquals("max_tokens", step2.stopReason)

            val step2Root = JsonSafe.parse(capturedBodies[1]).asObj()
            val messages = step2Root.arr("messages")
            assertNotNull(messages)
            val assistantMsg = messages?.get(1).asObj()
            assertEquals("assistant", assistantMsg.str("role"))
            val blocks = assistantMsg.arr("content")
            assertEquals("thinking", blocks?.get(0).asObj().str("type"))
            assertEquals("Derin analiz", blocks?.get(0).asObj().str("thinking"))
            assertEquals("sig_part_1_part_2", blocks?.get(0).asObj().str("signature"))
            assertEquals("redacted_thinking", blocks?.get(1).asObj().str("type"))
            assertEquals("enc_blob_xyz", blocks?.get(1).asObj().str("data"))
            assertEquals("tool_use", blocks?.get(2).asObj().str("type"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun cancellingHangingSseStreamDisconnectsSocketPromptly() = runBlocking {
        val firstChunkReceived = CountDownLatch(1)
        val releaseServer = CountDownLatch(1)
        val (server, baseUrl) = startServer { ex ->
            val reqBytes = ex.requestBody.readBytes()
            assertTrue(reqBytes.isNotEmpty())
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=utf-8")
            ex.sendResponseHeaders(200, 0)
            try {
                ex.responseBody.write(
                    "data: {\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"text_delta\",\"text\":\"ilk\"}}\n\n"
                        .toByteArray(Charsets.UTF_8)
                )
                ex.responseBody.flush()
                releaseServer.await(15, TimeUnit.SECONDS)
                ex.responseBody.close()
            } catch (_: Throwable) {
            }
        }
        try {
            val model = ModelSpec("claude-sonnet-5-6", "Claude", ProviderId.ANTHROPIC, supportsReasoning = false)
            val started = System.nanoTime()
            val job = async(Dispatchers.IO) {
                AnthropicProtocol().stream(
                    ProtocolRequest(
                        baseUrl = baseUrl,
                        apiKey = "sk-ant-cancel",
                        model = model,
                        history = listOf(ChatMessage(sessionId = "s1", role = MessageRole.USER, content = "Bekle")),
                        systemPrompt = "",
                        effort = ReasoningEffort.OFF,
                        attachmentsByMessageId = emptyMap()
                    )
                ) { chunk ->
                    if (chunk.textDelta.isNotEmpty()) firstChunkReceived.countDown()
                }
            }
            assertTrue("First SSE chunk should arrive quickly", firstChunkReceived.await(5, TimeUnit.SECONDS))
            val cancelStart = System.nanoTime()
            job.cancelAndJoin()
            val cancelElapsedMs = (System.nanoTime() - cancelStart) / 1_000_000L
            assertTrue("Stream cancel took ${cancelElapsedMs}ms (expected < 3000ms)", cancelElapsedMs < 3_000L)
            val totalElapsedMs = (System.nanoTime() - started) / 1_000_000L
            assertTrue("Total elapsed ${totalElapsedMs}ms should stay well below 90s readTimeout", totalElapsedMs < 10_000L)
            val thrown = runCatching { job.await() }.exceptionOrNull()
            assertTrue(thrown is CancellationException)
        } finally {
            releaseServer.countDown()
            server.stop(0)
        }
    }
}
