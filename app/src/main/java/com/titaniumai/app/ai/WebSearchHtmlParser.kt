package com.titaniumai.app.ai

import java.net.URLDecoder

internal object WebSearchHtmlParser {

    fun looksLikeBlockedOrUnparseableHtml(html: String): Boolean {
        val lower = html.lowercase()
        if (lower.contains("anomaly-modal") || lower.contains("captcha") || lower.contains("bots use duckduckgo")) {
            return true
        }
        val hasMarker = lower.contains("no-results") || lower.contains("result__body") ||
            lower.contains("id=\"links\"") || lower.contains("class=\"results")
        return !hasMarker
    }

    fun parseDuckDuckGoHtml(html: String, maxRawHits: Int = 8): List<WebSearchHit> {
        val linkRegex = Regex(
            """<a[^>]*class="result__a"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        val snippetRegex = Regex(
            """class="result__snippet"[^>]*>(.*?)</(?:a|div|span)>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        val links = linkRegex.findAll(html).take(maxRawHits).toList()
        val snippets = snippetRegex.findAll(html).map { stripTags(it.groupValues[1]) }.take(maxRawHits).toList()
        return links.mapIndexedNotNull { idx, match ->
            val title = stripTags(match.groupValues[2])
            if (title.isBlank()) return@mapIndexedNotNull null
            WebSearchHit(title, resolveDuckDuckGoUrl(match.groupValues[1]), snippets.getOrNull(idx).orEmpty())
        }
    }

    fun resolveDuckDuckGoUrl(rawHref: String): String {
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
