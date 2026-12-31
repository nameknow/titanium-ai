package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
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
    val traceSummary: String
)

class WebSearcher {

    fun asAppTool(): AppTool = object : AppTool {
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
                    isError = true
                )
            }
            val result = search(query)
            if (result.hits.isEmpty()) {
                return ToolExecutionResult(
                    content = "Web araması ('$query') için sonuç bulunamadı.",
                    summary = "'$query' — sonuç bulunamadı",
                    isError = false
                )
            }
            val formatted = buildString {
                appendLine("Web Araması Sonuçları ('$query'):")
                result.hits.forEachIndexed { idx, hit ->
                    appendLine("${idx + 1}. ${hit.title}")
                    appendLine("   URL: ${hit.url}")
                    if (hit.snippet.isNotBlank()) appendLine("   Özet: ${hit.snippet}")
                }
            }.trim()
            val clickableSources = result.hits.map { hit ->
                if (hit.url.startsWith("http")) "[${hit.title}](${hit.url})" else hit.title
            }
            return ToolExecutionResult(
                content = formatted,
                summary = "'$query' (${result.hits.size} kaynak)",
                sources = clickableSources
            )
        }
    }

    suspend fun search(query: String): WebSearchResult = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = URL("https://html.duckduckgo.com/html/?q=$encoded")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15) TitaniumAI/3.0")
        }

        val html = runCatching {
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrDefault("")
        conn.disconnect()

        val hits = parseDuckDuckGoHtml(html)
        val trace = buildString {
            appendLine("Sorgu: $query")
            if (hits.isEmpty()) {
                appendLine("Canlı web sonucu alınamadı.")
            } else {
                hits.forEach { hit ->
                    if (hit.url.startsWith("http")) appendLine("- [${hit.title}](${hit.url})")
                    else appendLine("- ${hit.title}")
                }
            }
        }.trim()

        WebSearchResult(query = query, hits = hits, traceSummary = trace)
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
            val rawHref = match.groupValues[1]
            val title = stripTags(match.groupValues[2])
            if (title.isBlank()) return@mapIndexedNotNull null
            val resolvedUrl = resolveDuckDuckGoUrl(rawHref)
            WebSearchHit(
                title = title,
                url = resolvedUrl,
                snippet = snippets.getOrNull(idx).orEmpty()
            )
        }
    }

    internal fun resolveDuckDuckGoUrl(rawHref: String): String {
        val unescaped = rawHref.replace("&amp;", "&").trim()
        val uddgMatch = Regex("""[?&]uddg=([^&]+)""").find(unescaped)
        if (uddgMatch != null) {
            return runCatching { URLDecoder.decode(uddgMatch.groupValues[1], "UTF-8") }.getOrDefault(unescaped)
        }
        return when {
            unescaped.startsWith("//") -> "https:$unescaped"
            else -> unescaped
        }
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
