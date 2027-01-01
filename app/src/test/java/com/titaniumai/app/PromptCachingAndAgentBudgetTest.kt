package com.titaniumai.app

import com.titaniumai.app.ai.AgentLoop
import com.titaniumai.app.ai.AnthropicProtocol
import com.titaniumai.app.ai.AppTool
import com.titaniumai.app.ai.GeminiProtocol
import com.titaniumai.app.ai.JsonSafe
import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.OpenAiProtocol
import com.titaniumai.app.ai.ProtocolRequest
import com.titaniumai.app.ai.ProtocolStreamResult
import com.titaniumai.app.ai.ToolCallRequest
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolExecutionResult
import com.titaniumai.app.ai.agent.AgentBudgetConfig
import com.titaniumai.app.ai.agent.AgentBudgetTracker
import com.titaniumai.app.ai.prompt.DynamicTurnContextBuilder
import com.titaniumai.app.ai.prompt.PromptCachePolicy
import com.titaniumai.app.ai.prompt.StaticPromptBuilder
import com.titaniumai.app.ai.tools.ResolvedSkills
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.McpServerConfig
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.ReasoningEffort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class PromptCachingAndAgentBudgetTest {

    private fun userMsg(id: String, text: String) = ChatMessage(
        id = id, sessionId = "s-cache", role = MessageRole.USER, content = text, createdAt = 100L
    )

    @Test
    fun staticPromptRemainsByteIdenticalAcrossTurnsWhileRepoNoteStaysDynamic() {
        val mcps = listOf(McpServerConfig("mcp_github", "GitHub", "https://api.githubcopilot.com/mcp/", enabled = true))
        val staticTurn1 = StaticPromptBuilder.build("Sen Titanium AI'sın.", mcps)
        val staticTurn2 = StaticPromptBuilder.build("Sen Titanium AI'sın.", mcps)
        assertEquals(staticTurn1, staticTurn2)
        assertTrue(staticTurn1.contains("activate_capability"))
        assertFalse(staticTurn1.contains("Etkin MCP Bağlantıları"))

        val dynTurn1 = DynamicTurnContextBuilder.build(null, ResolvedSkills(emptyList(), ""), hasWebTool = false)
        val dynTurn2 = DynamicTurnContextBuilder.build("owner" to "repo", ResolvedSkills(emptyList(), ""), hasWebTool = true)
        assertEquals("", dynTurn1)
        assertTrue(dynTurn2.contains("owner/repo"))
        assertFalse(dynTurn2.contains("Web Araması Notu"))

        val history1 = listOf(userMsg("u1", "Merhaba"))
        val history2 = listOf(
            userMsg("u1", "Merhaba"),
            ChatMessage(id = "a1", sessionId = "s-cache", role = MessageRole.ASSISTANT, content = "Nasıl yardımcı olabilirim?", createdAt = 101L),
            userMsg("u2", "https://github.com/owner/repo incele")
        )

        val openAiModel = ModelSpec("gpt-6", "GPT6", ProviderId.OPENAI)
        val oa1 = OpenAiProtocol().buildRequestBody(ProtocolRequest("https://x", "k", openAiModel, history1, staticTurn1, ReasoningEffort.OFF, emptyMap(), dynamicTurnContext = dynTurn1, sessionId = "sess-1"))
        val oa2 = OpenAiProtocol().buildRequestBody(ProtocolRequest("https://x", "k", openAiModel, history2, staticTurn2, ReasoningEffort.OFF, emptyMap(), dynamicTurnContext = dynTurn2, sessionId = "sess-1"))
        assertEquals(oa1.arr("messages")?.get(0), oa2.arr("messages")?.get(0))
        assertEquals("titanium_sess-1", oa2.str("prompt_cache_key"))
        assertTrue(oa2.arr("messages")?.lastOrNull().asObj().str("content").orEmpty().contains("owner/repo"))

        val antModel = ModelSpec("claude-sonnet-4", "Claude", ProviderId.ANTHROPIC)
        val an1 = AnthropicProtocol().buildRequestBody(ProtocolRequest("https://x", "k", antModel, history1, staticTurn1, ReasoningEffort.OFF, emptyMap(), dynamicTurnContext = dynTurn1))
        val an2 = AnthropicProtocol().buildRequestBody(ProtocolRequest("https://x", "k", antModel, history2, staticTurn2, ReasoningEffort.OFF, emptyMap(), dynamicTurnContext = dynTurn2))
        assertEquals(an1.arr("system"), an2.arr("system"))
        assertTrue(an2.arr("messages")?.lastOrNull().asObj().str("content").orEmpty().contains("owner/repo"))

        val gemModel = ModelSpec("gemini-2.5-pro", "Gemini", ProviderId.GEMINI)
        val gm1 = GeminiProtocol().buildRequestBody(ProtocolRequest("https://x", "k", gemModel, history1, staticTurn1, ReasoningEffort.OFF, emptyMap(), dynamicTurnContext = dynTurn1))
        val gm2 = GeminiProtocol().buildRequestBody(ProtocolRequest("https://x", "k", gemModel, history2, staticTurn2, ReasoningEffort.OFF, emptyMap(), dynamicTurnContext = dynTurn2))
        assertEquals(gm1.obj("systemInstruction"), gm2.obj("systemInstruction"))
        val gemLastText = gm2.arr("contents")?.lastOrNull().asObj().arr("parts")?.lastOrNull().asObj().str("text").orEmpty()
        assertTrue(gemLastText.contains("owner/repo"))
    }

    @Test
    fun staticPromptIncludesCacheFriendlyDailyDateWithoutClockTime() {
        val promptA = StaticPromptBuilder.build("Sen Titanium AI'sın.", todayProvider = { "2026-12-28" })
        val promptB = StaticPromptBuilder.build("Sen Titanium AI'sın.", todayProvider = { "2026-12-28" })
        assertEquals(promptA, promptB)
        assertTrue(promptA.contains("Bugünün tarihi: 2026-12-28"))
        assertFalse(Regex("\\d{2}:\\d{2}").containsMatchIn(promptA))
    }

    @Test
    fun providerCacheHeadersAndUsageParsersWorkAcrossAnthropicOpenRouterDeepSeekAndGemini() {
        val tools = listOf(
            ToolDefinition("z_tool", "Z", """{"type":"object"}"""),
            ToolDefinition("a_tool", "A", """{"type":"object"}""")
        )
        val antBody = AnthropicProtocol().buildRequestBody(
            ProtocolRequest(
                baseUrl = "https://api.anthropic.com/v1", apiKey = "k",
                model = ModelSpec("claude-sonnet-4", "Claude", ProviderId.ANTHROPIC),
                history = listOf(userMsg("u1", "hi")), systemPrompt = "static-sys",
                effort = ReasoningEffort.OFF, attachmentsByMessageId = emptyMap(), tools = tools
            )
        )
        assertEquals("ephemeral", antBody.arr("system")?.get(0).asObj().obj("cache_control").str("type"))
        val sortedAntTools = antBody.arr("tools")!!
        assertEquals("a_tool", sortedAntTools[0].asObj().str("name"))
        assertNull(sortedAntTools[0].asObj().obj("cache_control"))
        assertEquals("z_tool", sortedAntTools[1].asObj().str("name"))
        assertEquals("ephemeral", sortedAntTools[1].asObj().obj("cache_control").str("type"))

        val antUsage = PromptCachePolicy.parseAnthropicStartUsage(
            JsonSafe.parse("""{"input_tokens":100,"cache_read_input_tokens":800,"cache_creation_input_tokens":50}""").asObj()
        )
        assertEquals(950, antUsage.inputTokens)
        assertEquals(800, antUsage.cachedInputTokens)
        assertEquals(50, antUsage.cacheWriteTokens)

        val orBody = OpenAiProtocol().buildRequestBody(
            ProtocolRequest(
                baseUrl = "https://openrouter.ai/api/v1", apiKey = "k",
                model = ModelSpec("anthropic/claude-sonnet-4", "OR-Claude", ProviderId.OPENROUTER),
                history = listOf(userMsg("u1", "hi")), systemPrompt = "static-sys",
                effort = ReasoningEffort.OFF, attachmentsByMessageId = emptyMap()
            )
        )
        val orSysContent = orBody.arr("messages")?.get(0).asObj().arr("content")?.get(0).asObj()
        assertEquals("ephemeral", orSysContent.obj("cache_control").str("type"))

        val orUsage = PromptCachePolicy.parseOpenAiUsage(
            JsonSafe.parse("""{"prompt_tokens":1200,"completion_tokens":80,"prompt_tokens_details":{"cached_tokens":900,"cache_write_tokens":40}}""").asObj()!!
        )
        assertEquals(1200, orUsage.inputTokens)
        assertEquals(900, orUsage.cachedInputTokens)
        assertEquals(40, orUsage.cacheWriteTokens)

        val dsUsage = PromptCachePolicy.parseOpenAiUsage(
            JsonSafe.parse("""{"prompt_tokens":500,"completion_tokens":60,"prompt_cache_hit_tokens":320}""").asObj()!!
        )
        assertEquals(320, dsUsage.cachedInputTokens)

        val gemUsage = PromptCachePolicy.parseGeminiUsage(
            JsonSafe.parse("""{"promptTokenCount":700,"candidatesTokenCount":40,"thoughtsTokenCount":10,"cachedContentTokenCount":450}""").asObj()!!
        )
        assertEquals(700, gemUsage.inputTokens)
        assertEquals(50, gemUsage.outputTokens)
        assertEquals(450, gemUsage.cachedInputTokens)
    }

    @Test
    fun agentBudgetEnforcesCircuitBreakerPerServerCapAndOutputClipping() {
        val tracker = AgentBudgetTracker(AgentBudgetConfig(maxTotalToolCalls = 10, maxCallsPerServer = 2, maxConsecutiveErrorsPerTool = 2, maxSingleOutputChars = 16_000))
        assertNull(tracker.tryAcquireCall("flaky_tool", null))
        tracker.recordAndClip("flaky_tool", ToolExecutionResult("err1", "e1", isError = true))
        assertNull(tracker.tryAcquireCall("flaky_tool", null))
        tracker.recordAndClip("flaky_tool", ToolExecutionResult("err2", "e2", isError = true))
        assertNotNull(tracker.tryAcquireCall("flaky_tool", null))

        assertNull(tracker.tryAcquireCall("srv_tool_a", "srv-1"))
        assertNull(tracker.tryAcquireCall("srv_tool_b", "srv-1"))
        assertNotNull(tracker.tryAcquireCall("srv_tool_c", "srv-1"))

        val huge = "x".repeat(25_000)
        val clipped = tracker.recordAndClip("reader", ToolExecutionResult(huge, "huge"))
        assertTrue(clipped.content.length <= 16_000)
        assertTrue(clipped.content.contains("kırpıldı"))
    }

    @Test
    fun agentLoopExecutesThreeReadOnlyToolsConcurrently() = runBlocking(Dispatchers.Default) {
        val activeNow = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val tools = (1..3).map { idx ->
            object : AppTool {
                override val isReadOnly: Boolean = true
                override val definition = ToolDefinition("ro_$idx", "Read $idx", """{"type":"object"}""")
                override suspend fun execute(args: JsonObject): ToolExecutionResult {
                    val now = activeNow.incrementAndGet()
                    maxConcurrent.updateAndGet { prev -> maxOf(prev, now) }
                    delay(150)
                    activeNow.decrementAndGet()
                    return ToolExecutionResult("ok-$idx", "done-$idx")
                }
            }
        }
        var step = 0
        val startNs = System.nanoTime()
        val res = AgentLoop().run(tools = tools, onChunk = {}, onTraceUpdate = {}) { _, _, _ ->
            step++
            if (step == 1) {
                ProtocolStreamResult(
                    text = "", thinking = "",
                    toolCalls = listOf(
                        ToolCallRequest("1", "ro_1", "{}"),
                        ToolCallRequest("2", "ro_2", "{}"),
                        ToolCallRequest("3", "ro_3", "{}")
                    )
                )
            } else {
                ProtocolStreamResult("Tamam", "")
            }
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        assertEquals("Tamam", res.finalText)
        assertTrue("Expected concurrent execution, got maxConcurrent=${maxConcurrent.get()}", maxConcurrent.get() >= 2)
        assertTrue("Expected parallel wall time < 380ms, got ${elapsedMs}ms", elapsedMs < 380L)
    }
}
