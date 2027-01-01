package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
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
import java.net.URLDecoder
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
    private val httpRequester: WebHttpRequester? = null
) {

    fun asAppTool(providerOverride: WebSearchProvider? = null): AppTool = object : AppTool {
        override val isReadOnly: Boolean = true
        override val traceType: TraceStepType = TraceStepType.WEB_SEARCH
        override val definition = ToolDefinition(
            name = "web_search",
            description = "Güncel web kaynaklarında arama yapar ve başlık, özet ile gerçek kaynak URL'lerini döndürür.",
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
                appendLine("Web Araması Sonuçları ('$query' · ${result.providerUsed.label}):")
                result.hits.forEachIndexed { idx, hit ->
                    appendLine("${idx + 1}. ${hit.title}")
                    appendLine("   URL: ${hit.url}")
                    if (hit.snippet.isNotBlank()) appendLine("   Özet: ${hit.snippet}")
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

    private suspend fun searchBrave(query: String, apiKey: String): WebSearchResult {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val endpoint = "https://api.search.brave.com/res/v1/web/search?q=$encoded&count=6"
        val headers = mapOf(
            "Accept" to "application/json",
            "X-Subscription-Token" to apiKey
        )
        val (err, http) = executeHttp("GET", endpoint, headers, null)
        if (err != null || http == null) return errorResult(query, err ?: "Brave Search bağlantısı kurulamadı.", WebSearchProvider.BRAVE)
        if (http.statusCode !in 200..299) {
            val detail = AiError.extractErrorDetail(http.body).ifBlank { "HTTP ${http.statusCode}" }
            return errorResult(query, "Brave Search API hatası: $detail", WebSearchProvider.BRAVE)
        }
        val root = JsonSafe.parse(http.body).asObj()
            ?: return errorResult(query, "Brave Search JSON yanıtı ayrıştırılamadı.", WebSearchProvider.BRAVE)
        val resultsArr = root.obj("web").arr("results") ?: emptyList()
        val hits = resultsArr.mapNotNull { el ->
            val item = el.asObj() ?: return@mapNotNull null
            val title = item.str("title")?.trim().orEmpty()
            val url = item.str("url")?.trim().orEmpty()
            if (title.isBlank() || url.isBlank()) return@mapNotNull null
            WebSearchHit(title, url, item.str("description")?.trim().orEmpty())
        }.take(6)
        return successResult(query, hits, WebSearchProvider.BRAVE)
    }

    private suspend fun searchTavily(query: String, apiKey: String): WebSearchResult {
        val endpoint = "https://api.tavily.com/search"
        val headers = mapOf(
            "Content-Type" to "application/json",
            "Accept" to "application/json",
            "Authorization" to "Bearer $apiKey"
        )
        val payload = buildJsonObject {
            put("query", query.trim())
            put("max_results", 6)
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
        val resultsArr = root.arr("results") ?: emptyList()
        val hits = resultsArr.mapNotNull { el ->
            val item = el.asObj() ?: return@mapNotNull null
            val title = item.str("title")?.trim().orEmpty()
            val url = item.str("url")?.trim().orEmpty()
            if (title.isBlank() || url.isBlank()) return@mapNotNull null
            WebSearchHit(title, url, item.str("content")?.trim().orEmpty().take(320))
        }.take(6)
        return successResult(query, hits, WebSearchProvider.TAVILY)
    }

    private suspend fun searchDuckDuckGo(query: String): WebSearchResult {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val endpoint = "https://html.duckduckgo.com/html/?q=$encoded"
        val headers = mapOf("User-Agent" to "Mozilla/5.0 (Linux; Android 15) TitaniumAI/3.4")
        val (err, http) = executeHttp("GET", endpoint, headers, null)
        if (err != null || http == null) return errorResult(query, err ?: "DuckDuckGo bağlantısı kurulamadı.", WebSearchProvider.DUCKDUCKGO)
        if (http.statusCode !in 200..299) {
            return errorResult(query, "Web arama servisi HTTP ${http.statusCode} hatası döndürdü.", WebSearchProvider.DUCKDUCKGO)
        }
        val html = http.body
        if (html.isBlank()) {
            return errorResult(query, "Web arama yanıtı boş döndü ve ayrıştırılamadı.", WebSearchProvider.DUCKDUCKGO)
        }
        val hits = parseDuckDuckGoHtml(html)
        if (hits.isEmpty() && looksLikeBlockedOrUnparseableHtml(html)) {
            return errorResult(
                query,
                "Web arama yanıtı ayrıştırılamadı (bot doğrulaması veya beklenmeyen HTML biçimi).",
                WebSearchProvider.DUCKDUCKGO
            )
        }
        return successResult(query, hits, WebSearchProvider.DUCKDUCKGO)
    }

    private suspend fun executeHttp(
        method: String,
        endpoint: String,
        headers: Map<String, String>,
        body: String?
    ): Pair<String?, WebHttpResponse?> {
        return try {
            val response = if (httpRequester != null) {
                httpRequester.invoke(method, endpoint, headers, body)
            } else {
                defaultRequest(method, endpoint, headers, body)
            }
            null to response
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            AiError.classifyThrowable(t).userMessage to null
        }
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

    private fun looksLikeBlockedOrUnparseableHtml(html: String): Boolean {
        val lower = html.lowercase()
        if (lower.contains("anomaly-modal") || lower.contains("captcha") || lower.contains("bots use duckduckgo")) {
            return true
        }
        val hasMarker = lower.contains("no-results") || lower.contains("result__body") ||
            lower.contains("id=\"links\"") || lower.contains("class=\"results")
        return !hasMarker
    }

    internal fun parseDuckDuckGoHtml(html: String): List<WebSearchHit> {
        val linkRegex = Regex(
            """<a[^>]*class="result__a"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        val snippetRegex = Regex(
            """class="result__snippet"[^>]*>(.*?)</(?:a|div|span)>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        val links = linkRegex.findAll(html).take(6).toList()
        val snippets = snippetRegex.findAll(html).map { stripTags(it.groupValues[1]) }.take(6).toList()
        return links.mapIndexedNotNull { idx, match ->
            val title = stripTags(match.groupValues[2])
            if (title.isBlank()) return@mapIndexedNotNull null
            WebSearchHit(title, resolveDuckDuckGoUrl(match.groupValues[1]), snippets.getOrNull(idx).orEmpty())
        }
    }

    internal fun resolveDuckDuckGoUrl(rawHref: String): String {
        val unescaped = rawHref.replace("&amp;", "&").trim()
        val uddgMatch = Regex("""[?&]uddg=([^&]+)""").find(unescaped)
        if (uddgMatch != null) {
            return runCatching { URLDecoder.decode(uddgMatch.groupValues[1], "UTF-8") }.getOrDefault(unescaped)
        }
        return if (unescaped.startsWith("//")) "https:$unescaped" else unescaped
    }

    private fun stripTags(raw: String): String = raw
        .replace(Regex("<[^>]+>"), " ")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#x27;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace(Regex("\\s+"), " ")
        .trim()
}
