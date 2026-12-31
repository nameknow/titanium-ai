package com.titaniumai.app

import com.titaniumai.app.ai.AgentLoop
import com.titaniumai.app.ai.AgentTurn
import com.titaniumai.app.ai.AppTool
import com.titaniumai.app.ai.ProtocolStreamResult
import com.titaniumai.app.ai.StreamChunk
import com.titaniumai.app.ai.TokenUsage
import com.titaniumai.app.ai.ToolCallRequest
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolExecutionResult
import com.titaniumai.app.ai.WebHttpResponse
import com.titaniumai.app.ai.WebSearcher
import com.titaniumai.app.data.DefaultCatalog
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.SecretStore
import com.titaniumai.app.data.WebSearchProvider
import com.titaniumai.app.screens.isRawLanIpv4HttpUrl
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class TokenUsageAndModelKeyTest {

    @Test
    fun agentTurnMergesWithinStepAndSumsAcrossStepsWithPlus() = runTest {
        val turn = AgentTurn(maxSteps = 4, baseUsage = TokenUsage(50, 20))
        turn.beginStep()
        // In-stream updates merge without double counting
        assertEquals(TokenUsage(150, 30), turn.onStreamUsage(TokenUsage(100, 10)))
        assertEquals(TokenUsage(150, 45), turn.onStreamUsage(TokenUsage(100, 25)))
        assertEquals(TokenUsage(150, 50), turn.commitStepUsage(TokenUsage(100, 30)))

        // Next step adds to completed total using plus
        turn.beginStep()
        assertEquals(TokenUsage(330, 65), turn.onStreamUsage(TokenUsage(180, 15)))
        assertEquals(TokenUsage(330, 95), turn.commitStepUsage(TokenUsage(180, 45)))
        assertEquals(TokenUsage(330, 95), turn.totalUsage)

        // End-to-end inside AgentLoop sums both steps
        val dummyTool = object : AppTool {
            override val definition = ToolDefinition("ping", "Ping", """{"type":"object"}""")
            override suspend fun execute(args: JsonObject) = ToolExecutionResult("pong", "ok")
        }
        var step = 0
        val loopRes = AgentLoop().run(
            tools = listOf(dummyTool),
            onChunk = {},
            onTraceUpdate = {}
        ) { _, _, onChunk ->
            step++
            if (step == 1) {
                onChunk(StreamChunk(usage = TokenUsage(100, 20)))
                ProtocolStreamResult("", "", toolCalls = listOf(ToolCallRequest("c1", "ping", "{}")), usage = TokenUsage(100, 20))
            } else {
                onChunk(StreamChunk(usage = TokenUsage(160, 40)))
                ProtocolStreamResult("Tamam", "", usage = TokenUsage(160, 40))
            }
        }
        assertEquals(TokenUsage(260, 60), loopRes.totalUsage)
    }

    @Test
    fun compositeUniqueKeyDisambiguatesSameModelIdAcrossProviders() {
        val openRouterGptOss = DefaultCatalog.resolveModel(DefaultCatalog.models, "OPENROUTER:openai/gpt-oss-120b")
        val groqGptOss = DefaultCatalog.resolveModel(DefaultCatalog.models, "GROQ:openai/gpt-oss-120b")
        assertEquals(ProviderId.OPENROUTER, openRouterGptOss.provider)
        assertEquals(ProviderId.GROQ, groqGptOss.provider)
        assertEquals("OPENROUTER:openai/gpt-oss-120b", openRouterGptOss.uniqueKey)
        assertEquals("GROQ:openai/gpt-oss-120b", groqGptOss.uniqueKey)

        // Legacy bare model id still resolves for backward compatibility
        val legacyGemini = DefaultCatalog.resolveModel(DefaultCatalog.models, "gemini-3.8-flash")
        assertEquals(ProviderId.GEMINI, legacyGemini.provider)
    }

    @Test
    fun webSearcherUsesBraveTavilyOrFallbackAndReturnsErrorsExplicitly() = runTest {
        val secrets = object : SecretStore {
            var braveKey = "brave-token"
            var tavilyKey = "tavily-token"
            override fun getApiKey(provider: ProviderId) = ""
            override fun getBaseUrl(provider: ProviderId) = ""
            override fun getGitHubToken() = ""
            override fun getBraveApiKey() = braveKey
            override fun getTavilyApiKey() = tavilyKey
            override fun getMcpToken(serverId: String) = ""
            override fun hasMcpToken(serverId: String) = false
            override fun saveMcpToken(serverId: String, token: String) = Unit
            override fun deleteMcpToken(serverId: String) = Unit
        }

        val capturedUrls = mutableListOf<String>()
        val capturedHeaders = mutableListOf<Map<String, String>>()
        val searcher = WebSearcher(
            secretStore = secrets,
            httpRequester = { _, url, headers, _ ->
                capturedUrls.add(url)
                capturedHeaders.add(headers)
                when {
                    url.contains("api.tavily.com") -> WebHttpResponse(
                        200,
                        """{"results":[{"title":"Tavily Hit","url":"https://tavily.dev/1","content":"Özet"}]}"""
                    )
                    url.contains("api.search.brave.com") -> WebHttpResponse(
                        200,
                        """{"web":{"results":[{"title":"Brave Hit","url":"https://brave.com/1","description":"Açıklama"}]}}"""
                    )
                    else -> WebHttpResponse(200, """<html><body>captcha anomaly-modal</body></html>""")
                }
            }
        )

        // AUTO prefers Tavily when both keys are configured
        val autoRes = searcher.search("kotlin", WebSearchProvider.AUTO)
        assertEquals(WebSearchProvider.TAVILY, autoRes.providerUsed)
        assertEquals("Bearer tavily-token", capturedHeaders.last()["Authorization"])
        assertEquals("Tavily Hit", autoRes.hits.single().title)

        // Explicit BRAVE uses X-Subscription-Token
        val braveRes = searcher.search("kotlin", WebSearchProvider.BRAVE)
        assertEquals(WebSearchProvider.BRAVE, braveRes.providerUsed)
        assertEquals("brave-token", capturedHeaders.last()["X-Subscription-Token"])
        assertEquals("Brave Hit", braveRes.hits.single().title)

        // Blocked DuckDuckGo HTML returns explicit error with isError = true
        secrets.braveKey = ""
        secrets.tavilyKey = ""
        val blockedToolRes = searcher.asAppTool(WebSearchProvider.AUTO).execute(buildJsonObject { put("query", "test") })
        assertTrue(blockedToolRes.isError)
        assertTrue(blockedToolRes.content.contains("başarısız"))

        // Network failure returns explicit isError = true instead of "sonuç bulunamadı"
        val failingSearcher = WebSearcher(httpRequester = { _, _, _, _ -> throw IOException("Bağlantı koptu") })
        val netRes = failingSearcher.search("android", WebSearchProvider.DUCKDUCKGO)
        assertNotNull(netRes.errorMessage)
        val netToolRes = failingSearcher.asAppTool(WebSearchProvider.DUCKDUCKGO).execute(buildJsonObject { put("query", "android") })
        assertTrue(netToolRes.isError)
    }

    @Test
    fun ollamaLanIpv4CleartextWarningHelperDetectsPrivateIpsAccurately() {
        assertTrue(isRawLanIpv4HttpUrl("http://192.168.1.42:11434/v1"))
        assertTrue(isRawLanIpv4HttpUrl("http://10.0.0.15:11434/v1"))
        assertTrue(isRawLanIpv4HttpUrl("http://172.16.5.9:11434"))
        assertFalse(isRawLanIpv4HttpUrl("https://192.168.1.42:11434/v1"))
        assertFalse(isRawLanIpv4HttpUrl("http://macbook.local:11434/v1"))
        assertFalse(isRawLanIpv4HttpUrl("http://127.0.0.1:11434/v1"))
        assertFalse(isRawLanIpv4HttpUrl("http://10.0.2.2:11434/v1"))
    }
}
