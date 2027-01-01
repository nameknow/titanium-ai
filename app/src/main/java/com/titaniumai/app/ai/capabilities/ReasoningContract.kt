package com.titaniumai.app.ai.capabilities

import com.titaniumai.app.data.ReasoningEffort

enum class ReasoningMode {
    NONE,
    OPTIONAL,
    MANDATORY,
    ADAPTIVE
}

data class ReasoningCapabilities(
    val mode: ReasoningMode,
    val supportedEfforts: List<ReasoningEffort> = defaultEffortsForMode(mode),
    val supportsDisable: Boolean = mode != ReasoningMode.MANDATORY,
    val defaultEffort: ReasoningEffort = ReasoningEffort.OFF
) {
    fun resolveEffectiveEffort(requested: ReasoningEffort): ReasoningEffort {
        if (mode == ReasoningMode.NONE) return ReasoningEffort.OFF
        if (requested == ReasoningEffort.OFF) {
            return if (supportsDisable) {
                ReasoningEffort.OFF
            } else {
                supportedEfforts.firstOrNull { it != ReasoningEffort.OFF } ?: ReasoningEffort.LOW
            }
        }
        if (requested in supportedEfforts) return requested
        val nonOff = supportedEfforts.filter { it != ReasoningEffort.OFF }
        if (nonOff.isEmpty()) return ReasoningEffort.OFF
        val reqOrd = effortRank(requested)
        return nonOff.minByOrNull { kotlin.math.abs(effortRank(it) - reqOrd) } ?: nonOff.first()
    }

    private fun effortRank(effort: ReasoningEffort): Int = when (effort) {
        ReasoningEffort.OFF -> 0
        ReasoningEffort.LOW -> 1
        ReasoningEffort.MEDIUM -> 2
        ReasoningEffort.HIGH -> 3
    }
}

fun defaultEffortsForMode(mode: ReasoningMode): List<ReasoningEffort> = when (mode) {
    ReasoningMode.NONE -> listOf(ReasoningEffort.OFF)
    ReasoningMode.MANDATORY -> listOf(ReasoningEffort.LOW, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH)
    ReasoningMode.OPTIONAL, ReasoningMode.ADAPTIVE -> ReasoningEffort.entries
}
