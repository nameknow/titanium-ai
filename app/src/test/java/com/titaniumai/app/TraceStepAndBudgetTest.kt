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
import com.titaniumai.app.ai.WebPageReader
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
import org.junit.Assert.assertFalse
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

    private fun testSecrets(tavily: String = "tvly-test", brave: String = "brave-test") = object : SecretStore {
        override fun getApiKey(provider: ProviderId) = ""
        override fun getBaseUrl(provider: ProviderId) = ""
        override fun getGitHubToken() = ""
        override fun getTavilyApiKey() = tavily
        override fun getBraveApiKey() = brave
        override fun getMcpToken(serverId: String) = ""
        override fun hasMcpToken(serverId: String) = false
        override fun saveMcpToken(serverId: String, token: String) = Unit
        override fun deleteMcpToken(serverId: String) = Unit
    }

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
                id = "m6", sessionId = "s5", role = MessageRole.ASSISTANT,
                content = "Yeni yapısal yanıt", createdAt = 6000L, traceSteps = sampleSteps
            )
            db.upsertMessage(v6Msg)
            val loadedV6 = db.listMessages("s5").first { it.id == "m6" }
            assertEquals(sampleSteps, loadedV6.traceSteps)
            assertEquals("https://www.kotlinlang.org/docs/home.html", loadedV6.traceSteps.single().sources.single().url)
        }

        val parsedLegacy = TraceStepCodec.fromLegacyMarkdown(
            "**web_search**: 2 kaynak\n- [Kotlin](https://www.kotlinlang.org/docs)\n- [Compose](https://developer.android.com/compose)\n\n**mcp_github**: bağlantı hatası"
        )
        assertEquals(2, parsedLegacy.size)
        assertEquals(TraceStepType.WEB_SEARCH, parsedLegacy[0].type)
        assertEquals(2, parsedLegacy[0].sources.size)
        assertEquals("kotlinlang.org", parsedLegacy[0].sources[0].domain)
        assertEquals(TraceStepType.MCP, parsedLegacy[1].type)
        assertEquals(TraceStepStatus.FAILED, parsedLegacy[1].status)
    }

    @Test
    fun webSearcherPreservesPriceAt220CharsStripsHeadingNoiseAndEnforcesUrlAndDomainDedupRules() = runTest {
        val pad = "x".repeat(160)
        val noisyPriceSnippet = "# RTX 5070 Fiyatları\\n## En Ucuz RTX 5070 Fiyatları ve Modelleri\\n$pad Canlı mağaza fiyatı: 29.999 TL stokta."
        val longSnippet = "b".repeat(700)
        val generalJson = """
            {
              "results": [
                {"title":"RTX 5070 Fiyatları","url":"https://www.akakce.com/ekran-karti/rtx-5070.html","content":"$noisyPriceSnippet"},
                {"title":"Aynı URL Tekrar","url":"https://akakce.com/ekran-karti/rtx-5070.html#fiyat","content":"elenmeli"},
                {"title":"Akakçe İkinci Ürün","url":"https://www.akakce.com/ekran-karti/rtx-5070-ti.html","content":"$longSnippet"},
                {"title":"Akakçe Üçüncü Ürün","url":"https://www.akakce.com/ekran-karti/rtx-5070-oc.html","content":"genelde elenmeli"},
                {"title":"Epey Ürün","url":"https://www.epey.com/ekran-karti/rtx-5070.html","content":"kısa özet"},
                {"title":"İncehesap Ürün","url":"https://www.incehesap.com/rtx-5070","content":"stokta"}
              ]
            }
        """.trimIndent()
        val generalSearcher = WebSearcher(
            secretStore = testSecrets(),
            providerSelector = { WebSearchProvider.TAVILY },
            httpRequester = { _, _, _, _ -> WebHttpResponse(200, generalJson) }
        )

        val generalRes = generalSearcher.asAppTool(WebSearchProvider.TAVILY).execute(
            JsonSafe.parse("""{"query":"RTX 5070 fiyat TL"}""").asObj()!!
        )
        assertEquals(TraceStepType.WEB_SEARCH, generalRes.traceType)
        assertEquals(4, generalRes.traceSources.size)
        assertEquals(
            listOf("akakce.com", "akakce.com", "epey.com", "incehesap.com"),
            generalRes.traceSources.map { it.domain }
        )
        assertTrue(generalRes.content.contains("29.999 TL"))
        assertFalse(generalRes.content.contains("## En Ucuz"))
        val secondSnippet = generalRes.content.lineSequence().drop(3).first()
        assertTrue(secondSnippet.length <= 520)
        assertTrue(secondSnippet.endsWith("..."))

        val domainJson = """
            {
              "results": [
                {"title":"Ürün 1","url":"https://www.epey.com/ekran-karti/a.html","content":"28.500 TL"},
                {"title":"Ürün 2","url":"https://www.epey.com/ekran-karti/b.html","content":"29.500 TL"},
                {"title":"Ürün 3","url":"https://www.epey.com/ekran-karti/c.html","content":"30.500 TL"},
                {"title":"Ürün 4","url":"https://www.epey.com/ekran-karti/d.html","content":"31.500 TL"},
                {"title":"Ürün 5","url":"https://www.epey.com/ekran-karti/e.html","content":"limit dışı"}
              ]
            }
        """.trimIndent()
        val domainSearcher = WebSearcher(
            secretStore = testSecrets(),
            providerSelector = { WebSearchProvider.TAVILY },
            httpRequester = { _, _, _, _ -> WebHttpResponse(200, domainJson) }
        )
        val domainRes = domainSearcher.asAppTool(WebSearchProvider.TAVILY).execute(
            JsonSafe.parse("""{"query":"RTX 5070","include_domains":["epey.com"]}""").asObj()!!
        )
        assertEquals(4, domainRes.traceSources.size)
        assertTrue(domainRes.traceSources.all { it.domain == "epey.com" })
    }

    @Test
    fun webSearcherMapsTimeRangeIncludeDomainsPublishedDateAndFallsBackInTwoStagesWhenEmpty() = runTest {
        val capturedPayloads = mutableListOf<String>()
        val tavilySearcher = WebSearcher(
            secretStore = testSecrets(),
            providerSelector = { WebSearchProvider.TAVILY },
            httpRequester = { _, _, _, body ->
                capturedPayloads.add(body.orEmpty())
                if (capturedPayloads.size < 3) {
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
        assertEquals(3, capturedPayloads.size)
        val req1 = JsonSafe.parse(capturedPayloads[0]).asObj()!!
        assertEquals("month", req1.str("time_range"))
        assertEquals("news", req1.str("topic"))
        assertEquals(true, req1.bool("include_published_date"))
        assertEquals(listOf("epey.com", "akakce.com"), req1.arr("include_domains")?.mapNotNull { it.asPrim()?.contentOrNull })
        val req2 = JsonSafe.parse(capturedPayloads[1]).asObj()!!
        assertEquals("month", req2.str("time_range"))
        assertNull(req2.arr("include_domains"))
        val req3 = JsonSafe.parse(capturedPayloads[2]).asObj()!!
        assertNull(req3.str("time_range"))
        assertNull(req3.arr("include_domains"))
        assertTrue(tavilyRes.content.startsWith("[1] RTX 5070 Fiyatı (2026-12-28) | https://www.epey.com/ekran-karti/rtx-5070.html"))

        val capturedUrls = mutableListOf<String>()
        val braveSearcher = WebSearcher(
            secretStore = testSecrets(),
            providerSelector = { WebSearchProvider.BRAVE },
            httpRequester = { _, url, _, _ ->
                capturedUrls.add(url)
                WebHttpResponse(200, """{"web":{"results":[{"title":"Brave Hit","url":"https://akakce.com/item","description":"Fiyat","age":"2 days ago"}]}}""")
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
    fun webPageReaderExtractsViaTavilyFallsBackToCleanHtmlAndClipsAt4000Chars() = runTest {
        val calls = mutableListOf<Pair<String, String>>()
        val tavilyReader = WebPageReader(
            secretStore = testSecrets(tavily = "tvly-key"),
            httpRequester = { method, url, _, body ->
                calls.add(method to url)
                if (url.contains("tavily.com/extract")) {
                    assertTrue(body.orEmpty().contains(""""format":"text""""))
                    WebHttpResponse(200, """{"results":[{"title":"Epey RTX 5070","raw_content":"Güncel fiyat: 29.999 TL"}]}""")
                } else {
                    WebHttpResponse(404, "")
                }
            }
        )
        val res1 = tavilyReader.asAppTool().execute(
            JsonSafe.parse("""{"url":"https://www.epey.com/ekran-karti/rtx-5070.html","query":"fiyat"}""").asObj()!!
        )
        assertFalse(res1.isError)
        assertEquals(TraceStepType.WEB_SEARCH, res1.traceType)
        assertEquals("epey.com", res1.traceSources.single().domain)
        assertTrue(res1.content.contains("29.999 TL"))
        assertEquals(1, calls.size)

        val hugeBody = "Güncel stok: " + "z".repeat(5_000)
        val fallbackReader = WebPageReader(
            secretStore = testSecrets(tavily = "tvly-key"),
            httpRequester = { _, url, _, _ ->
                if (url.contains("tavily.com/extract")) {
                    WebHttpResponse(500, """{"error":"down"}""")
                } else {
                    WebHttpResponse(
                        200,
                        "<html><head><title>Mağaza Sayfası</title><style>.x{color:red}</style><script>alert(1)</script></head><body><noscript>js</noscript><p>$hugeBody</p></body></html>"
                    )
                }
            }
        )
        val res2 = fallbackReader.asAppTool().execute(
            JsonSafe.parse("""{"url":"https://www.incehesap.com/rtx-5070"}""").asObj()!!
        )
        assertFalse(res2.isError)
        assertFalse(res2.content.contains("alert(1)"))
        assertFalse(res2.content.contains("color:red"))
        assertTrue(res2.content.contains("Güncel stok:"))
        val bodyPart = res2.content.substringAfter('\n')
        assertTrue(bodyPart.length <= WebPageReader.MAX_PAGE_CHARS)
        assertTrue(bodyPart.endsWith("..."))
    }

    @Test
    fun agentBudgetDefaultsAndGitHubReadFileRespectUnifiedLimitsAndLineRange() = runTest {
        assertEquals(6_000, AgentBudgetConfig.DEFAULT_MAX_SINGLE_OUTPUT_CHARS)
        assertEquals(18_000, AgentBudgetConfig.DEFAULT_MAX_TOTAL_OUTPUT_CHARS)
        assertEquals(4, AgentBudgetConfig.DEFAULT_MAX_WEB_RESULTS)
        assertEquals(520, AgentBudgetConfig.DEFAULT_MAX_WEB_SNIPPET_CHARS)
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
