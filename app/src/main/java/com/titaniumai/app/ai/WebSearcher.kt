package com.titaniumai.app.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class WebSearchResult(
    val query: String,
    val snippets: List<String>,
    val traceSummary: String
)

class WebSearcher {
    suspend fun search(query: String): WebSearchResult = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = URL("https://html.duckduckgo.com/html/?q=$encoded")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15) TitaniumAI/1.0")
        }

        val html = runCatching {
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrDefault("")
        conn.disconnect()

        val titleRegex = Regex("""class="result__a"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
        val snippetRegex = Regex("""class="result__snippet"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)

        val titles = titleRegex.findAll(html).map { stripTags(it.groupValues[1]) }.take(5).toList()
        val bodies = snippetRegex.findAll(html).map { stripTags(it.groupValues[1]) }.take(5).toList()

        val combined = titles.indices.map { idx ->
            val t = titles[idx]
            val b = bodies.getOrNull(idx).orEmpty()
            if (b.isNotBlank()) "- $t: $b" else "- $t"
        }

        val trace = buildString {
            appendLine("Sorgu: $query")
            if (combined.isEmpty()) {
                appendLine("Canlı web sonucu alınamadı; model mevcut bilgisiyle devam ediyor.")
            } else {
                combined.forEach { appendLine(it) }
            }
        }.trim()

        WebSearchResult(query = query, snippets = combined, traceSummary = trace)
    }

    private fun stripTags(raw: String): String {
        return raw
            .replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#x27;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
