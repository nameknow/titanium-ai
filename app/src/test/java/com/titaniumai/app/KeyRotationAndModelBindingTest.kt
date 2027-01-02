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
    fun stickyPrimaryKeyStaysPinnedAcrossCallsUntilFailoverAndSkipsDisabled() {
        val secrets = PoolTestSecrets(
            pools = mapOf(
                ProviderId.GEMINI to listOf(
                    ApiKeyEntry(id = "k1", label = "Birincil", apiKey = "key-1", enabled = true),
                    ApiKeyEntry(id = "k2", label = "Devre Dışı", apiKey = "key-2", enabled = false),
                    ApiKeyEntry(id = "k3", label = "Yedek", apiKey = "key-3", enabled = true)
                )
            )
        )

        val first = KeyRotationPool.resolveCandidates(secrets, testModel, nowMs = 1_000L, sessionId = "s1")
        val second = KeyRotationPool.resolveCandidates(secrets, testModel, nowMs = 1_500L, sessionId = "s1")

        assertEquals(listOf("key-1", "key-3"), first.map { it.apiKey })
        assertEquals(listOf("key-1", "key-3"), second.map { it.apiKey })

        KeyRotationPool.markKeyFailed("k1", AiError.RateLimitError(retryAfterSeconds = 30), nowMs = 2_000L)
        val afterFail = KeyRotationPool.resolveCandidates(secrets, testModel, nowMs = 2_500L, sessionId = "s1")
        assertEquals(listOf("key-3", "key-1"), afterFail.map { it.apiKey })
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

    @Test
    fun monotonicCooldownPreventsShort503FromOverwritingQuotaCooldownAnd502FailsOver() {
        assertTrue(KeyRotationPool.isFailoverError(AiError.ServerError(httpCode = 502)))
        KeyRotationPool.markKeyFailed("k1", AiError.QuotaExhaustedError("Gemini"), nowMs = 1_000L)
        val afterQuota = KeyRotationPool.remainingCooldownSeconds("k1", nowMs = 1_000L)
        KeyRotationPool.markKeyFailed("k1", AiError.ServerError(httpCode = 503), nowMs = 2_000L)
        val afterShort503 = KeyRotationPool.remainingCooldownSeconds("k1", nowMs = 2_000L)
        assertTrue(afterShort503 >= afterQuota - 2)
        KeyRotationPool.markKeySuccess("k1", nowMs = 5_000L)
        assertTrue(KeyRotationPool.remainingCooldownSeconds("k1", nowMs = 5_000L) > 0)
    }

    @Test
    fun customBaseUrlOnlyBindingKeepsProviderPoolRotationActive() {
        val binding = ModelApiBinding(
            modelUniqueKey = testModel.uniqueKey,
            customBaseUrl = "https://proxy.example.com/v1/",
            customApiKey = "",
            customFormat = ApiFormat.OPENAI_COMPAT
        )
        val secrets = PoolTestSecrets(
            pools = mapOf(
                ProviderId.GEMINI to listOf(
                    ApiKeyEntry(id = "k1", label = "P1", apiKey = "pool-1"),
                    ApiKeyEntry(id = "k2", label = "P2", apiKey = "pool-2")
                )
            ),
            bindings = mapOf(testModel.uniqueKey to binding)
        )
        val candidates = KeyRotationPool.resolveCandidates(secrets, testModel, nowMs = 1_000L)
        assertEquals(listOf("pool-1", "pool-2"), candidates.map { it.apiKey })
        assertTrue(candidates.all { it.baseUrl == "https://proxy.example.com/v1" && it.isModelOverride })
    }

    @Test
    fun aiClientFailsOverOn429BeforeOutputButDoesNotFailOverAfterThinkingDelta() = kotlinx.coroutines.test.runTest {
        val secrets = PoolTestSecrets(
            pools = mapOf(
                ProviderId.GEMINI to listOf(
                    ApiKeyEntry(id = "k1", label = "K1", apiKey = "key-1"),
                    ApiKeyEntry(id = "k2", label = "K2", apiKey = "key-2")
                )
            )
        )
        val callsPreOutput = mutableListOf<String>()
        val preOutputProtocol = object : com.titaniumai.app.ai.ChatProtocol {
            override suspend fun stream(
                request: com.titaniumai.app.ai.ProtocolRequest,
                onChunk: (com.titaniumai.app.ai.StreamChunk) -> Unit
            ): com.titaniumai.app.ai.ProtocolStreamResult {
                callsPreOutput.add(request.apiKey)
                if (request.apiKey == "key-1") throw AiError.RateLimitError(retryAfterSeconds = 15)
                onChunk(com.titaniumai.app.ai.StreamChunk(textDelta = "ok"))
                return com.titaniumai.app.ai.ProtocolStreamResult(text = "ok", thinking = "")
            }
        }
        val client1 = com.titaniumai.app.ai.AiClient(secrets, geminiProtocol = preOutputProtocol)
        val okRes = client1.streamReply(testModel, emptyList(), "", com.titaniumai.app.data.ReasoningEffort.OFF, emptyMap()) {}
        assertEquals("ok", okRes.text)
        assertEquals(listOf("key-1", "key-2"), callsPreOutput)

        KeyRotationPool.clearAll()
        val callsAfterThink = mutableListOf<String>()
        val afterThinkProtocol = object : com.titaniumai.app.ai.ChatProtocol {
            override suspend fun stream(
                request: com.titaniumai.app.ai.ProtocolRequest,
                onChunk: (com.titaniumai.app.ai.StreamChunk) -> Unit
            ): com.titaniumai.app.ai.ProtocolStreamResult {
                callsAfterThink.add(request.apiKey)
                onChunk(com.titaniumai.app.ai.StreamChunk(thinkingDelta = "hmm"))
                throw AiError.RateLimitError(retryAfterSeconds = 15)
            }
        }
        val client2 = com.titaniumai.app.ai.AiClient(secrets, geminiProtocol = afterThinkProtocol)
        var failed = false
        try {
            client2.streamReply(testModel, emptyList(), "", com.titaniumai.app.data.ReasoningEffort.OFF, emptyMap()) {}
        } catch (_: AiError.RateLimitError) {
            failed = true
        }
        assertTrue(failed)
        assertEquals(1, callsAfterThink.size)
    }

    @Test
    fun singleKeyWithRetryDoesNotRetryAfterThinkingDelta() = kotlinx.coroutines.test.runTest {
        val singleSecrets = PoolTestSecrets(
            pools = mapOf(
                ProviderId.GEMINI to listOf(ApiKeyEntry(id = "only1", label = "Only", apiKey = "single-key"))
            )
        )
        var attempts = 0
        val proto = object : com.titaniumai.app.ai.ChatProtocol {
            override suspend fun stream(
                request: com.titaniumai.app.ai.ProtocolRequest,
                onChunk: (com.titaniumai.app.ai.StreamChunk) -> Unit
            ): com.titaniumai.app.ai.ProtocolStreamResult {
                attempts++
                onChunk(com.titaniumai.app.ai.StreamChunk(thinkingDelta = "partial thought"))
                throw AiError.ServerError(httpCode = 503)
            }
        }
        val client = com.titaniumai.app.ai.AiClient(singleSecrets, geminiProtocol = proto)
        var threw = false
        try {
            client.streamReply(testModel, emptyList(), "", com.titaniumai.app.data.ReasoningEffort.OFF, emptyMap()) {}
        } catch (_: AiError.ServerError) {
            threw = true
        }
        assertTrue(threw)
        assertEquals(1, attempts)
    }
}
