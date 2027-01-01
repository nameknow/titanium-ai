package com.titaniumai.app

import com.titaniumai.app.ai.AiError
import com.titaniumai.app.data.ApiFormat
import com.titaniumai.app.data.ApiKeyEntry
import com.titaniumai.app.data.KeyRotationPool
import com.titaniumai.app.data.ModelApiBinding
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.SecretStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class KeyRotationAndModelBindingTest {

    private class PoolTestSecrets(
        private val pools: Map<ProviderId, List<ApiKeyEntry>> = emptyMap(),
        private val bindings: Map<String, ModelApiBinding> = emptyMap(),
        private val baseUrls: Map<ProviderId, String> = emptyMap()
    ) : SecretStore {
        override fun getApiKey(provider: ProviderId): String =
            pools[provider]?.firstOrNull { it.enabled }?.apiKey.orEmpty()
        override fun getApiKeyPool(provider: ProviderId): List<ApiKeyEntry> =
            pools[provider].orEmpty()
        override fun getModelApiBinding(modelUniqueKey: String): ModelApiBinding? =
            bindings[modelUniqueKey]
        override fun getBaseUrl(provider: ProviderId): String =
            baseUrls[provider] ?: provider.defaultBaseUrl
        override fun getGitHubToken(): String = ""
        override fun getMcpToken(serverId: String): String = ""
        override fun hasMcpToken(serverId: String): Boolean = false
        override fun saveMcpToken(serverId: String, token: String) = Unit
        override fun deleteMcpToken(serverId: String) = Unit
    }

    private val testModel = ModelSpec(
        id = "gemini-2.5-flash",
        displayName = "Gemini 2.5 Flash",
        provider = ProviderId.GEMINI
    )

    @Before
    fun resetPool() {
        KeyRotationPool.clearAll()
    }

    @Test
    fun roundRobinRotatesAcrossEnabledKeysAndSkipsDisabled() {
        val secrets = PoolTestSecrets(
            pools = mapOf(
                ProviderId.GEMINI to listOf(
                    ApiKeyEntry(id = "k1", label = "Birincil", apiKey = "key-1", enabled = true),
                    ApiKeyEntry(id = "k2", label = "Devre Dışı", apiKey = "key-2", enabled = false),
                    ApiKeyEntry(id = "k3", label = "Yedek", apiKey = "key-3", enabled = true)
                )
            )
        )

        val first = KeyRotationPool.resolveCandidates(secrets, testModel, nowMs = 1_000L)
        val second = KeyRotationPool.resolveCandidates(secrets, testModel, nowMs = 1_000L)

        assertEquals(listOf("key-1", "key-3"), first.map { it.apiKey })
        assertEquals(listOf("key-3", "key-1"), second.map { it.apiKey })
    }

    @Test
    fun cooledKeyIsDemotedUntilCooldownExpiresAndResetOnSuccess() {
        val secrets = PoolTestSecrets(
            pools = mapOf(
                ProviderId.GEMINI to listOf(
                    ApiKeyEntry(id = "k1", label = "Birincil", apiKey = "key-1"),
                    ApiKeyEntry(id = "k2", label = "Yedek", apiKey = "key-2")
                )
            )
        )
        KeyRotationPool.markKeyFailed(
            keyId = "k1",
            error = AiError.RateLimitError(retryAfterSeconds = 30),
            nowMs = 10_000L
        )
        assertTrue(KeyRotationPool.remainingCooldownSeconds("k1", nowMs = 15_000L) > 0)

        val duringCooldown = KeyRotationPool.resolveCandidates(secrets, testModel, nowMs = 15_000L)
        assertEquals("key-2", duringCooldown.first().apiKey)

        KeyRotationPool.markKeySuccess("k1")
        assertEquals(0, KeyRotationPool.remainingCooldownSeconds("k1", nowMs = 15_000L))
    }

    @Test
    fun failoverErrorClassifierCoversQuotaRateLimitAuthAnd503Only() {
        assertTrue(KeyRotationPool.isFailoverError(AiError.RateLimitError(retryAfterSeconds = 10)))
        assertTrue(KeyRotationPool.isFailoverError(AiError.QuotaExhaustedError(providerName = "Gemini")))
        assertTrue(KeyRotationPool.isFailoverError(AiError.AuthError(httpCode = 401, providerName = "Gemini")))
        assertTrue(KeyRotationPool.isFailoverError(AiError.ServerError(httpCode = 503)))
        assertFalse(KeyRotationPool.isFailoverError(AiError.ServerError(httpCode = 500)))
        assertFalse(KeyRotationPool.isFailoverError(AiError.ApiRequestError(httpCode = 400, rawDetail = "bad")))
    }

    @Test
    fun modelApiBindingOverridesProviderPoolAndFormat() {
        val binding = ModelApiBinding(
            modelUniqueKey = testModel.uniqueKey,
            customBaseUrl = "https://proxy.example.com/v1/",
            customApiKey = "override-secret",
            customFormat = ApiFormat.OPENAI_COMPAT,
            label = "Özel Proxy"
        )
        val secrets = PoolTestSecrets(
            pools = mapOf(
                ProviderId.GEMINI to listOf(ApiKeyEntry(id = "k1", label = "Pool", apiKey = "pool-key"))
            ),
            bindings = mapOf(testModel.uniqueKey to binding)
        )

        val candidates = KeyRotationPool.resolveCandidates(secrets, testModel)
        assertEquals(1, candidates.size)
        assertEquals("override-secret", candidates.first().apiKey)
        assertEquals("https://proxy.example.com/v1", candidates.first().baseUrl)
        assertEquals(ApiFormat.OPENAI_COMPAT, candidates.first().format)
        assertTrue(candidates.first().isModelOverride)
    }
}
