package com.titaniumai.app

import com.sun.net.httpserver.HttpServer
import com.titaniumai.app.ai.AiClient
import com.titaniumai.app.ai.AnthropicProtocol
import com.titaniumai.app.ai.GeminiProtocol
import com.titaniumai.app.ai.JsonSafe
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.bool
import com.titaniumai.app.ai.JsonSafe.int
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.OpenAiProtocol
import com.titaniumai.app.ai.ProtocolRequest
import com.titaniumai.app.ai.capabilities.CapabilityFallbackCache
import com.titaniumai.app.ai.capabilities.ReasoningFallbackOverride
import com.titaniumai.app.ai.capabilities.ReasoningMode
import com.titaniumai.app.ai.capabilities.ReasoningRequestMapper
import com.titaniumai.app.ai.capabilities.ThinkTagSplitter
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.ReasoningEffort
import com.titaniumai.app.data.SecretStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

class ReasoningRequestMapperTest {

    private fun userMsg(text: String) = ChatMessage(
        id = "u1", sessionId = "s1", role = MessageRole.USER, content = text, createdAt = 1L
    )

    private fun secretStoreFor(baseUrl: String) = object : SecretStore {
        override fun getApiKey(provider: ProviderId): String = "test-key"
        override fun getBaseUrl(provider: ProviderId): String = baseUrl
        override fun getGitHubToken(): String = ""
        override fun getMcpToken(serverId: String): String = ""
        override fun hasMcpToken(serverId: String): Boolean = false
        override fun saveMcpToken(serverId: String, token: String) = Unit
        override fun deleteMcpToken(serverId: String) = Unit
    }

    @Test
    fun openRouterUsesUnifiedReasoningObjectAndRespectsMandatoryMode() {
        val optionalModel = ModelSpec(
            id = "anthropic/claude-sonnet-4", displayName = "Claude", provider = ProviderId.OPENROUTER,
            supportsReasoning = true, reasoningMode = ReasoningMode.OPTIONAL
        )
        val mandatoryModel = ModelSpec(
            id = "deepseek/deepseek-r1", displayName = "R1", provider = ProviderId.OPENROUTER,
            supportsReasoning = true, reasoningMode = ReasoningMode.MANDATORY
        )

        val offBody = OpenAiProtocol().buildRequestBody(
            ProtocolRequest("https://openrouter.ai/api/v1", "k", optionalModel, listOf(userMsg("hi")), "sys", ReasoningEffort.OFF, emptyMap())
        )
        assertFalse(offBody.containsKey("reasoning_effort"))
        assertEquals(false, offBody.obj("reasoning").bool("enabled"))

        val highBody = OpenAiProtocol().buildRequestBody(
            ProtocolRequest("https://openrouter.ai/api/v1", "k", optionalModel, listOf(userMsg("hi")), "sys", ReasoningEffort.HIGH, emptyMap())
        )
        assertFalse(highBody.containsKey("reasoning_effort"))
        assertEquals("high", highBody.obj("reasoning").str("effort"))

        val mandOffBody = OpenAiProtocol().buildRequestBody(
            ProtocolRequest("https://openrouter.ai/api/v1", "k", mandatoryModel, listOf(userMsg("hi")), "sys", ReasoningEffort.OFF, emptyMap())
        )
        assertFalse(mandOffBody.containsKey("reasoning_effort"))
        assertEquals("minimal", mandOffBody.obj("reasoning").str("effort"))
        assertNull(mandOffBody.obj("reasoning").bool("enabled"))
    }

    @Test
    fun geminiMapsThinkingBudgetFor25AndThinkingLevelFor3And4() {
        val g25 = ModelSpec("gemini-2.5-pro", "G25", ProviderId.GEMINI, supportsReasoning = true, reasoningMode = ReasoningMode.OPTIONAL)
        val g3 = ModelSpec("gemini-3-flash", "G3", ProviderId.GEMINI, supportsReasoning = true, reasoningMode = ReasoningMode.OPTIONAL)
        val g4 = ModelSpec("gemini-4-pro", "G4", ProviderId.GEMINI, supportsReasoning = true, reasoningMode = ReasoningMode.OPTIONAL)

        val g25Off = GeminiProtocol().buildRequestBody(
            ProtocolRequest("https://example.com", "k", g25, listOf(userMsg("hi")), "sys", ReasoningEffort.OFF, emptyMap())
        ).obj("generationConfig").obj("thinkingConfig")
        assertEquals(false, g25Off.bool("includeThoughts"))
        assertEquals(0, g25Off.int("thinkingBudget"))

        val g3Off = ReasoningRequestMapper.mapGeminiThinkingConfig(g3, ReasoningEffort.OFF)
        assertEquals(false, g3Off.bool("includeThoughts"))
        assertEquals("minimal", g3Off.str("thinkingLevel"))

        val g4Off = ReasoningRequestMapper.mapGeminiThinkingConfig(g4, ReasoningEffort.OFF)
        assertEquals(false, g4Off.bool("includeThoughts"))
        assertEquals("minimal", g4Off.str("thinkingLevel"))

        val g4High = ReasoningRequestMapper.mapGeminiThinkingConfig(g4, ReasoningEffort.HIGH)
        assertEquals(true, g4High.bool("includeThoughts"))
        assertEquals("high", g4High.str("thinkingLevel"))
    }

    @Test
    fun anthropicMapsOffAdaptiveAndLegacyBudgetCorrectly() {
        val claude5 = ModelSpec("claude-sonnet-5", "C5", ProviderId.ANTHROPIC, supportsReasoning = true, reasoningMode = ReasoningMode.ADAPTIVE)
        val claude37 = ModelSpec("claude-3-7-sonnet", "C37", ProviderId.ANTHROPIC, supportsReasoning = true, reasoningMode = ReasoningMode.OPTIONAL)

        val offBody = AnthropicProtocol().buildRequestBody(
            ProtocolRequest("https://api.anthropic.com/v1", "k", claude5, listOf(userMsg("hi")), "sys", ReasoningEffort.OFF, emptyMap())
        )
        assertFalse(offBody.containsKey("thinking"))
        assertFalse(offBody.containsKey("output_config"))

        val adaptiveMed = AnthropicProtocol().buildRequestBody(
            ProtocolRequest("https://api.anthropic.com/v1", "k", claude5, listOf(userMsg("hi")), "sys", ReasoningEffort.MEDIUM, emptyMap())
        )
        assertEquals("adaptive", adaptiveMed.obj("thinking").str("type"))
        assertEquals("medium", adaptiveMed.obj("output_config").str("effort"))

        val legacyMed = ReasoningRequestMapper.mapAnthropicFields(claude37, ReasoningEffort.MEDIUM)
        assertEquals("enabled", legacyMed["thinking"].asObj().str("type"))
        assertEquals(2048, legacyMed["thinking"].asObj().int("budget_tokens"))

        val fallbackMed = ReasoningRequestMapper.mapAnthropicFields(claude5, ReasoningEffort.MEDIUM, ReasoningFallbackOverride.ANTHROPIC_LEGACY_BUDGET)
        assertEquals("enabled", fallbackMed["thinking"].asObj().str("type"))
        assertEquals(2048, fallbackMed["thinking"].asObj().int("budget_tokens"))
        assertNull(fallbackMed["output_config"])
    }

    @Test
    fun anthropicHttp400AdaptiveFallbackRetriesOnceAndCachesForNextTurn() = runBlocking {
        val capturedBodies = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/messages") { exchange ->
            val reqBody = exchange.requestBody.bufferedReader(Charsets.UTF_8).use { it.readText() }
            capturedBodies.add(reqBody)
            if (reqBody.contains("output_config") || reqBody.contains("\"adaptive\"")) {
                val err = """{"error":{"type":"invalid_request_error","message":"Unsupported parameter: output_config adaptive thinking"}}"""
                val bytes = err.toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(400, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            } else {
                val sse = buildString {
                    appendLine("event: message_start")
                    appendLine("""data: {"type":"message_start","message":{"usage":{"input_tokens":12,"cache_read_input_tokens":0,"cache_creation_input_tokens":0}}}""")
                    appendLine()
                    appendLine("event: content_block_delta")
                    appendLine("""data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Legacy OK"}}""")
                    appendLine()
                    appendLine("event: message_delta")
                    appendLine("""data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":4}}""")
                    appendLine()
                }
                val bytes = sse.toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "text/event-stream")
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}/v1"
            val cache = CapabilityFallbackCache()
            val client = AiClient(vault = secretStoreFor(baseUrl), fallbackCache = cache)
            val model = ModelSpec("claude-sonnet-5", "C5", ProviderId.ANTHROPIC, supportsReasoning = true, reasoningMode = ReasoningMode.ADAPTIVE)

            val first = client.streamReply(model, listOf(userMsg("test")), "sys", ReasoningEffort.MEDIUM, emptyMap()) {}
            assertEquals("Legacy OK", first.text)
            assertEquals(2, capturedBodies.size)
            assertTrue(capturedBodies[0].contains("\"adaptive\""))
            assertTrue(capturedBodies[1].contains("\"budget_tokens\":2048"))
            assertEquals(ReasoningFallbackOverride.ANTHROPIC_LEGACY_BUDGET, cache.reasoningOverride(model.uniqueKey))

            val second = client.streamReply(model, listOf(userMsg("test2")), "sys", ReasoningEffort.MEDIUM, emptyMap()) {}
            assertEquals("Legacy OK", second.text)
            assertEquals(3, capturedBodies.size)
            assertTrue(capturedBodies[2].contains("\"budget_tokens\":2048"))
            assertFalse(capturedBodies[2].contains("output_config"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun mapsOpenAiDeepSeekOllamaGroqAndNoneModes() {
        val gpt6 = ModelSpec("gpt-6", "GPT6", ProviderId.OPENAI, supportsReasoning = true, reasoningMode = ReasoningMode.OPTIONAL)
        val o3 = ModelSpec("o3", "o3", ProviderId.OPENAI, supportsReasoning = true, reasoningMode = ReasoningMode.MANDATORY)
        val ds = ModelSpec("deepseek-chat", "DS", ProviderId.DEEPSEEK, supportsReasoning = true, reasoningMode = ReasoningMode.OPTIONAL)
        val ollama = ModelSpec("qwen3:8b", "Qwen", ProviderId.OLLAMA, supportsReasoning = true, reasoningMode = ReasoningMode.OPTIONAL)
        val ollamaGptOss = ModelSpec("gpt-oss:20b", "GPT-OSS", ProviderId.OLLAMA, supportsReasoning = true, reasoningMode = ReasoningMode.OPTIONAL)
        val groq = ModelSpec("qwen/qwen3-32b", "GroqQ3", ProviderId.GROQ, supportsReasoning = true, reasoningMode = ReasoningMode.OPTIONAL)
        val plain = ModelSpec("plain-model", "Plain", ProviderId.OPENAI, supportsReasoning = false, reasoningMode = ReasoningMode.NONE)

        assertEquals("none", ReasoningRequestMapper.mapOpenAiCompatFields(gpt6, ReasoningEffort.OFF)["reasoning_effort"]?.toString()?.trim('"'))
        assertEquals("low", ReasoningRequestMapper.mapOpenAiCompatFields(o3, ReasoningEffort.OFF)["reasoning_effort"]?.toString()?.trim('"'))

        val dsOff = ReasoningRequestMapper.mapOpenAiCompatFields(ds, ReasoningEffort.OFF)
        assertEquals("disabled", dsOff["thinking"].asObj().str("type"))
        assertFalse(dsOff.containsKey("reasoning_effort"))
        assertEquals("enabled", ReasoningRequestMapper.mapOpenAiCompatFields(ds, ReasoningEffort.HIGH)["thinking"].asObj().str("type"))

        assertEquals("false", ReasoningRequestMapper.mapOpenAiCompatFields(ollama, ReasoningEffort.OFF)["think"]?.toString())
        assertEquals("high", ReasoningRequestMapper.mapOpenAiCompatFields(ollamaGptOss, ReasoningEffort.HIGH)["think"]?.toString()?.trim('"'))
        assertEquals("none", ReasoningRequestMapper.mapOpenAiCompatFields(groq, ReasoningEffort.OFF)["reasoning_effort"]?.toString()?.trim('"'))
        assertTrue(ReasoningRequestMapper.mapOpenAiCompatFields(plain, ReasoningEffort.HIGH).isEmpty())
    }

    @Test
    fun thinkTagSplitterAndOpenAiSseExtractFragmentedThinkBlocks() = runBlocking {
        val splitter = ThinkTagSplitter()
        val parts = listOf("<th", "ink>giz", "li</th", "ink>\n\nMerhaba")
        val text = StringBuilder()
        val think = StringBuilder()
        parts.forEach { chunk ->
            val out = splitter.process(chunk)
            text.append(out.textDelta)
            think.append(out.thinkingDelta)
        }
        val tail = splitter.flush()
        text.append(tail.textDelta)
        think.append(tail.thinkingDelta)
        assertEquals("gizli", think.toString())
        assertEquals("Merhaba", text.toString())
        assertFalse(text.toString().contains("<think"))

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { exchange ->
            val sse = listOf(
                """data: {"choices":[{"delta":{"content":"<th"}}]}""",
                """data: {"choices":[{"delta":{"content":"ink>ic ses</th"}}]}""",
                """data: {"choices":[{"delta":{"content":"ink>\n\nYanit"}}]}""",
                "data: [DONE]"
            ).joinToString("\n\n") + "\n\n"
            val bytes = sse.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "text/event-stream")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val req = ProtocolRequest(
                baseUrl = "http://127.0.0.1:${server.address.port}/v1",
                apiKey = "k",
                model = ModelSpec("deepseek/deepseek-r1", "R1", ProviderId.OPENROUTER, supportsReasoning = true),
                history = listOf(userMsg("soru")),
                systemPrompt = "sys",
                effort = ReasoningEffort.HIGH,
                attachmentsByMessageId = emptyMap()
            )
            val result = OpenAiProtocol().stream(req) {}
            assertEquals("ic ses", result.thinking)
            assertEquals("Yanit", result.text)
            assertNotNull(JsonSafe.parse("""{"ok":true}""").asObj())
        } finally {
            server.stop(0)
        }
    }
}
