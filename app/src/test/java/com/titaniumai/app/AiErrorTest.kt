package com.titaniumai.app

import com.titaniumai.app.ai.AiError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiErrorTest {

    @Test
    fun classifiesAuthNotFoundRateLimitContextAndServerErrors() {
        val auth = AiError.classifyHttpError(401, """{"error":{"message":"Invalid key"}}""", null, "OpenAI", "gpt-6")
        assertTrue(auth is AiError.AuthError)
        assertFalse(auth.isRetryable)

        val notFound = AiError.classifyHttpError(404, """{"error":{"message":"Model missing"}}""", null, "OpenRouter", "foo/bar")
        assertTrue(notFound is AiError.ModelNotFoundError)
        assertTrue(notFound.userMessage.contains("foo/bar"))

        val rate = AiError.classifyHttpError(429, """{"error":{"message":"Rate limit"}}""", "7", "Anthropic", "claude")
        assertTrue(rate is AiError.RateLimitError)
        assertTrue(rate.isRetryable)
        assertEquals(7, (rate as AiError.RateLimitError).retryAfterSeconds)

        val overflow = AiError.classifyHttpError(400, """{"error":{"message":"maximum context length exceeded"}}""", null, "OpenAI", "gpt")
        assertTrue(overflow is AiError.ContextOverflowError)

        val server = AiError.classifyHttpError(503, "Service Unavailable", null, "Gemini", "gemini")
        assertTrue(server is AiError.ServerError)
        assertTrue(server.isRetryable)
    }

    @Test
    fun parsesRetryAfterHeaderSafely() {
        assertEquals(5, AiError.parseRetryAfterSeconds("5"))
        assertEquals(30, AiError.parseRetryAfterSeconds("120"))
        assertEquals(1, AiError.parseRetryAfterSeconds("0"))
        assertNull(AiError.parseRetryAfterSeconds("invalid"))
        assertNull(AiError.parseRetryAfterSeconds(null))
    }

    @Test
    fun withRetryAppliesBackoffAndRespectsRetryAfter() = runTest {
        val delays = mutableListOf<Long>()
        var attempts = 0

        val result = AiError.withRetry(
            maxRetries = 2,
            delayFn = { ms -> delays.add(ms) }
        ) {
            attempts++
            when (attempts) {
                1 -> throw AiError.RateLimitError(retryAfterSeconds = 4)
                2 -> throw AiError.ServerError(502)
                else -> "ok"
            }
        }

        assertEquals("ok", result)
        assertEquals(3, attempts)
        assertEquals(listOf(4_000L, 3_500L), delays)
    }

    @Test
    fun withRetryDoesNotRetryAuthErrors() = runTest {
        var attempts = 0
        val failed = runCatching {
            AiError.withRetry(maxRetries = 2, delayFn = {}) {
                attempts++
                throw AiError.AuthError(401, "OpenAI")
            }
        }
        assertTrue(failed.isFailure)
        assertEquals(1, attempts)
    }
}
