package com.titaniumai.app.ai.prompt

import com.titaniumai.app.ai.JsonSafe.int
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.ProtocolRequest
import com.titaniumai.app.ai.TokenUsage
import com.titaniumai.app.ai.capabilities.CacheFallbackOverride
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object PromptCachePolicy {

    fun ephemeralCacheControl(): JsonObject = buildJsonObject {
        put("type", "ephemeral")
    }

    fun shouldUseAnthropicCacheControl(request: ProtocolRequest): Boolean =
        request.cacheFallback != CacheFallbackOverride.DROP_CACHE_CONTROL

    fun shouldUseOpenRouterEphemeralCache(
        model: ModelSpec,
        fallback: CacheFallbackOverride
    ): Boolean {
        if (model.provider != ProviderId.OPENROUTER) return false
        if (fallback == CacheFallbackOverride.DROP_CACHE_CONTROL) return false
        val lower = model.id.lowercase()
        return lower.contains("claude") ||
            lower.contains("anthropic") ||
            lower.contains("gemini") ||
            lower.contains("google/")
    }

    fun openAiPromptCacheKey(request: ProtocolRequest): String? {
        if (request.model.provider != ProviderId.OPENAI) return null
        if (request.cacheFallback == CacheFallbackOverride.DROP_PROMPT_CACHE_KEY) return null
        val sid = request.sessionId?.trim().orEmpty()
        if (sid.isEmpty()) return null
        return "titanium_${sid.take(48)}"
    }

    fun parseOpenAiUsage(u: JsonObject): TokenUsage {
        val inp = u.int("prompt_tokens") ?: u.int("input_tokens") ?: 0
        val out = u.int("completion_tokens") ?: u.int("output_tokens") ?: 0
        val cached = u.obj("prompt_tokens_details").int("cached_tokens")
            ?: u.obj("input_tokens_details").int("cached_tokens")
            ?: u.int("prompt_cache_hit_tokens")
            ?: 0
        val cacheWrite = u.int("cache_write_tokens")
            ?: u.int("cache_creation_input_tokens")
            ?: u.obj("prompt_tokens_details").int("cache_write_tokens")
            ?: 0
        return TokenUsage(
            inputTokens = inp,
            outputTokens = out,
            cachedInputTokens = cached,
            cacheWriteTokens = cacheWrite
        )
    }

    fun parseAnthropicStartUsage(u: JsonObject?): TokenUsage {
        if (u == null) return TokenUsage()
        val uncachedInput = u.int("input_tokens") ?: 0
        val cacheRead = u.int("cache_read_input_tokens") ?: 0
        val cacheWrite = u.int("cache_creation_input_tokens") ?: 0
        val totalInput = uncachedInput + cacheRead + cacheWrite
        return TokenUsage(
            inputTokens = totalInput,
            outputTokens = 0,
            cachedInputTokens = cacheRead,
            cacheWriteTokens = cacheWrite
        )
    }

    fun parseGeminiUsage(meta: JsonObject): TokenUsage {
        val inp = meta.int("promptTokenCount") ?: 0
        val out = (meta.int("candidatesTokenCount") ?: 0) + (meta.int("thoughtsTokenCount") ?: 0)
        val cached = meta.int("cachedContentTokenCount") ?: 0
        return TokenUsage(
            inputTokens = inp,
            outputTokens = out,
            cachedInputTokens = cached,
            cacheWriteTokens = 0
        )
    }
}
