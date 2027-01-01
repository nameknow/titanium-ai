package com.titaniumai.app.ai.search

import com.titaniumai.app.ai.WebSearchHit
import com.titaniumai.app.ai.WebSearcher
import com.titaniumai.app.ai.trace.TraceStep
import com.titaniumai.app.ai.trace.TraceStepStatus
import com.titaniumai.app.ai.trace.TraceStepType
import com.titaniumai.app.data.WebSearchProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.LocalDate

data class SearchFirstResult(
    val evidence: PackedEvidence,
    val traceStep: TraceStep,
    val traceMarkdown: String,
    val errorMessage: String? = null
)

/**
 * Executes 1-2 client-side parallel web searches with 0 LLM tokens, packs top
 * evidence items into `[1]..[N]`, and returns a single structured TraceStep so
 * the model can answer in exactly 1 streaming call.
 */
object SearchFirstRunner {
    suspend fun run(
        prompt: String,
        webSearcher: WebSearcher,
        provider: WebSearchProvider,
        maxResults: Int = 5,
        today: LocalDate = LocalDate.now(),
        onStarted: (TraceStep) -> Unit = {}
    ): SearchFirstResult {
        val plan = EvidencePacker.buildSearchPlan(prompt)
        if (plan.isEmpty()) {
            val emptyEvidence = PackedEvidence(QueryIntent.GENERAL, "", emptyList(), emptyList())
            val step = TraceStep(
                id = "search_first",
                type = TraceStepType.WEB_SEARCH,
                title = "Hızlı web araması",
                summary = "Aranacak sorgu bulunamadı",
                status = TraceStepStatus.COMPLETED
            )
            return SearchFirstResult(emptyEvidence, step, "**web_search**: Aranacak sorgu bulunamadı")
        }

        val runningStep = TraceStep(
            id = "search_first",
            type = TraceStepType.WEB_SEARCH,
            title = "Hızlı web araması",
            summary = if (plan.size > 1) "Hızlı arama (${plan.size} sorgu)..." else "Hızlı arama çalışıyor...",
            status = TraceStepStatus.RUNNING
        )
        onStarted(runningStep)

        val results = coroutineScope {
            plan.map { planned ->
                async { webSearcher.search(planned.query, provider, planned.options) }
            }.awaitAll()
        }

        val mergedHits = mutableListOf<WebSearchHit>()
        var lastError: String? = null
        results.forEach { res ->
            if (!res.errorMessage.isNullOrBlank()) lastError = res.errorMessage
            mergedHits.addAll(res.hits)
        }

        if (mergedHits.isEmpty() && !lastError.isNullOrBlank()) {
            val step = TraceStep(
                id = "search_first",
                type = TraceStepType.WEB_SEARCH,
                title = "Hızlı web araması",
                summary = "Web araması başarısız: $lastError",
                status = TraceStepStatus.FAILED
            )
            val empty = PackedEvidence(EvidencePacker.classifyIntent(prompt), NO_EVIDENCE_CONTEXT, emptyList(), emptyList())
            return SearchFirstResult(empty, step, "**web_search**: $lastError", errorMessage = lastError)
        }

        val rawPacked = EvidencePacker.pack(prompt, mergedHits, maxResults = maxResults, today = today)
        val packed = if (rawPacked.sources.isEmpty()) {
            rawPacked.copy(formattedContext = NO_EVIDENCE_CONTEXT)
        } else rawPacked
        val summary = if (packed.sources.isEmpty()) {
            "Web araması · sonuç bulunamadı"
        } else {
            "Hızlı arama · ${packed.sources.size} kaynak"
        }
        val step = TraceStep(
            id = "search_first",
            type = TraceStepType.WEB_SEARCH,
            title = "Hızlı web araması",
            summary = summary,
            status = TraceStepStatus.COMPLETED,
            sources = packed.sources
        )
        val traceMd = buildString {
            appendLine("**web_search**: $summary")
            packed.sources.forEach { src ->
                appendLine("- [${src.title}](${src.url})")
            }
        }.trim()
        return SearchFirstResult(packed, step, traceMd)
    }

    internal const val NO_EVIDENCE_CONTEXT =
        "[WEB_KANIT_YOK — Hızlı web aramasında doğrulanmış sonuç bulunamadı. Güncel fiyat, tarih veya canlı veri uydurma; kullanıcıya canlı web sonucu bulunamadığını açıkça belirt.]"
}
