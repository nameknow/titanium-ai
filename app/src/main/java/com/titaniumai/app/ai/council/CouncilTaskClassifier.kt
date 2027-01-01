package com.titaniumai.app.ai.council

import com.titaniumai.app.ai.search.EvidencePacker
import com.titaniumai.app.ai.search.QueryIntent
import com.titaniumai.app.data.CouncilStrategy
import com.titaniumai.app.data.WebSearchMode

enum class CouncilTaskType {
    SIMPLE_CHAT,
    RESEARCH,
    CODING_ANALYSIS,
    STRATEGIC_MULTI
}

/**
 * Pure 0-token local task classifier for Modeller Konseyi routing.
 */
object CouncilTaskClassifier {
    private val SIMPLE_GREETINGS = setOf(
        "merhaba", "selam", "hey", "hi", "hello", "günaydın", "gunaydin",
        "iyi akşamlar", "iyi aksamlar", "iyi geceler", "nasılsın", "nasilsin",
        "teşekkürler", "tesekkurler", "sağol", "sagol", "tamam", "ok"
    )
    private val CODE_KEYWORDS = listOf(
        "```", "kotlin", "compose", "java", "python", "typescript", "javascript",
        "sql", "regex", "gradle", "android", "bug", "hata", "mimari", "refactor",
        "algoritma", "fonksiyon", "class ", "fun ", "def ", "stacktrace", "api"
    )
    private val STRATEGIC_KEYWORDS = listOf(
        "karşılaştır", "karsilastir", "hangisi", "versus", " vs ", "artı eksi",
        "avantaj", "dezavantaj", "strateji", "yol haritası", "yol haritasi",
        "mimari karar", "trade-off", "tradeoff", "planla", "çok boyutlu", "değerlendir"
    )
    private val TRANSLATE_HINTS = listOf("çevir", "cevir", "translate", "kısaca nedir", "kisaca nedir", "özetle")

    fun classify(
        prompt: String,
        hasAttachments: Boolean,
        detectedRepo: Pair<String, String>?,
        webSearchMode: WebSearchMode,
        strategy: CouncilStrategy
    ): CouncilTaskType {
        if (strategy == CouncilStrategy.PARALLEL_COUNCIL) return CouncilTaskType.STRATEGIC_MULTI

        val clean = prompt.trim()
        val lower = clean.lowercase()
        val wordCount = clean.split(Regex("""\s+""")).count { it.isNotBlank() }

        if (detectedRepo != null) return CouncilTaskType.CODING_ANALYSIS

        val intent = EvidencePacker.classifyIntent(clean)
        if (webSearchMode != WebSearchMode.OFF ||
            intent == QueryIntent.PRICE_SHOPPING ||
            intent == QueryIntent.NEWS_RECENCY
        ) {
            return CouncilTaskType.RESEARCH
        }

        val normalizedGreeting = lower.replace(Regex("""[!?.,]+$"""), "").trim()
        if (!hasAttachments && (normalizedGreeting in SIMPLE_GREETINGS ||
                (wordCount <= 4 && TRANSLATE_HINTS.none { lower.contains(it) } && CODE_KEYWORDS.none { lower.contains(it) }))
        ) {
            return CouncilTaskType.SIMPLE_CHAT
        }

        if (STRATEGIC_KEYWORDS.any { lower.contains(it) } && wordCount >= 5) {
            return CouncilTaskType.STRATEGIC_MULTI
        }

        if (CODE_KEYWORDS.any { lower.contains(it) } || hasAttachments || intent == QueryIntent.CODE_DOCS) {
            return CouncilTaskType.CODING_ANALYSIS
        }

        if (!hasAttachments && (wordCount <= 12 || TRANSLATE_HINTS.any { lower.contains(it) })) {
            return CouncilTaskType.SIMPLE_CHAT
        }

        return CouncilTaskType.STRATEGIC_MULTI
    }
}
