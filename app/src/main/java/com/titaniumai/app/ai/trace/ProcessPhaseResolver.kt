package com.titaniumai.app.ai.trace

import com.titaniumai.app.data.ProcessPhase
import com.titaniumai.app.data.ReasoningEffort

/**
 * Pure data-driven state machine for the inline process indicator.
 * Ensures tool execution never prematurely falls back to `RESPONDING`
 * and keeps tools unified under `Düşünüyor...` whenever thinking is active.
 */
object ProcessPhaseResolver {
    fun resolve(
        requestedEffort: ReasoningEffort,
        inFlightToolCount: Int,
        hasAnyThinking: Boolean,
        hasAnyToolTrace: Boolean,
        hasAnyText: Boolean,
        isFinished: Boolean
    ): ProcessPhase {
        if (isFinished || hasAnyText) return ProcessPhase.IDLE
        if (requestedEffort != ReasoningEffort.OFF || hasAnyThinking) return ProcessPhase.THINKING
        if (inFlightToolCount > 0) return ProcessPhase.SEARCHING
        if (hasAnyToolTrace) return ProcessPhase.SYNTHESIZING
        return ProcessPhase.RESPONDING
    }

    fun showLiveChevron(
        activePhase: ProcessPhase,
        inFlightToolCount: Int,
        hasAnyThinking: Boolean,
        hasAnyTrace: Boolean
    ): Boolean {
        if (activePhase == ProcessPhase.IDLE) return hasAnyThinking || hasAnyTrace
        if (activePhase == ProcessPhase.RESPONDING) return false
        if (activePhase == ProcessPhase.SYNTHESIZING) return hasAnyTrace || hasAnyThinking
        return inFlightToolCount > 0 || hasAnyThinking || hasAnyTrace
    }
}
