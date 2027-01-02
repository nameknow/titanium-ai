package com.titaniumai.app.ai.capabilities

import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.ReasoningEffort
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class ReasoningFallbackOverride {
    NONE,
    ANTHROPIC_LEGACY_BUDGET,
    GEMINI_LEGACY_BUDGET,
    DROP_REASONING
}

object ReasoningRequestMapper {

    fun mapOpenAiCompatFields(
        model: ModelSpec,
        requestedEffort: ReasoningEffort,
        fallback: ReasoningFallbackOverride = ReasoningFallbackOverride.NONE
    ): Map<String, JsonElement> {
        if (fallback == ReasoningFallbackOverride.DROP_REASONING) return emptyMap()
        val caps = model.reasoningCapabilities
        if (caps.mode == ReasoningMode.NONE) return emptyMap()

        val effective = caps.resolveEffectiveEffort(requestedEffort)
        val lowerId = model.id.lowercase()

        return when (model.provider) {
            ProviderId.OPENROUTER -> mapOpenRouter(caps, requestedEffort, effective)
            ProviderId.OPENAI -> mapOpenAi(caps, requestedEffort, effective)
            ProviderId.DEEPSEEK -> mapDeepSeek(caps, requestedEffort)
            ProviderId.OLLAMA -> mapOllama(lowerId, requestedEffort, effective)
            ProviderId.GROQ -> mapGroq(caps, requestedEffort, effective)
            ProviderId.KIMI, ProviderId.NVIDIA, ProviderId.QWEN, ProviderId.ZAI, ProviderId.MINIMAX, ProviderId.TOGETHER, ProviderId.FIREWORKS, ProviderId.CUSTOM ->
                mapOpenSourceCompat(lowerId, requestedEffort, effective)
            ProviderId.XAI, ProviderId.MISTRAL, ProviderId.PERPLEXITY ->
                if (requestedEffort == ReasoningEffort.OFF || effective == ReasoningEffort.OFF) emptyMap()
                else mapOf("reasoning_effort" to JsonPrimitive(effortString(effective)))
            else -> emptyMap()
        }
    }

    fun mapAnthropicFields(
        model: ModelSpec,
        requestedEffort: ReasoningEffort,
        fallback: ReasoningFallbackOverride = ReasoningFallbackOverride.NONE
    ): Map<String, JsonElement> {
        if (fallback == ReasoningFallbackOverride.DROP_REASONING) return emptyMap()
        val caps = model.reasoningCapabilities
        if (caps.mode == ReasoningMode.NONE) return emptyMap()
        if (requestedEffort == ReasoningEffort.OFF && caps.supportsDisable) return emptyMap()

        val effective = caps.resolveEffectiveEffort(requestedEffort)
        if (effective == ReasoningEffort.OFF) return emptyMap()
        val useAdaptive = (caps.mode == ReasoningMode.ADAPTIVE || CapabilityDiscovery.isClaudeAdaptiveId(model.id)) &&
            fallback != ReasoningFallbackOverride.ANTHROPIC_LEGACY_BUDGET

        return if (useAdaptive) {
            mapOf(
                "thinking" to buildJsonObject { put("type", "adaptive") },
                "output_config" to buildJsonObject { put("effort", effortString(effective)) }
            )
        } else {
            val budget = when (effective) {
                ReasoningEffort.LOW -> 1024
                ReasoningEffort.MEDIUM -> 2048
                ReasoningEffort.HIGH -> 4096
                ReasoningEffort.OFF -> error("Unreachable: OFF filtered above")
            }
            mapOf(
                "thinking" to buildJsonObject {
                    put("type", "enabled")
                    put("budget_tokens", budget)
                }
            )
        }
    }

    fun mapGeminiThinkingConfig(
        model: ModelSpec,
        requestedEffort: ReasoningEffort,
        fallback: ReasoningFallbackOverride = ReasoningFallbackOverride.NONE
    ): JsonObject? {
        if (fallback == ReasoningFallbackOverride.DROP_REASONING) return null
        val caps = model.reasoningCapabilities
        if (caps.mode == ReasoningMode.NONE) return null

        val lower = model.id.lowercase()
        val isGemini25 = lower.contains("gemini-2.5") || lower.contains("gemini-2-5")
        val isGemini3Or4 = !isGemini25 && (lower.contains("gemini-3") || lower.contains("gemini-4") || lower.contains("gemini-helium"))
        val effective = caps.resolveEffectiveEffort(requestedEffort)

        return if (isGemini3Or4 && fallback != ReasoningFallbackOverride.GEMINI_LEGACY_BUDGET) {
            if ((requestedEffort == ReasoningEffort.OFF && caps.supportsDisable) || effective == ReasoningEffort.OFF) {
                buildJsonObject {
                    put("includeThoughts", false)
                    put("thinkingLevel", "minimal")
                }
            } else {
                buildJsonObject {
                    put("includeThoughts", true)
                    put("thinkingLevel", effortString(effective))
                }
            }
        } else {
            if ((requestedEffort == ReasoningEffort.OFF && caps.supportsDisable) || effective == ReasoningEffort.OFF) {
                buildJsonObject {
                    put("includeThoughts", false)
                    put("thinkingBudget", 0)
                }
            } else {
                val budget = when (effective) {
                    ReasoningEffort.LOW -> 1024
                    ReasoningEffort.MEDIUM -> 4096
                    ReasoningEffort.HIGH -> 8192
                    ReasoningEffort.OFF -> error("Unreachable: OFF filtered above")
                }
                buildJsonObject {
                    put("includeThoughts", true)
                    put("thinkingBudget", budget)
                }
            }
        }
    }

    private fun mapOpenRouter(
        caps: ReasoningCapabilities,
        requested: ReasoningEffort,
        effective: ReasoningEffort
    ): Map<String, JsonElement> {
        val obj = when {
            requested == ReasoningEffort.OFF && caps.supportsDisable -> buildJsonObject {
                put("enabled", false)
            }
            requested == ReasoningEffort.OFF && !caps.supportsDisable -> buildJsonObject {
                put("effort", "minimal")
            }
            effective == ReasoningEffort.OFF -> buildJsonObject {
                put("enabled", false)
            }
            else -> buildJsonObject {
                put("effort", effortString(effective))
            }
        }
        return mapOf("reasoning" to obj)
    }

    private fun mapOpenAi(
        caps: ReasoningCapabilities,
        requested: ReasoningEffort,
        effective: ReasoningEffort
    ): Map<String, JsonElement> = when {
        (requested == ReasoningEffort.OFF && caps.supportsDisable) || effective == ReasoningEffort.OFF ->
            mapOf("reasoning_effort" to JsonPrimitive("none"))
        else ->
            mapOf("reasoning_effort" to JsonPrimitive(effortString(effective)))
    }

    private fun mapDeepSeek(
        caps: ReasoningCapabilities,
        requested: ReasoningEffort
    ): Map<String, JsonElement> {
        val type = if (requested == ReasoningEffort.OFF && caps.supportsDisable) "disabled" else "enabled"
        return mapOf("thinking" to buildJsonObject { put("type", type) })
    }

    private fun mapOllama(
        lowerId: String,
        requested: ReasoningEffort,
        effective: ReasoningEffort
    ): Map<String, JsonElement> {
        if (requested == ReasoningEffort.OFF || effective == ReasoningEffort.OFF) {
            return mapOf("think" to JsonPrimitive(false))
        }
        return if (lowerId.contains("gpt-oss")) {
            mapOf("think" to JsonPrimitive(effortString(effective)))
        } else {
            mapOf("think" to JsonPrimitive(true))
        }
    }

    private fun mapGroq(
        caps: ReasoningCapabilities,
        requested: ReasoningEffort,
        effective: ReasoningEffort
    ): Map<String, JsonElement> = when {
        (requested == ReasoningEffort.OFF && caps.supportsDisable) || effective == ReasoningEffort.OFF ->
            mapOf("reasoning_effort" to JsonPrimitive("none"))
        else ->
            mapOf("reasoning_effort" to JsonPrimitive(effortString(effective)))
    }

    private fun mapOpenSourceCompat(
        lowerId: String,
        requested: ReasoningEffort,
        effective: ReasoningEffort
    ): Map<String, JsonElement> {
        val usesChatTemplateKwargs = lowerId.contains("qwen") ||
            lowerId.contains("deepseek") ||
            lowerId.contains("nemotron") ||
            lowerId.contains("glm")
        if (usesChatTemplateKwargs) {
            return mapOf(
                "chat_template_kwargs" to buildJsonObject {
                    put("enable_thinking", requested != ReasoningEffort.OFF)
                }
            )
        }
        return if (requested == ReasoningEffort.OFF || effective == ReasoningEffort.OFF) emptyMap()
        else mapOf("reasoning_effort" to JsonPrimitive(effortString(effective)))
    }

    internal fun effortString(effort: ReasoningEffort): String {
        require(effort != ReasoningEffort.OFF) { "ReasoningEffort.OFF cannot be mapped to a reasoning effort string" }
        return when (effort) {
            ReasoningEffort.LOW -> "low"
            ReasoningEffort.MEDIUM -> "medium"
            ReasoningEffort.HIGH -> "high"
            ReasoningEffort.OFF -> error("Unreachable")
        }
    }
}
