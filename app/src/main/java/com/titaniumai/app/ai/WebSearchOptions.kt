package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asPrim
import com.titaniumai.app.ai.JsonSafe.str
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull

data class WebSearchOptions(
    val timeRange: String? = null,
    val includeDomains: List<String> = emptyList(),
    val topic: String? = null
) {
    fun toBraveFreshness(): String? = when (timeRange) {
        "day" -> "pd"
        "week" -> "pw"
        "month" -> "pm"
        "year" -> "py"
        else -> null
    }

    fun toDdgDf(): String? = when (timeRange) {
        "day" -> "d"
        "week" -> "w"
        "month" -> "m"
        "year" -> "y"
        else -> null
    }

    fun applySiteOperators(query: String): String {
        val cleanQuery = query.trim()
        if (includeDomains.isEmpty()) return cleanQuery
        val siteExpr = if (includeDomains.size == 1) {
            "site:${includeDomains.first()}"
        } else {
            includeDomains.joinToString(prefix = "(", postfix = ")", separator = " OR ") { "site:$it" }
        }
        return "$cleanQuery $siteExpr"
    }

    companion object {
        private val VALID_TIME_RANGES = setOf("day", "week", "month", "year")
        private val VALID_TOPICS = setOf("general", "news")
        private val ISO_DATE_PREFIX = Regex("^(\\d{4}-\\d{2}-\\d{2})(?:[T\\s].*)?$")

        const val TOOL_DESCRIPTION: String =
            "Güncel web kaynaklarında arama yapar ve başlık, yayın tarihi, kısa özet ile kaynak URL'lerini döndürür. " +
                "Kaynak pusulası: TR fiyat/donanım/elektronik için epey.com, akakce.com, cimri.com, itopya.com, " +
                "incehesap.com, vatanbilgisayar.com, hepsiburada.com (eski çıkış MSRP haberlerini güncel fiyat gibi " +
                "sunma; time_range:\"month\" + include_domains kullan); yazılım/API için resmi dokümanlar, github.com, " +
                "developer.android.com; finans/döviz için tcmb.gov.tr, kap.org.tr, bloomberght.com; haber için " +
                "reuters.com, apnews.com, aa.com.tr, bbc.com; bilim/akademik için arxiv.org, pubmed.ncbi.nlm.nih.gov. " +
                "Canlı satış fiyatı bulunamazsa bunu açıkça belirt, aynı haber sitelerini tekrar tekrar sorgulama."

        const val TOOL_INPUT_SCHEMA: String =
            """{"type":"object","properties":{"query":{"type":"string","description":"Arama sorgusu"},"time_range":{"type":"string","enum":["day","week","month","year"],"description":"İsteğe bağlı zaman aralığı filtresi"},"include_domains":{"type":"array","items":{"type":"string"},"description":"İsteğe bağlı öncelikli alan adları (örn. [\"epey.com\", \"akakce.com\"])"},"topic":{"type":"string","enum":["general","news"],"description":"İsteğe bağlı konu kategorisi"}},"required":["query"]}"""

        fun fromArgs(args: JsonObject): WebSearchOptions {
            val rawTime = args.str("time_range")?.trim()?.lowercase()
            val timeRange = rawTime?.takeIf { it in VALID_TIME_RANGES }
            val rawTopic = args.str("topic")?.trim()?.lowercase()
            val topic = rawTopic?.takeIf { it in VALID_TOPICS }
            val domains = (args.arr("include_domains") ?: emptyList())
                .mapNotNull { el -> normalizeDomain(el.asPrim()?.contentOrNull.orEmpty()) }
                .distinct()
                .take(6)
            return WebSearchOptions(timeRange = timeRange, includeDomains = domains, topic = topic)
        }

        fun normalizeDomain(raw: String): String? {
            val trimmed = raw.trim().lowercase()
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore('/')
                .substringBefore('?')
                .removePrefix("www.")
                .trim()
            if (trimmed.isBlank() || !trimmed.contains('.') || trimmed.any { it.isWhitespace() }) return null
            return trimmed
        }

        fun normalizePublishedDate(raw: String): String {
            val compact = raw.replace(Regex("\\s+"), " ").trim()
            if (compact.isBlank()) return ""
            val iso = ISO_DATE_PREFIX.matchEntire(compact)
            if (iso != null) return iso.groupValues[1]
            return compact.take(32).trimEnd()
        }
    }
}
