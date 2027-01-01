package com.titaniumai.app.data

import com.titaniumai.app.ai.AiError
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Runtime multi-key failover pool with per-key cooldown tracking and
 * model-specific endpoint override resolution.
 */
object KeyRotationPool {
    private val cooldownUntilByKeyId = ConcurrentHashMap<String, Long>()
    private val lastErrorByKeyId = ConcurrentHashMap<String, String>()
    private val roundRobinCursor = ConcurrentHashMap<ProviderId, AtomicInteger>()

    fun resolveCandidates(
        vault: SecretStore,
        model: ModelSpec,
        nowMs: Long = System.currentTimeMillis()
    ): List<ResolvedEndpoint> {
        val binding = vault.getModelApiBinding(model.uniqueKey)
        val hasBindingOverride = binding != null && (binding.customApiKey.isNotBlank() || binding.customBaseUrl.isNotBlank())
        if (hasBindingOverride && binding.customApiKey.isNotBlank()) {
            val baseUrl = binding.customBaseUrl.trim().trimEnd('/').ifBlank {
                vault.getBaseUrl(model.provider).trim().trimEnd('/')
            }
            val format = binding.customFormat ?: model.provider.format
            return listOf(
                ResolvedEndpoint(
                    apiKey = binding.customApiKey.trim(),
                    baseUrl = baseUrl,
                    format = format,
                    poolKeyId = "binding:${model.uniqueKey}",
                    label = binding.label.ifBlank { "Modele Özel API" },
                    isModelOverride = true
                )
            )
        }

        val baseUrl = if (hasBindingOverride && binding.customBaseUrl.isNotBlank()) {
            binding.customBaseUrl.trim().trimEnd('/')
        } else {
            vault.getBaseUrl(model.provider).trim().trimEnd('/')
        }
        val format = if (hasBindingOverride && binding.customFormat != null) binding.customFormat else model.provider.format
        val isOverride = hasBindingOverride
        val pool = vault.getApiKeyPool(model.provider).filter { it.enabled && it.apiKey.isNotBlank() }
        if (pool.isEmpty()) {
            val fallbackKey = vault.getApiKey(model.provider).trim()
            if (fallbackKey.isNotBlank() || !model.provider.requiresApiKey) {
                return listOf(
                    ResolvedEndpoint(
                        apiKey = fallbackKey,
                        baseUrl = baseUrl,
                        format = format,
                        poolKeyId = "single:${model.provider.name}",
                        label = binding?.label?.ifBlank { null } ?: "Varsayılan",
                        isModelOverride = isOverride
                    )
                )
            }
            return emptyList()
        }

        val cursor = roundRobinCursor.computeIfAbsent(model.provider) { AtomicInteger(0) }
        val start = Math.floorMod(cursor.getAndIncrement(), pool.size)
        val rotated = (0 until pool.size).map { idx -> pool[(start + idx) % pool.size] }
        val (ready, cooled) = rotated.partition { entry ->
            (cooldownUntilByKeyId[entry.id] ?: 0L) <= nowMs
        }
        val ordered = ready + cooled.sortedBy { cooldownUntilByKeyId[it.id] ?: 0L }
        return ordered.map { entry ->
            ResolvedEndpoint(
                apiKey = entry.apiKey.trim(),
                baseUrl = baseUrl,
                format = format,
                poolKeyId = entry.id,
                label = entry.label.ifBlank { "Anahtar" },
                isModelOverride = isOverride
            )
        }
    }

    fun isFailoverError(error: AiError): Boolean = when (error) {
        is AiError.RateLimitError -> true
        is AiError.QuotaExhaustedError -> true
        is AiError.AuthError -> true
        is AiError.ServerError -> error.httpCode == 502 || error.httpCode == 503
        else -> false
    }

    fun markKeyFailed(keyId: String?, error: AiError, nowMs: Long = System.currentTimeMillis()) {
        if (keyId.isNullOrBlank()) return
        val durationMs = when (error) {
            is AiError.QuotaExhaustedError -> 30L * 60_000L
            is AiError.AuthError -> 15L * 60_000L
            is AiError.RateLimitError -> (error.retryAfterSeconds?.toLong()?.times(1_000L) ?: 60_000L).coerceAtLeast(15_000L)
            is AiError.ServerError -> 30_000L
            else -> 30_000L
        }
        val targetUntil = nowMs + durationMs
        val prev = cooldownUntilByKeyId.putIfAbsent(keyId, targetUntil)
        val updated = if (prev == null) targetUntil else cooldownUntilByKeyId.merge(keyId, targetUntil, ::maxOf) ?: targetUntil
        if (updated == targetUntil) {
            lastErrorByKeyId[keyId] = error.httpCode?.let { "HTTP $it" } ?: error.userMessage.take(40)
        }
    }

    fun markKeySuccess(keyId: String?, nowMs: Long = System.currentTimeMillis()) {
        if (keyId.isNullOrBlank()) return
        val existingUntil = cooldownUntilByKeyId[keyId] ?: 0L
        if (nowMs >= existingUntil) {
            cooldownUntilByKeyId.remove(keyId)
            lastErrorByKeyId.remove(keyId)
        }
    }

    fun remainingCooldownSeconds(keyId: String, nowMs: Long = System.currentTimeMillis()): Int {
        val until = cooldownUntilByKeyId[keyId] ?: return 0
        val rem = until - nowMs
        return if (rem <= 0L) 0 else ((rem + 999L) / 1_000L).toInt()
    }

    fun lastErrorLabel(keyId: String): String = lastErrorByKeyId[keyId].orEmpty()

    fun clearAll() {
        cooldownUntilByKeyId.clear()
        lastErrorByKeyId.clear()
        roundRobinCursor.clear()
    }
}
