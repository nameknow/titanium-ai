package com.titaniumai.app.ai.search

import com.titaniumai.app.ai.WebSearchHit
import com.titaniumai.app.ai.WebSearchOptions
import com.titaniumai.app.ai.trace.TraceSource
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class QueryIntent {
    PRICE_SHOPPING,
    NEWS_RECENCY,
    CODE_DOCS,
    GENERAL
}

data class PlannedSearchQuery(
    val query: String,
    val options: WebSearchOptions = WebSearchOptions()
)

data class PackedEvidence(
    val intent: QueryIntent,
    val formattedContext: String,
    val sources: List<TraceSource>,
    val rankedHits: List<WebSearchHit>
)

/**
 * Zero-token client-side intent classifier, query planner, local reranker,
 * and lost-in-the-middle evidence packer.
 */
object EvidencePacker {
    private val URL_REGEX = Regex("""https?://\S+""")
    private val NON_WORD_REGEX = Regex("""[^\p{L}\p{N}_]+""")
    private val ISO_DATE_REGEX = Regex("""(\d{4}-\d{2}-\d{2})""")
    private val RETAIL_PRICE_REGEX = Regex(
        """(?:\d{1,3}(?:\.\d{3})+(?:,\d{2})?\s*(?:tl|₺)|\d+(?:[.,]\d+)?\s*(?:usd|\$|€|eur)|(?:\$|€)\s*\d+(?:[.,]\d+)?)""",
        RegexOption.IGNORE_CASE
    )

    private val PRICE_STRONG_TERMS = listOf(
        "fiyat", "ne kadara", "kaç tl", "kac tl", "kaç lira", "kac lira",
        "satın al", "satin al", "en ucuz", "price", "cost", "buy", "₺"
    )
    private val NON_PRICE_QUANTITY_TERMS = listOf(
        "sürer", "surer", "zaman", "uzunluk", "uzaklık", "uzaklik", "mesafe",
        "dakika", "saat", "gün", "gun", "yıl", "yil", "hızlı", "hizli", "büyük", "buyuk",
        "yüksek", "yuksek", "derin", "ağır", "agir", "yaş", "yas"
    )
    private val HARDWARE_SHOPPING_TERMS = listOf(
        "ekran kart", "telefon", "laptop", "notebook", "monitör", "monitor",
        "işlemci", "islemci", "kulaklık", "kulaklik", "tablet", "anakart", "ram", "ssd",
        "gpu", "cpu", "rtx", "gtx"
    )
    private val NEWS_TERMS = listOf(
        "son dakika", "bugün", "bugun", "haber", "duyuru", "gündem", "gundem",
        "bu hafta", "latest", "breaking", "news", "today"
    )
    private val WEEK_NEWS_TERMS = listOf("bugün", "bugun", "son dakika", "bu hafta", "today", "breaking")
    private val CODE_TERMS = listOf(
        "api", "sdk", "hata", "kotlin", "compose", "github", "gradle",
        "android", "exception", "docs", "documentation", "stacktrace", "compiler", "coroutines"
    )
    private val RETAIL_STORES = listOf(
        "epey", "akakce", "akakçe", "cimri", "incehesap", "itopya",
        "vatanbilgisayar", "hepsiburada", "trendyol", "amazon", "n11", "en ucuz", "satıcı", "kargo", "stokta"
    )
    private val LAUNCH_NOISE_TERMS = listOf(
        "belli oldu", "açıklandı", "aciklandi", "duyuruldu", "lansman",
        "msrp", "çıkış fiyatı", "cikis fiyati", "tanıtıldı", "tanitildi"
    )
    private val DOC_DOMAINS = listOf(
        "github.com", "developer.android.com", "kotlinlang.org",
        "docs.", "stackoverflow.com", "developer.mozilla.org"
    )
    private val TR_PRICE_DOMAINS = listOf(
        "epey.com", "akakce.com", "cimri.com", "incehesap.com", "itopya.com", "vatanbilgisayar.com"
    )
    private val STOP_WORDS = setOf(
        "ve", "ile", "bir", "bu", "şu", "ne", "mi", "mı", "mu", "mü", "için", "gibi", "en",
        "the", "and", "for", "with", "how", "what", "are", "is", "of", "to", "in"
    )

    fun classifyIntent(prompt: String): QueryIntent {
        val lower = prompt.lowercase()
        if (PRICE_STRONG_TERMS.any { containsTokenOrPhrase(lower, it) }) return QueryIntent.PRICE_SHOPPING
        val hasNeKadar = lower.contains("ne kadar") && !lower.contains("ne kadara")
        val hasHardware = HARDWARE_SHOPPING_TERMS.any { containsTokenOrPhrase(lower, it) }
        if (hasNeKadar && hasHardware && NON_PRICE_QUANTITY_TERMS.none { containsTokenOrPhrase(lower, it) }) {
            return QueryIntent.PRICE_SHOPPING
        }
        if (NEWS_TERMS.any { lower.contains(it) }) return QueryIntent.NEWS_RECENCY
        if (CODE_TERMS.any { containsTokenOrPhrase(lower, it) }) return QueryIntent.CODE_DOCS
        if (hasHardware && !hasNeKadar) return QueryIntent.PRICE_SHOPPING
        return QueryIntent.GENERAL
    }

    fun buildSearchPlan(prompt: String): List<PlannedSearchQuery> {
        val cleaned = prompt.replace(URL_REGEX, " ")
            .replace(Regex("""[?!]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(180)
        if (cleaned.isBlank()) return emptyList()
        val lower = cleaned.lowercase()
        return when (classifyIntent(cleaned)) {
            QueryIntent.PRICE_SHOPPING -> {
                val extras = buildList {
                    if (!lower.contains("fiyat") && !lower.contains("price")) add("güncel fiyat")
                    if (!lower.contains("tl") && !lower.contains("₺") && !lower.contains("usd")) add("TL")
                    if (!lower.contains("satın al") && !lower.contains("satin al") && !lower.contains("buy")) add("satın al")
                }
                val primaryQuery = if (extras.isEmpty()) cleaned else "$cleaned ${extras.joinToString(" ")}"
                val storeQuery = if (!lower.contains("fiyat")) "$cleaned fiyat TL" else cleaned
                listOf(
                    PlannedSearchQuery(primaryQuery, WebSearchOptions(timeRange = null)),
                    PlannedSearchQuery(
                        storeQuery,
                        WebSearchOptions(timeRange = null, includeDomains = TR_PRICE_DOMAINS)
                    )
                )
            }
            QueryIntent.NEWS_RECENCY -> {
                val range = if (WEEK_NEWS_TERMS.any { lower.contains(it) }) "week" else "month"
                listOf(PlannedSearchQuery(cleaned, WebSearchOptions(timeRange = range, topic = "news")))
            }
            QueryIntent.CODE_DOCS, QueryIntent.GENERAL -> {
                listOf(PlannedSearchQuery(cleaned, WebSearchOptions(timeRange = null)))
            }
        }
    }

    fun scoreHit(
        hit: WebSearchHit,
        queryTerms: Set<String>,
        intent: QueryIntent,
        today: LocalDate = LocalDate.now()
    ): Int {
        val titleLower = hit.title.lowercase()
        val urlLower = hit.url.lowercase()
        val snippetLower = hit.snippet.lowercase()
        val combined = "$titleLower $urlLower $snippetLower"
        var score = 0

        val overlap = queryTerms.sumOf { term ->
            when {
                titleLower.contains(term) -> 6
                snippetLower.contains(term) || urlLower.contains(term) -> 3
                else -> 0
            }
        }
        score += overlap.coerceAtMost(if (intent == QueryIntent.PRICE_SHOPPING) 15 else 36)

        val ageDays = parseAgeDays(hit.publishedDate, today)
        when (intent) {
            QueryIntent.PRICE_SHOPPING -> {
                val hasPrice = RETAIL_PRICE_REGEX.containsMatchIn(hit.snippet) ||
                    RETAIL_PRICE_REGEX.containsMatchIn(hit.title)
                val hasStore = RETAIL_STORES.any { combined.contains(it) }
                if (hasPrice || hasStore) score += 35
                if (hasPrice && hasStore) score += 10
                val isLaunchNews = LAUNCH_NOISE_TERMS.any { titleLower.contains(it) || urlLower.contains(it) || snippetLower.contains(it) }
                if (isLaunchNews) score -= 30
                if (ageDays != null && ageDays >= 180L) score -= 30
            }
            QueryIntent.NEWS_RECENCY -> {
                if (ageDays != null) {
                    score += when {
                        ageDays <= 14L -> 25
                        ageDays <= 45L -> 12
                        ageDays >= 180L -> -25
                        else -> 0
                    }
                }
            }
            QueryIntent.CODE_DOCS -> {
                if (DOC_DOMAINS.any { urlLower.contains(it) }) score += 25
            }
            QueryIntent.GENERAL -> {
                if (hit.snippet.isBlank()) score -= 10
            }
        }
        return score
    }

    fun rankHits(
        query: String,
        hits: List<WebSearchHit>,
        maxResults: Int = 5,
        applyPrimacyRecency: Boolean = true,
        today: LocalDate = LocalDate.now()
    ): List<WebSearchHit> {
        if (hits.isEmpty() || maxResults <= 0) return emptyList()
        val intent = classifyIntent(query)
        val terms = extractTerms(query)
        val seenUrls = mutableSetOf<String>()
        val uniqueHits = hits.filter { hit ->
            hit.title.isNotBlank() && hit.url.isNotBlank() &&
                seenUrls.add(WebSearchOptions.canonicalUrlKey(hit.url))
        }
        val scored = uniqueHits.mapIndexed { idx, hit ->
            Triple(hit, scoreHit(hit, terms, intent, today), idx)
        }.sortedWith(compareByDescending<Triple<WebSearchHit, Int, Int>> { it.second }.thenBy { it.third })

        val chosen = mutableListOf<WebSearchHit>()
        val domainCounts = mutableMapOf<String, Int>()
        val allowOverflow = uniqueHits.size <= maxResults
        for ((hit, _, _) in scored) {
            if (chosen.size >= maxResults) break
            val domain = TraceSource.extractDomain(hit.url).ifBlank { hit.url }
            val count = domainCounts[domain] ?: 0
            if (allowOverflow || count < 2) {
                chosen.add(hit)
                domainCounts[domain] = count + 1
            }
        }
        if (chosen.size < maxResults) {
            for ((hit, _, _) in scored) {
                if (chosen.size >= maxResults) break
                if (chosen.none { WebSearchOptions.canonicalUrlKey(it.url) == WebSearchOptions.canonicalUrlKey(hit.url) }) {
                    chosen.add(hit)
                }
            }
        }
        return if (applyPrimacyRecency && chosen.size >= 3) {
            // Lost-in-the-middle protection: #1 at start ([1]), #2 at end ([N])
            listOf(chosen[0]) + chosen.drop(2) + listOf(chosen[1])
        } else {
            chosen
        }
    }

    fun pack(
        prompt: String,
        hits: List<WebSearchHit>,
        maxResults: Int = 5,
        today: LocalDate = LocalDate.now()
    ): PackedEvidence {
        val intent = classifyIntent(prompt)
        val ranked = rankHits(prompt, hits, maxResults = maxResults, applyPrimacyRecency = true, today = today)
        val sources = ranked.mapIndexed { idx, hit -> TraceSource.fromUrl(hit.title, hit.url, citationIndex = idx + 1) }
        val formatted = if (ranked.isEmpty()) {
            ""
        } else {
            buildString {
                appendLine("[Web Kanıt Paketi — Somut bilgilerin sonuna yalnızca [1]..[${ranked.size}] atıfı koy, ham URL yazma]")
                ranked.forEachIndexed { idx, hit ->
                    val domain = sources[idx].domain.ifBlank { "web" }
                    val meta = listOf(domain, hit.publishedDate.trim()).filter { it.isNotBlank() }.joinToString(", ")
                    appendLine("[${idx + 1}] ${hit.title} ($meta)")
                    if (hit.snippet.isNotBlank()) {
                        appendLine(hit.snippet.replace(Regex("""\s+"""), " ").trim().take(360))
                    }
                }
            }.trim()
        }
        return PackedEvidence(intent = intent, formattedContext = formatted, sources = sources, rankedHits = ranked)
    }

    private fun extractTerms(query: String): Set<String> =
        query.lowercase().split(NON_WORD_REGEX)
            .filter { it.length >= 2 && it !in STOP_WORDS }
            .toSet()

    private fun containsTokenOrPhrase(lower: String, term: String): Boolean =
        if (term.length <= 4 && term.none { it == ' ' }) {
            Regex("""(?<![\p{L}\p{N}_])${Regex.escape(term)}(?![\p{L}\p{N}_])""").containsMatchIn(lower)
        } else {
            lower.contains(term)
        }

    private fun parseAgeDays(rawDate: String, today: LocalDate): Long? {
        val match = ISO_DATE_REGEX.find(rawDate) ?: return null
        val parsed = runCatching { LocalDate.parse(match.groupValues[1]) }.getOrNull() ?: return null
        return ChronoUnit.DAYS.between(parsed, today).coerceAtLeast(0L)
    }
}
