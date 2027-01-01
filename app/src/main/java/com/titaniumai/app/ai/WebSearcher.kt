package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.agent.AgentBudgetConfig
import com.titaniumai.app.ai.trace.TraceSource
import com.titaniumai.app.ai.trace.TraceStepType
import com.titaniumai.app.data.SecretStore
import com.titaniumai.app.data.WebSearchProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class WebSearchHit(
    val title: String,
    val url: String,
    val snippet: String
)

data class WebSearchResult(
    val query: String,
    val hits: List<WebSearchHit>,
    val traceSummary: String,
    val errorMessage: String? = null,
    val providerUsed: WebSearchProvider = WebSearchProvider.DUCKDUCKGO
)

data class WebHttpResponse(
    val statusCode: Int,
    val body: String
)

typealias WebHttpRequester = suspend (
    method: String,
    url: String,
    headers: Map<String, String>,
    body: String?
) -> WebHttpResponse

class WebSearcher(
    private val secretStore: SecretStore? = null,
    private val providerSelector: () -> WebSearchProvider = { WebSearchProvider.AUTO },
    private val httpRequester: WebHttpRequester? = null,
    private val budgetConfig: AgentBudgetConfig = AgentBudgetConfig()
) {

    fun asAppTool(providerOverride: WebSearchProvider? = null): AppTool = object : AppTool {
        override val isReadOnly: Boolean = true
        override val traceType: TraceStepType = TraceStepType.WEB_SEARCH
        override val definition = ToolDefinition(
            name = "web_search",
            description = "Güncel web kaynaklarında arama yapar ve başlık, kısa özet ile kaynak URL'lerini döndürür.",
            inputSchemaJson = """{"type":"object","properties":{"query":{"type":"string","description":"Arama sorgusu"}},"required":["query"]}"""
        )

        override suspend fun execute(args: JsonObject): ToolExecutionResult {
            val query = args.str("query")?.trim().orEmpty()
            if (query.isBlank()) {
                return ToolExecutionResult(
                    content = "Hata: 'query' parametresi boş olamaz.",
                    summary = "Boş web arama sorgusu",
                    isError = true,
                    traceType = TraceStepType.WEB_SEARCH
                )
            }
            val result = search(query, providerOverride ?: providerSelector())
            if (!result.errorMessage.isNullOrBlank()) {
                return ToolExecutionResult(
                    content = "Web araması başarısız ('$query'): ${result.errorMessage}",
                    summary = "Web araması başarısız: ${result.errorMessage}",
                    isError = true,
                    traceType = TraceStepType.WEB_SEARCH
                )
            }
            if (result.hits.isEmpty()) {
                return ToolExecutionResult(
                    content = "Web araması ('$query') için sonuç bulunamadı.",
                    summary = "Web araması · sonuç bulunamadı",
                    isError = false,
                    traceType = TraceStepType.WEB_SEARCH
                )
            }
            val formatted = buildString {
                result.hits.forEachIndexed { idx, hit ->
                    append("[${idx + 1}] ${hit.title} | ${hit.url}\n")
                    if (hit.snippet.isNotBlank()) append("${hit.snippet}\n")
                }
            }.trim()
            val clickableSources = result.hits.map { hit ->
                if (hit.url.startsWith("http")) "[${hit.title}](${hit.url})" else hit.title
            }
            val traceSources = result.hits
                .filter { it.url.startsWith("http://", ignoreCase = true) || it.url.startsWith("https://", ignoreCase = true) }
                .map { TraceSource.fromUrl(it.title, it.url) }
            return ToolExecutionResult(
                content = formatted,
                summary = "Web araması · ${result.hits.size} kaynak",
                sources = clickableSources,
                traceSources = traceSources,
                traceType = TraceStepType.WEB_SEARCH
            )
        }
    }

    suspend fun search(
        query: String,
        preferredProvider: WebSearchProvider = providerSelector()
    ): WebSearchResult = withContext(Dispatchers.IO) {
        val braveKey = secretStore?.getBraveApiKey().orEmpty().trim()
        val tavilyKey = secretStore?.getTavilyApiKey().orEmpty().trim()
        val resolved = resolveProvider(preferredProvider, braveKey, tavilyKey)
        when (resolved) {
            WebSearchProvider.BRAVE -> searchBrave(query, braveKey)
            WebSearchProvider.TAVILY -> searchTavily(query, tavilyKey)
            else -> searchDuckDuckGo(query)
        }
    }

    internal fun resolveProvider(
        preferred: WebSearchProvider,
        braveKey: String,
        tavilyKey: String
    ): WebSearchProvider = when (preferred) {
        WebSearchProvider.BRAVE -> if (braveKey.isNotBlank()) WebSearchProvider.BRAVE else WebSearchProvider.DUCKDUCKGO
        WebSearchProvider.TAVILY -> if (tavilyKey.isNotBlank()) WebSearchProvider.TAVILY else WebSearchProvider.DUCKDUCKGO
        WebSearchProvider.DUCKDUCKGO -> WebSearchProvider.DUCKDUCKGO
        WebSearchProvider.AUTO -> when {
            tavilyKey.isNotBlank() -> WebSearchProvider.TAVILY
            braveKey.isNotBlank() -> WebSearchProvider.BRAVE
            else -> WebSearchProvider.DUCKDUCKGO
        }
    }

    internal fun normalizeHits(raw: List<WebSearchHit>): List<WebSearchHit> {
        val seenDomains = mutableSetOf<String>()
        val maxHits = budgetConfig.maxWebResults.coerceAtLeast(1)
        val maxSnippet = budgetConfig.maxWebSnippetChars.coerceAtLeast(24)
        return raw.mapNotNull { hit ->
            val cleanTitle = hit.title.replace(Regex("\\s+"), " ").trim()
            val cleanUrl = hit.url.trim()
            if (cleanTitle.isBlank() || cleanUrl.isBlank()) return@mapNotNull null
            val domainKey = TraceSource.extractDomain(cleanUrl).ifBlank { cleanUrl.lowercase() }
            if (!seenDomains.add(domainKey)) return@mapNotNull null
            val compactSnippet = hit.snippet.replace(Regex("\\s+"), " ").trim().let { s ->
                if (s.length > maxSnippet) s.take((maxSnippet - 3).coerceAtLeast(0)).trimEnd() + "..." else s
            }
            WebSearchHit(cleanTitle, cleanUrl, compactSnippet)
        }.take(maxHits)
    }

    private suspend fun searchBrave(query: String, apiKey: String): WebSearchResult {
        val fetchCount = (budgetConfig.maxWebResults * 2).coerceAtLeast(4)
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val endpoint = "https://api.search.brave.com/res/v1/web/search?q=$encoded&count=$fetchCount"
        val headers = mapOf("Accept" to "application/json", "X-Subscription-Token" to apiKey)
        val (err, http) = executeHttp("GET", endpoint, headers, null)
        if (err != null || http == null) return errorResult(query, err ?: "Brave Search bağlantısı kurulamadı.", WebSearchProvider.BRAVE)
        if (http.statusCode !in 200..299) {
            val detail = AiError.extractErrorDetail(http.body).ifBlank { "HTTP ${http.statusCode}" }
            return errorResult(query, "Brave Search API hatası: $detail", WebSearchProvider.BRAVE)
        }
        val root = JsonSafe.parse(http.body).asObj()
            ?: return errorResult(query, "Brave Search JSON yanıtı ayrıştırılamadı.", WebSearchProvider.BRAVE)
        val rawHits = (root.obj("web").arr("results") ?: emptyList()).mapNotNull { el ->
            val item = el.asObj() ?: return@mapNotNull null
            WebSearchHit(item.str("title").orEmpty(), item.str("url").orEmpty(), item.str("description").orEmpty())
        }
        return successResult(query, normalizeHits(rawHits), WebSearchProvider.BRAVE)
    }

    private suspend fun searchTavily(query: String, apiKey: String): WebSearchResult {
        val fetchCount = (budgetConfig.maxWebResults * 2).coerceAtLeast(4)
        val endpoint = "https://api.tavily.com/search"
        val headers = mapOf(
            "Content-Type" to "application/json",
            "Accept" to "application/json",
            "Authorization" to "Bearer $apiKey"
        )
        val payload = buildJsonObject {
            put("query", query.trim())
            put("max_results", fetchCount)
            put("search_depth", "basic")
        }.toString()
        val (err, http) = executeHttp("POST", endpoint, headers, payload)
        if (err != null || http == null) return errorResult(query, err ?: "Tavily bağlantısı kurulamadı.", WebSearchProvider.TAVILY)
        if (http.statusCode !in 200..299) {
            val detail = AiError.extractErrorDetail(http.body).ifBlank { "HTTP ${http.statusCode}" }
            return errorResult(query, "Tavily API hatası: $detail", WebSearchProvider.TAVILY)
        }
        val root = JsonSafe.parse(http.body).asObj()
            ?: return errorResult(query, "Tavily JSON yanıtı ayrıştırılamadı.", WebSearchProvider.TAVILY)
        val rawHits = (root.arr("results") ?: emptyList()).mapNotNull { el ->
            val item = el.asObj() ?: return@mapNotNull null
            WebSearchHit(item.str("title").orEmpty(), item.str("url").orEmpty(), item.str("content").orEmpty())
        }
        return successResult(query, normalizeHits(rawHits), WebSearchProvider.TAVILY)
    }

    private suspend fun searchDuckDuckGo(query: String): WebSearchResult {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val endpoint = "https://html.duckduckgo.com/html/?q=$encoded"
        val headers = mapOf("User-Agent" to "Mozilla/5.0 (Linux; Android 15) TitaniumAI/3.5")
        val (err, http) = executeHttp("GET", endpoint, headers, null)
        if (err != null || http == null) return errorResult(query, err ?: "DuckDuckGo bağlantısı kurulamadı.", WebSearchProvider.DUCKDUCKGO)
        if (http.statusCode !in 200..299) {
            return errorResult(query, "Web arama servisi HTTP ${http.statusCode} hatası döndürdü.", WebSearchProvider.DUCKDUCKGO)
        }
        val html = http.body
        if (html.isBlank()) {
            return errorResult(query, "Web arama yanıtı boş döndü ve ayrıştırılamadı.", WebSearchProvider.DUCKDUCKGO)
        }
        val rawHits = parseDuckDuckGoHtml(html)
        if (rawHits.isEmpty() && WebSearchHtmlParser.looksLikeBlockedOrUnparseableHtml(html)) {
            return errorResult(
                query,
                "Web arama yanıtı ayrıştırılamadı (bot doğrulaması veya beklenmeyen HTML biçimi).",
                WebSearchProvider.DUCKDUCKGO
            )
        }
        return successResult(query, normalizeHits(rawHits), WebSearchProvider.DUCKDUCKGO)
    }

    private suspend fun executeHttp(
        method: String,
        endpoint: String,
        headers: Map<String, String>,
        body: String?
    ): Pair<String?, WebHttpResponse?> = try {
        val response = httpRequester?.invoke(method, endpoint, headers, body)
            ?: defaultRequest(method, endpoint, headers, body)
        null to response
    } catch (c: CancellationException) {
        throw c
    } catch (t: Throwable) {
        AiError.classifyThrowable(t).userMessage to null
    }

    private fun defaultRequest(
        method: String,
        endpoint: String,
        headers: Map<String, String>,
        body: String?
    ): WebHttpResponse {
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 15_000
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            if (body != null) doOutput = true
        }
        return try {
            if (body != null) conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            WebHttpResponse(code, text)
        } finally {
            conn.disconnect()
        }
    }

    private fun successResult(query: String, hits: List<WebSearchHit>, provider: WebSearchProvider): WebSearchResult {
        val trace = buildString {
            appendLine("Sorgu (${provider.label}): $query")
            if (hits.isEmpty()) appendLine("Sonuç bulunamadı.")
            else hits.forEach { hit ->
                if (hit.url.startsWith("http")) appendLine("- [${hit.title}](${hit.url})")
                else appendLine("- ${hit.title}")
            }
        }.trim()
        return WebSearchResult(query = query, hits = hits, traceSummary = trace, providerUsed = provider)
    }

    private fun errorResult(query: String, errMsg: String, provider: WebSearchProvider) = WebSearchResult(
        query = query,
        hits = emptyList(),
        traceSummary = "Sorgu (${provider.label}): $query\nHata: $errMsg",
        errorMessage = errMsg,
        providerUsed = provider
    )

    internal fun parseDuckDuckGoHtml(html: String): List<WebSearchHit> =
        WebSearchHtmlParser.parseDuckDuckGoHtml(html, (budgetConfig.maxWebResults * 2).coerceAtLeast(4))

    internal fun resolveDuckDuckGoUrl(rawHref: String): String =
        WebSearchHtmlParser.resolveDuckDuckGoUrl(rawHref)
}
