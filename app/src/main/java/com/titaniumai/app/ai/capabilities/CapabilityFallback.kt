package com.titaniumai.app.ai.capabilities

import com.titaniumai.app.ai.AiError
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import java.util.concurrent.ConcurrentHashMap

enum class CacheFallbackOverride {
    NONE,
    DROP_PROMPT_CACHE_KEY,
    DROP_CACHE_CONTROL
}

enum class StreamOptionsFallbackOverride {
    NONE,
    DROP_STREAM_OPTIONS
}

class CapabilityFallbackCache {
    private val reasoningOverrides = ConcurrentHashMap<String, ReasoningFallbackOverride>()
    private val cacheOverrides = ConcurrentHashMap<String, CacheFallbackOverride>()
    private val streamOptionsOverrides = ConcurrentHashMap<String, StreamOptionsFallbackOverride>()

    fun reasoningOverride(modelKey: String): ReasoningFallbackOverride =
        reasoningOverrides[modelKey] ?: ReasoningFallbackOverride.NONE

    fun setReasoningOverride(modelKey: String, override: ReasoningFallbackOverride) {
        reasoningOverrides[modelKey] = override
    }

    fun cacheOverride(modelKey: String): CacheFallbackOverride =
        cacheOverrides[modelKey] ?: CacheFallbackOverride.NONE

    fun setCacheOverride(modelKey: String, override: CacheFallbackOverride) {
        cacheOverrides[modelKey] = override
    }

    fun streamOptionsOverride(modelKey: String): StreamOptionsFallbackOverride =
        streamOptionsOverrides[modelKey] ?: StreamOptionsFallbackOverride.NONE

    fun setStreamOptionsOverride(modelKey: String, override: StreamOptionsFallbackOverride) {
        streamOptionsOverrides[modelKey] = override
    }

    fun clear() {
        reasoningOverrides.clear()
        cacheOverrides.clear()
        streamOptionsOverrides.clear()
    }
}

object CapabilityFallback {
    private val REASONING_ERROR_HINTS = listOf(
        "reasoning",
        "reasoning_effort",
        "thinking",
        "output_config",
        "thinkingconfig",
        "thinking_config",
        "thinkinglevel",
        "thinking_level",
        "thinkingbudget",
        "thinking_budget",
        "chat_template_kwargs",
        "enable_thinking",
        "budget_tokens",
        "adaptive",
        "unsupported parameter",
        "unknown field",
        "extra inputs are not permitted"
    )

    fun isReasoningParamError(error: AiError): Boolean {
        val code = error.httpCode ?: return false
        if (code != 400 && code != 422) return false
        val hay = extractText(error)
        return REASONING_ERROR_HINTS.any { hay.contains(it) }
    }

    fun isCacheParamError(error: AiError): Boolean {
        val code = error.httpCode ?: return false
        if (code != 400 && code != 422) return false
        val hay = extractText(error)
        return hay.contains("prompt_cache_key") || hay.contains("cache_control")
    }

    fun isStreamOptionsParamError(error: AiError): Boolean {
        val code = error.httpCode ?: return false
        if (code != 400 && code != 422) return false
        val hay = extractText(error)
        return hay.contains("stream_options") || hay.contains("include_usage")
    }

    fun nextReasoningFallback(
        model: ModelSpec,
        current: ReasoningFallbackOverride
    ): ReasoningFallbackOverride? = when (current) {
        ReasoningFallbackOverride.NONE -> when {
            model.provider == ProviderId.ANTHROPIC &&
                (model.reasoningMode == ReasoningMode.ADAPTIVE || CapabilityDiscovery.isClaudeAdaptiveId(model.id)) ->
                ReasoningFallbackOverride.ANTHROPIC_LEGACY_BUDGET
            model.provider == ProviderId.GEMINI && isGemini3Or4(model.id) ->
                ReasoningFallbackOverride.GEMINI_LEGACY_BUDGET
            else -> ReasoningFallbackOverride.DROP_REASONING
        }
        ReasoningFallbackOverride.ANTHROPIC_LEGACY_BUDGET,
        ReasoningFallbackOverride.GEMINI_LEGACY_BUDGET -> ReasoningFallbackOverride.DROP_REASONING
        ReasoningFallbackOverride.DROP_REASONING -> null
    }

    fun nextCacheFallback(
        error: AiError,
        current: CacheFallbackOverride
    ): CacheFallbackOverride? {
        val hay = extractText(error)
        return when {
            hay.contains("prompt_cache_key") && current != CacheFallbackOverride.DROP_PROMPT_CACHE_KEY ->
                CacheFallbackOverride.DROP_PROMPT_CACHE_KEY
            hay.contains("cache_control") && current != CacheFallbackOverride.DROP_CACHE_CONTROL ->
                CacheFallbackOverride.DROP_CACHE_CONTROL
            else -> null
        }
    }

    fun nextStreamOptionsFallback(
        current: StreamOptionsFallbackOverride
    ): StreamOptionsFallbackOverride? =
        if (current == StreamOptionsFallbackOverride.NONE) StreamOptionsFallbackOverride.DROP_STREAM_OPTIONS
        else null

    private fun isGemini3Or4(modelId: String): Boolean {
        val lower = modelId.lowercase()
        val is25 = lower.contains("gemini-2.5") || lower.contains("gemini-2-5")
        return !is25 && (lower.contains("gemini-3") || lower.contains("gemini-4") || lower.contains("gemini-helium"))
    }

    private fun extractText(error: AiError): String {
        val detail = when (error) {
            is AiError.ApiRequestError -> error.rawDetail
            else -> error.userMessage
        }
        return "${error.userMessage} $detail".lowercase()
    }
}
