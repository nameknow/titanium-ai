package com.titaniumai.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.JsonSafe
import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.asPrim
import com.titaniumai.app.ai.JsonSafe.bool
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.WebHttpResponse
import com.titaniumai.app.ai.WebSearcher
import com.titaniumai.app.ai.agent.AgentBudgetConfig
import com.titaniumai.app.ai.trace.TraceSource
import com.titaniumai.app.ai.trace.TraceStep
import com.titaniumai.app.ai.trace.TraceStepCodec
import com.titaniumai.app.ai.trace.TraceStepStatus
import com.titaniumai.app.ai.trace.TraceStepType
import com.titaniumai.app.data.ChatDatabase
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.SecretStore
import com.titaniumai.app.data.WebSearchProvider
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.contentOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TraceStepAndBudgetTest {

    private class LegacyV5Helper(context: Context, name: String) : SQLiteOpenHelper(context, name, null, 5) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE sessions (id TEXT PRIMARY KEY, title TEXT NOT NULL, updated_at INTEGER NOT NULL, is_pinned INTEGER NOT NULL DEFAULT 0)")
            db.execSQL(
                "CREATE TABLE messages (id TEXT PRIMARY KEY, session_id TEXT NOT NULL, role TEXT NOT NULL, content TEXT NOT NULL, " +
                    "thinking TEXT NOT NULL DEFAULT '', search_trace TEXT NOT NULL DEFAULT '', thinking_seconds INTEGER NOT NULL DEFAULT 0, " +
                    "search_sources INTEGER NOT NULL DEFAULT 0, attachments TEXT NOT NULL DEFAULT '', attachment_paths TEXT NOT NULL DEFAULT '', " +
                    "model_name TEXT NOT NULL DEFAULT '', created_at INTEGER NOT NULL, is_error INTEGER NOT NULL DEFAULT 0, " +
                    "is_interrupted INTEGER NOT NULL DEFAULT 0, is_truncated INTEGER NOT NULL DEFAULT 0, error_message TEXT NOT NULL DEFAULT '', " +
                    "input_tokens INTEGER NOT NULL DEFAULT 0, output_tokens INTEGER NOT NULL DEFAULT 0, context_optimized INTEGER NOT NULL DEFAULT 0, " +
                    "context_dropped_count INTEGER NOT NULL DEFAULT 0, cached_input_tokens INTEGER NOT NULL DEFAULT 0, thinking_forced INTEGER NOT NULL DEFAULT 0)"
            )
            db.execSQL("CREATE TABLE mcp_servers (id TEXT PRIMARY KEY, name TEXT NOT NULL, endpoint_url TEXT NOT NULL, enabled INTEGER NOT NULL DEFAULT 1, tool_count INTEGER NOT NULL DEFAULT 0, trust_mode TEXT NOT NULL DEFAULT 'ASK_ALWAYS')")
            db.execSQL("CREATE TABLE skills (id TEXT PRIMARY KEY, name TEXT NOT NULL, instruction TEXT NOT NULL, enabled INTEGER NOT NULL DEFAULT 1)")
            db.execSQL("CREATE TABLE custom_models (provider TEXT NOT NULL, model_id TEXT NOT NULL, display_name TEXT NOT NULL, supports_reasoning INTEGER NOT NULL DEFAULT 1, supports_vision INTEGER NOT NULL DEFAULT 1, context_window INTEGER NOT NULL DEFAULT 128000, reasoning_mode TEXT NOT NULL DEFAULT '', PRIMARY KEY (provider, model_id))")
            db.execSQL("INSERT INTO sessions(id, title, updated_at, is_pinned) VALUES('s5', 'V5 Sohbet', 5000, 0)")
            db.execSQL(
                "INSERT INTO messages(id, session_id, role, content, search_trace, search_sources, created_at) " +
                    "VALUES('m5', 's5', 'ASSISTANT', 'Eski yanıt', '**web_search**: eski iz', 2, 5001)"
            )
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    @Test
    fun traceStepCodecRoundTripsAndDbV5ToV6MigrationPreservesLegacySearchTraceAndStoresStructuredSteps() {
        val sampleSteps = listOf(
            TraceStep(
                id = "t1",
                type = TraceStepType.WEB_SEARCH,
                title = "Web araması",
                summary = "Web araması · 1 kaynak",
                status = TraceStepStatus.COMPLETED,
                sources = listOf(TraceSource.fromUrl("Kotlin Docs", "https://www.kotlinlang.org/docs/home.html"))
            )
        )
        val decoded = TraceStepCodec.decode(TraceStepCodec.encode(sampleSteps))
        assertEquals(sampleSteps, decoded)
        assertEquals("kotlinlang.org", decoded.single().sources.single().domain)

        val ctx = RuntimeEnvironment.getApplication()
        val dbName = "migration_v5_v6_test.db"
        ctx.deleteDatabase(dbName)
        LegacyV5Helper(ctx, dbName).use { it.writableDatabase }

        ChatDatabase(ctx, dbName).use { db ->
            val legacyMsg = db.listMessages("s5").single()
            assertEquals("**web_search**: eski iz", legacyMsg.searchTrace)
            assertEquals(2, legacyMsg.searchSourceCount)
            assertTrue(legacyMsg.traceSteps.isEmpty())

            val v6Msg = ChatMessage(
                id = "m6",
                sessionId = "s5",
                role = MessageRole.ASSISTANT,
                content = "Yeni yapısal yanıt",
                createdAt = 6000L,
                traceSteps = sampleSteps
            )
            db.upsertMessage(v6Msg)
            val loadedV6 = db.listMessages("s5").first { it.id == "m6" }
            assertEquals(sampleSteps, loadedV6.traceSteps)
            assertEquals("https://www.kotlinlang.org/docs/home.html", loadedV6.traceSteps.single().sources.single().url)
        }
    }

    @Test
    fun webSearcherDeduplicatesDomainsLimitsToFourClipsSnippetsAt180AndProducesStructuredTraceSources() = runTest {
        val longSnippet = "a".repeat(300)
        val tavilyJson = """
            {
              "results": [
                {"title":"Birinci","url":"https://www.example.com/a","content":"$longSnippet"},
                {"title":"Tekrar Domain","url":"https://example.com/b","content":"elenecek"},
                {"title":"İkinci","url":"https://kotlinlang.org/1","content":"kısa 2"},
                {"title":"Üçüncü","url":"https://developer.android.com/1","content":"kısa 3"},
                {"title":"Dördüncü","url":"https://github.com/nameknow/titanium-ai","content":"kısa 4"},
                {"title":"Beşinci","url":"https://arxiv.org/abs/1","content":"limit dışı"}
              ]
            }
        """.trimIndent()
        val secrets = object : SecretStore {
            override fun getApiKey(provider: ProviderId) = ""
            override fun getBaseUrl(provider: ProviderId) = ""
            override fun getGitHubToken() = ""
            override fun getTavilyApiKey() = "tvly-test"
            override fun getMcpToken(serverId: String) = ""
            override fun hasMcpToken(serverId: String) = false
            override fun saveMcpToken(serverId: String, token: String) = Unit
            override fun deleteMcpToken(serverId: String) = Unit
        }
        val searcher = WebSearcher(
            secretStore = secrets,
            providerSelector = { WebSearchProvider.TAVILY },
            httpRequester = { _, _, _, _ -> WebHttpResponse(200, tavilyJson) }
        )

        val result = searcher.asAppTool(WebSearchProvider.TAVILY).execute(
            JsonSafe.parse("""{"query":"kotlin 2.5"}""").asObj()!!
        )
        assertEquals(TraceStepType.WEB_SEARCH, result.traceType)
        assertEquals(4, result.traceSources.size)
        assertEquals("Web araması · 4 kaynak", result.summary)
        assertEquals(
            listOf("example.com", "kotlinlang.org", "developer.android.com", "github.com"),
            result.traceSources.map { it.domain }
        )
        assertTrue(result.content.startsWith("[1] Birinci | https://www.example.com/a\n"))
        val firstSnippetLine = result.content.lineSequence().drop(1).first()
        assertTrue(firstSnippetLine.length <= 180)
        assertTrue(firstSnippetLine.endsWith("..."))
    }

    @Test
    fun webSearcherMapsTimeRangeIncludeDomainsPublishedDateAndFallsBackWhenDomainSearchEmpty() = runTest {
        val capturedPayloads = mutableListOf<String>()
        val secrets = object : SecretStore {
            override fun getApiKey(provider: ProviderId) = ""
            override fun getBaseUrl(provider: ProviderId) = ""
            override fun getGitHubToken() = ""
            override fun getTavilyApiKey() = "tvly-test"
            override fun getBraveApiKey() = "brave-test"
            override fun getMcpToken(serverId: String) = ""
            override fun hasMcpToken(serverId: String) = false
            override fun saveMcpToken(serverId: String, token: String) = Unit
            override fun deleteMcpToken(serverId: String) = Unit
        }
        val tavilySearcher = WebSearcher(
            secretStore = secrets,
            providerSelector = { WebSearchProvider.TAVILY },
            httpRequester = { _, _, _, body ->
                capturedPayloads.add(body.orEmpty())
                if (capturedPayloads.size == 1) {
                    WebHttpResponse(200, """{"results":[]}""")
                } else {
                    WebHttpResponse(
                        200,
                        """{"results":[{"title":"RTX 5070 Fiyatı","url":"https://www.epey.com/ekran-karti/rtx-5070.html","content":"Güncel liste","published_date":"2026-12-28T11:30:00Z"}]}"""
                    )
                }
            }
        )

        val tavilyRes = tavilySearcher.asAppTool(WebSearchProvider.TAVILY).execute(
            JsonSafe.parse(
                """{"query":"RTX 5070 fiyat","time_range":"month","topic":"news","include_domains":["epey.com","akakce.com"]}"""
            ).asObj()!!
        )
        assertEquals(2, capturedPayloads.size)
        val firstReq = JsonSafe.parse(capturedPayloads[0]).asObj()!!
        assertEquals("month", firstReq.str("time_range"))
        assertEquals("news", firstReq.str("topic"))
        assertEquals(true, firstReq.bool("include_published_date"))
        assertEquals(
            listOf("epey.com", "akakce.com"),
            firstReq.arr("include_domains")?.mapNotNull { it.asPrim()?.contentOrNull }
        )
        val fallbackReq = JsonSafe.parse(capturedPayloads[1]).asObj()!!
        assertEquals("month", fallbackReq.str("time_range"))
        assertNull(fallbackReq.arr("include_domains"))
        assertTrue(tavilyRes.content.startsWith("[1] RTX 5070 Fiyatı (2026-12-28) | https://www.epey.com/ekran-karti/rtx-5070.html"))

        val capturedUrls = mutableListOf<String>()
        val braveSearcher = WebSearcher(
            secretStore = secrets,
            providerSelector = { WebSearchProvider.BRAVE },
            httpRequester = { _, url, _, _ ->
                capturedUrls.add(url)
                WebHttpResponse(
                    200,
                    """{"web":{"results":[{"title":"Brave Hit","url":"https://akakce.com/item","description":"Fiyat","age":"2 days ago"}]}}"""
                )
            }
        )
        val braveRes = braveSearcher.asAppTool(WebSearchProvider.BRAVE).execute(
            JsonSafe.parse("""{"query":"rtx 5070","time_range":"week","include_domains":["akakce.com"]}""").asObj()!!
        )
        assertTrue(capturedUrls.single().contains("freshness=pw"))
        assertTrue(capturedUrls.single().contains("site%3Aakakce.com"))
        assertTrue(braveRes.content.contains("[1] Brave Hit (2 days ago) | https://akakce.com/item"))
    }

    @Test
    fun agentBudgetDefaultsAndGitHubReadFileRespectUnified6k18kLimitsAndLineRange() = runTest {
        assertEquals(6_000, AgentBudgetConfig.DEFAULT_MAX_SINGLE_OUTPUT_CHARS)
        assertEquals(18_000, AgentBudgetConfig.DEFAULT_MAX_TOTAL_OUTPUT_CHARS)
        assertEquals(4, AgentBudgetConfig.DEFAULT_MAX_WEB_RESULTS)
        assertEquals(180, AgentBudgetConfig.DEFAULT_MAX_WEB_SNIPPET_CHARS)
        assertEquals(6_000, GitHubRepoInspector.SINGLE_FILE_CHAR_BUDGET)
        assertEquals(18_000, GitHubRepoInspector.TOTAL_CHAR_BUDGET)

        val fiftyLines = (1..50).joinToString("\n") { "line-$it" }
        val rangeInspector = GitHubRepoInspector.withFetcher { _, _, _ -> fiftyLines }
        val rangeReadTool = rangeInspector.createTools().first { it.definition.name == "github_read_file" }
        val rangeRes = rangeReadTool.execute(
            JsonSafe.parse("""{"owner":"nameknow","repo":"titanium-ai","path":"README.md","start_line":10,"end_line":15}""").asObj()!!
        )
        assertEquals(TraceStepType.GITHUB, rangeRes.traceType)
        assertEquals(1, rangeRes.traceSources.size)
        assertTrue(rangeRes.content.contains("10-15 / 50 satır"))
        assertTrue(rangeRes.content.contains("10: line-10"))
        assertTrue(rangeRes.content.contains("15: line-15"))

        val hugeInspector = GitHubRepoInspector.withFetcher { _, _, _ -> "x".repeat(10_000) }
        val hugeReadTool = hugeInspector.createTools(AgentBudgetConfig()).first { it.definition.name == "github_read_file" }
        val hugeRes = hugeReadTool.execute(
            JsonSafe.parse("""{"owner":"nameknow","repo":"titanium-ai","path":"Big.kt"}""").asObj()!!
        )
        assertTrue(hugeRes.content.length <= 6_000)
        assertTrue(hugeRes.content.contains("kırpıldı"))
    }
}
