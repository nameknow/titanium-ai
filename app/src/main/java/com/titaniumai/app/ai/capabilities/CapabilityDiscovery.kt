package com.titaniumai.app.ai.capabilities

import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asPrim
import com.titaniumai.app.ai.JsonSafe.bool
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.ReasoningEffort
import kotlinx.serialization.json.JsonObject

object CapabilityDiscovery {
    private val OPENAI_MANDATORY_REGEX = Regex("""(^|[/:_-])o[134](?:[-_./]|$)""")

    fun inferFromDiscoveryItem(
        provider: ProviderId,
        modelId: String,
        item: JsonObject
    ): ReasoningCapabilities {
        item.obj("reasoning")?.let { reasoningObj ->
            val mandatory = reasoningObj.bool("mandatory") == true
            val defaultEnabled = reasoningObj.bool("default_enabled") ?: mandatory
            val defaultEffort = parseEffort(reasoningObj.str("default_effort"))
                ?: if (mandatory || defaultEnabled) ReasoningEffort.LOW else ReasoningEffort.OFF
            val parsedEfforts = reasoningObj.arr("supported_efforts")
                ?.mapNotNull { parseEffort(it.asPrim()?.content) }
                ?.distinct()
                .orEmpty()

            val mode = if (mandatory) ReasoningMode.MANDATORY else ReasoningMode.OPTIONAL
            val efforts = buildList {
                if (!mandatory) add(ReasoningEffort.OFF)
                if (parsedEfforts.isNotEmpty()) {
                    addAll(parsedEfforts.filter { it != ReasoningEffort.OFF })
                } else {
                    add(ReasoningEffort.LOW)
                    add(ReasoningEffort.MEDIUM)
                    add(ReasoningEffort.HIGH)
                }
            }.distinct()

            return ReasoningCapabilities(
                mode = mode,
                supportedEfforts = efforts,
                supportsDisable = !mandatory,
                defaultEffort = if (mandatory && defaultEffort == ReasoningEffort.OFF) ReasoningEffort.LOW else defaultEffort
            )
        }

        val supportedParams = item.arr("supported_parameters")
        if (supportedParams != null) {
            val hasReasoningParam = supportedParams.any {
                val p = it.asPrim()?.content?.lowercase().orEmpty()
                p == "reasoning" || p == "include_reasoning" || p == "reasoning_effort"
            }
            if (hasReasoningParam) {
                val fallback = inferFromModelId(provider, modelId)
                return if (fallback.mode == ReasoningMode.NONE) {
                    ReasoningCapabilities(ReasoningMode.OPTIONAL)
                } else {
                    fallback
                }
            }
        }

        return inferFromModelId(provider, modelId)
    }

    fun parseOllamaShowCapabilities(showRoot: JsonObject): ReasoningCapabilities? {
        val thinkingObj = showRoot.obj("thinking")
        val valuesArr = thinkingObj.arr("values")
        if (valuesArr != null && valuesArr.isNotEmpty()) {
            val rawValues = valuesArr.mapNotNull { it.asPrim()?.content?.trim()?.lowercase() }
            val hasFalse = rawValues.any { it == "false" || it == "none" || it == "off" }
            val parsedEfforts = rawValues.mapNotNull { parseEffort(it) }.distinct()
            val efforts = if (parsedEfforts.isNotEmpty()) {
                buildList {
                    if (hasFalse) add(ReasoningEffort.OFF)
                    addAll(parsedEfforts.filter { it != ReasoningEffort.OFF })
                }.distinct()
            } else {
                defaultEffortsForMode(if (hasFalse) ReasoningMode.OPTIONAL else ReasoningMode.MANDATORY)
            }
            return ReasoningCapabilities(
                mode = if (hasFalse) ReasoningMode.OPTIONAL else ReasoningMode.MANDATORY,
                supportedEfforts = efforts,
                supportsDisable = hasFalse,
                defaultEffort = if (hasFalse) ReasoningEffort.OFF else efforts.first()
            )
        }
        val capsArr = showRoot.arr("capabilities") ?: return null
        val supportsThinking = capsArr.any { it.asPrim()?.content?.equals("thinking", ignoreCase = true) == true }
        return if (supportsThinking) ReasoningCapabilities(ReasoningMode.OPTIONAL) else ReasoningCapabilities(ReasoningMode.NONE)
    }

    fun inferFromModelId(provider: ProviderId, modelId: String): ReasoningCapabilities {
        val lower = modelId.lowercase()
        val isMandatory = lower.contains("deepseek-reasoner") ||
            lower.contains("deepseek-r1") ||
            lower.contains("qwq") ||
            OPENAI_MANDATORY_REGEX.containsMatchIn(lower)
        if (isMandatory) {
            return ReasoningCapabilities(
                mode = ReasoningMode.MANDATORY,
                supportedEfforts = defaultEffortsForMode(ReasoningMode.MANDATORY),
                supportsDisable = false,
                defaultEffort = ReasoningEffort.LOW
            )
        }

        if (lower.contains("flash-lite") || lower.contains("embed") || lower.contains("whisper") || lower.contains("tts")) {
            return ReasoningCapabilities(ReasoningMode.NONE)
        }

        val isClaudeAdaptive = provider == ProviderId.ANTHROPIC && isClaudeAdaptiveId(lower)
        if (isClaudeAdaptive) {
            return ReasoningCapabilities(ReasoningMode.ADAPTIVE)
        }

        val isOptional = lower.contains("claude-3-7") ||
            lower.contains("claude-4") ||
            lower.contains("claude-5") ||
            lower.contains("gemini-2.5") ||
            lower.contains("gemini-3") ||
            lower.contains("gemini-4") ||
            lower.contains("gemini-helium") ||
            lower.contains("gpt-5") ||
            lower.contains("gpt-6") ||
            lower.contains("deepseek-v4") ||
            lower.contains("deepseek-v3") ||
            lower.contains("deepseek-flash") ||
            lower.contains("nemotron") ||
            lower.contains("qwen3") ||
            lower.contains("qwen4") ||
            lower.contains("glm-5") ||
            lower.contains("kimi-k3") ||
            lower.contains("minimax-m4") ||
            lower.contains("gpt-oss") ||
            lower.contains("grok-3") ||
            lower.contains("grok-4") ||
            lower.contains("mistral-5") ||
            lower.contains("magistral") ||
            lower.contains("step-3.5") ||
            lower.contains("think") ||
            lower.contains("reason")

        return if (isOptional) ReasoningCapabilities(ReasoningMode.OPTIONAL)
        else ReasoningCapabilities(ReasoningMode.NONE)
    }

    internal fun isClaudeAdaptiveId(modelId: String): Boolean {
        val lower = modelId.lowercase()
        return lower.contains("claude-4-7") ||
            lower.contains("claude-4.7") ||
            lower.contains("claude-4-6") ||
            lower.contains("claude-4.6") ||
            lower.contains("claude-5") ||
            lower.contains("claude-fable-5") ||
            lower.contains("claude-opus-5") ||
            lower.contains("claude-sonnet-5") ||
            lower.contains("claude-haiku-5")
    }

    private fun parseEffort(raw: String?): ReasoningEffort? = when (raw?.trim()?.lowercase()) {
        "none", "off", "disabled", "false" -> ReasoningEffort.OFF
        "minimal", "low" -> ReasoningEffort.LOW
        "medium", "med" -> ReasoningEffort.MEDIUM
        "high", "xhigh", "max" -> ReasoningEffort.HIGH
        else -> null
    }
}
