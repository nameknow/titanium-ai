package com.titaniumai.app.data

import java.util.UUID

enum class CouncilStrategy(val label: String, val subtitle: String) {
    SMART_ROUTE(
        label = "Akıllı Yönlendirme",
        subtitle = "Basit işleri tek hızlı ajanla, zor işleri uzmanla çözer — en düşük maliyet"
    ),
    PARALLEL_COUNCIL(
        label = "Paralel Konsey",
        subtitle = "Uzmanlar paralel görüş üretir, Baş Sentezci tek kararda birleştirir"
    )
}

data class AgentCouncil(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val strategy: CouncilStrategy = CouncilStrategy.SMART_ROUTE,
    val routerModelKey: String,
    val researcherModelKey: String,
    val specialistModelKey: String,
    val synthesizerModelKey: String,
    val criticModelKey: String = "",
    val criticEnabled: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
) {
    val activeSelectionKey: String get() = "$COUNCIL_KEY_PREFIX$id"
    val displayChipName: String get() = "Orkestra (${name.trim()})"

    fun leaderModel(allModels: List<ModelSpec>): ModelSpec =
        DefaultCatalog.resolveModel(allModels, synthesizerModelKey)

    fun supportsVision(allModels: List<ModelSpec>): Boolean =
        leaderModel(allModels).supportsVision ||
            DefaultCatalog.resolveModel(allModels, specialistModelKey).supportsVision

    fun roleSummary(): String = if (criticEnabled && criticModelKey.isNotBlank()) "5 rol" else "4 rol"

    companion object {
        const val COUNCIL_KEY_PREFIX = "COUNCIL:"

        fun isCouncilKey(key: String): Boolean = key.startsWith(COUNCIL_KEY_PREFIX)

        fun extractCouncilId(key: String): String? =
            key.takeIf { isCouncilKey(it) }?.removePrefix(COUNCIL_KEY_PREFIX)?.takeIf { it.isNotBlank() }

        fun findActive(councils: List<AgentCouncil>, activeModelId: String): AgentCouncil? {
            val id = extractCouncilId(activeModelId) ?: return null
            return councils.firstOrNull { it.id == id }
        }
    }
}

object DefaultCouncilPresets {
    fun buildRecommended(
        availableModels: List<ModelSpec>,
        configuredProviders: Set<ProviderId>,
        nowMs: Long = System.currentTimeMillis()
    ): List<AgentCouncil> {
        val pool = availableModels.filter { it.provider in configuredProviders }.ifEmpty { availableModels }
        val fast = pickFastModel(pool)
        val researcher = pickResearcherModel(pool, fast)
        val specialist = pickSpecialistModel(pool, fast)
        val synthesizer = pickSynthesizerModel(pool, specialist)
        val critic = pickCriticModel(pool, synthesizer, fast)

        return listOf(
            AgentCouncil(
                id = "preset_ekonomik",
                name = "Hızlı & Ekonomik",
                strategy = CouncilStrategy.SMART_ROUTE,
                routerModelKey = fast.uniqueKey,
                researcherModelKey = researcher.uniqueKey,
                specialistModelKey = specialist.uniqueKey,
                synthesizerModelKey = synthesizer.uniqueKey,
                criticModelKey = critic.uniqueKey,
                criticEnabled = false,
                createdAt = nowMs,
                updatedAt = nowMs
            ),
            AgentCouncil(
                id = "preset_kod_mimari",
                name = "Kod & Mimari",
                strategy = CouncilStrategy.SMART_ROUTE,
                routerModelKey = fast.uniqueKey,
                researcherModelKey = researcher.uniqueKey,
                specialistModelKey = specialist.uniqueKey,
                synthesizerModelKey = synthesizer.uniqueKey,
                criticModelKey = critic.uniqueKey,
                criticEnabled = true,
                createdAt = nowMs + 1,
                updatedAt = nowMs + 1
            ),
            AgentCouncil(
                id = "preset_derin_konsey",
                name = "Derin Konsey",
                strategy = CouncilStrategy.PARALLEL_COUNCIL,
                routerModelKey = fast.uniqueKey,
                researcherModelKey = researcher.uniqueKey,
                specialistModelKey = specialist.uniqueKey,
                synthesizerModelKey = synthesizer.uniqueKey,
                criticModelKey = critic.uniqueKey,
                criticEnabled = true,
                createdAt = nowMs + 2,
                updatedAt = nowMs + 2
            )
        )
    }

    private fun pickFastModel(pool: List<ModelSpec>): ModelSpec =
        pool.firstOrNull {
            val id = it.id.lowercase()
            id.contains("flash-lite") || id.contains("haiku") || id.contains("flash") ||
                id.contains("mini") || id.contains("scout") || it.badge.contains("Hızlı", true)
        } ?: pool.first()

    private fun pickResearcherModel(pool: List<ModelSpec>, fallback: ModelSpec): ModelSpec =
        pool.firstOrNull {
            val id = it.id.lowercase()
            id.contains("flash") || id.contains("gemini") || id.contains("perplexity") || id.contains("terra")
        } ?: fallback

    private fun pickSpecialistModel(pool: List<ModelSpec>, fallback: ModelSpec): ModelSpec =
        pool.firstOrNull {
            val id = it.id.lowercase()
            id.contains("coder") || id.contains("sol") || id.contains("sonnet") ||
                id.contains("pro") || id.contains("max") || id.contains("astra")
        } ?: pool.firstOrNull { it.supportsReasoning } ?: fallback

    private fun pickSynthesizerModel(pool: List<ModelSpec>, fallback: ModelSpec): ModelSpec =
        pool.firstOrNull {
            val id = it.id.lowercase()
            id.contains("sonnet") || id.contains("opus") || id.contains("neon") ||
                id.contains("astra") || id.contains("grok") || id.contains("max")
        } ?: fallback

    private fun pickCriticModel(pool: List<ModelSpec>, synthesizer: ModelSpec, fallback: ModelSpec): ModelSpec =
        pool.firstOrNull { it.uniqueKey != synthesizer.uniqueKey && it.supportsReasoning }
            ?: pool.firstOrNull { it.uniqueKey != synthesizer.uniqueKey }
            ?: fallback
}
