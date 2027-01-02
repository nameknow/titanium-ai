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
        private val HEADING_PREFIX = Regex("^#{1,6}\\s+")
        private val GENERIC_PRICE_HEADER = Regex(
            "^(en ucuz|fiyatları ve modelleri|fiyat listesi)\\b",
            RegexOption.IGNORE_CASE
        )
        private val PRICE_NUMBER_REGEX = Regex("\\d[\\d.,]*\\s*(tl|₺|usd|\\$|€)", RegexOption.IGNORE_CASE)

        const val TOOL_DESCRIPTION: String =
            "Web kaynaklarında arama yapar; başlık, yayın tarihi, özet ve kaynak URL'lerini döndürür. " +
                "PASİF İZİN: Bu araç yalnızca güncel fiyat, canlı veri, son gelişme, dış doküman veya doğrulama gerektiğinde kullanılmalıdır; " +
                "normal sohbet, eleştirel inceleme, mimari tasarım, fikir geliştirme, iş parçalama ve metin düzenlemede arama YAPMA. " +
                "Araştırma yöntemi: Fiyat, ürün veya doküman gibi canlı güncellenen sayfalarda ilk aramayı geniş ve " +
                "niyet odaklı yap (örn. \"RTX 5070 ekran kartı fiyat TL satın al\") ve time_range KOYMA " +
                "(time_range yayın tarihine göre filtreler, mağaza sayfalarını gizler; yalnızca haber, duyuru veya " +
                "son olaylar için kullan). Eski çıkış/lansman (MSRP) haberlerini güncel piyasa fiyatı gibi sunma; " +
                "ilk arama sadece haber getirirse ikincil adımda canlı karşılaştırma/mağaza veya birincil kaynaklara " +
                "yönel (ör. TR fiyat: epey.com, akakce.com, cimri.com, incehesap.com, itopya.com, vatanbilgisayar.com; " +
                "yazılım: resmi dokümanlar/github.com; finans: resmi kurumlar; haber: reuters.com, aa.com.tr, bbc.com). " +
                "Aynı domain'i art arda tekrar sorgulama; özette doğru URL var ama detay/fiyat kesikse web_read_page " +
                "aracıyla sayfayı oku."

        const val TOOL_INPUT_SCHEMA: String =
            """{"type":"object","properties":{""" +
                """"query":{"type":"string","description":"Arama sorgusu"},""" +
                """"time_range":{"type":"string","enum":["day","week","month","year"],""" +
                """"description":"İsteğe bağlı zaman aralığı filtresi (yalnızca haber/duyuru/son olaylar için)"},""" +
                """"include_domains":{"type":"array","items":{"type":"string"},""" +
                """"description":"İsteğe bağlı öncelikli alan adları (örn. [\"epey.com\", \"akakce.com\"])"},""" +
                """"topic":{"type":"string","enum":["general","news"],""" +
                """"description":"İsteğe bağlı konu kategorisi"}},"required":["query"]}"""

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

        fun canonicalUrlKey(url: String): String =
            url.trim().lowercase()
                .substringBefore('#')
                .removePrefix("https://")
                .removePrefix("http://")
                .removePrefix("www.")
                .trimEnd('/')

        fun stripLeadingTitleNoise(snippet: String, title: String): String {
            val lines = snippet.replace("\r\n", "\n").split("\n")
            val kept = mutableListOf<String>()
            var stripping = true
            val normTitle = title.replace(Regex("\\s+"), " ").trim().lowercase()
            for (rawLine in lines) {
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty()) continue
                val withoutHashes = trimmed.replace(HEADING_PREFIX, "").trim()
                val hasPrice = PRICE_NUMBER_REGEX.containsMatchIn(withoutHashes)
                val isHeading = trimmed.startsWith("#")
                val isRepeatedTitle = normTitle.length >= 6 &&
                    withoutHashes.lowercase().let { it == normTitle || normTitle.startsWith(it) || it.startsWith(normTitle) }
                val isGenericHeader = GENERIC_PRICE_HEADER.containsMatchIn(withoutHashes)
                if (stripping && !hasPrice && (isHeading || isRepeatedTitle || isGenericHeader)) {
                    continue
                }
                stripping = false
                kept.add(withoutHashes)
            }
            val joined = kept.joinToString(" ").replace(Regex("\\s+"), " ").trim()
            if (joined.isNotBlank()) return joined
            return snippet.replace(Regex("(^|\\s)#{1,6}\\s+"), " ").replace(Regex("\\s+"), " ").trim()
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
