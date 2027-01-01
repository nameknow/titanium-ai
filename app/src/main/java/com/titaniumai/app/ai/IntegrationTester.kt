package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL

object IntegrationTester {

    suspend fun testGitHubToken(rawToken: String): ConnectionTestResult = withContext(Dispatchers.IO) {
        val token = rawToken.trim()
        if (token.isBlank()) {
            return@withContext ConnectionTestResult(false, 0L, message = "Önce GitHub PAT girin.")
        }
        val started = System.currentTimeMillis()
        runCatching {
            val conn = (URL("https://api.github.com/user").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "TitaniumAI-Android/3.4")
                setRequestProperty("Authorization", "Bearer $token")
            }
            val (code, body) = try {
                val c = conn.responseCode
                val stream = if (c in 200..299) conn.inputStream else conn.errorStream
                c to (stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty())
            } finally {
                conn.disconnect()
            }
            val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            if (code !in 200..299) {
                ConnectionTestResult(false, elapsed, message = "GitHub doğrulaması başarısız (HTTP $code). Token izinlerini kontrol edin.")
            } else {
                val login = JsonSafe.parse(body).asObj().str("login").orEmpty()
                val who = if (login.isNotBlank()) " (@$login)" else ""
                ConnectionTestResult(true, elapsed, message = "GitHub bağlantısı doğrulandı$who (${elapsed} ms)")
            }
        }.getOrElse { err ->
            val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            ConnectionTestResult(false, elapsed, message = AiError.classifyThrowable(err).userMessage)
        }
    }

    suspend fun testWebSearchKeys(tavilyKey: String, braveKey: String): ConnectionTestResult =
        withContext(Dispatchers.IO) {
            val cleanTavily = tavilyKey.trim()
            val cleanBrave = braveKey.trim()
            if (cleanTavily.isBlank() && cleanBrave.isBlank()) {
                return@withContext ConnectionTestResult(false, 0L, message = "Test etmek için Tavily veya Brave anahtarı girin.")
            }
            val started = System.currentTimeMillis()
            val parts = mutableListOf<String>()
            var allOk = true

            if (cleanTavily.isNotBlank()) {
                val ok = runCatching { testTavily(cleanTavily) }
                    .getOrElse { false to AiError.classifyThrowable(it).userMessage }
                if (!ok.first) allOk = false
                parts.add("Tavily: ${ok.second}")
            }
            if (cleanBrave.isNotBlank()) {
                val ok = runCatching { testBrave(cleanBrave) }
                    .getOrElse { false to AiError.classifyThrowable(it).userMessage }
                if (!ok.first) allOk = false
                parts.add("Brave: ${ok.second}")
            }
            val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            ConnectionTestResult(allOk, elapsed, message = "${parts.joinToString(" · ")} (${elapsed} ms)")
        }

    private fun testTavily(apiKey: String): Pair<Boolean, String> {
        val payload = buildJsonObject {
            put("query", "titanium")
            put("max_results", 1)
        }.toString()
        val conn = (URL("https://api.tavily.com/search").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer $apiKey")
        }
        return try {
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code in 200..299) {
                true to "Doğrulandı"
            } else {
                val errBody = runCatching { conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } }.getOrNull().orEmpty()
                val retryAfter = conn.getHeaderField("Retry-After")
                false to AiError.classifyHttpError(code, errBody, retryAfter, "Tavily").userMessage
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun testBrave(apiKey: String): Pair<Boolean, String> {
        val conn = (URL("https://api.search.brave.com/res/v1/web/search?q=titanium&count=1").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("X-Subscription-Token", apiKey)
        }
        return try {
            val code = conn.responseCode
            if (code in 200..299) {
                true to "Doğrulandı"
            } else {
                val errBody = runCatching { conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } }.getOrNull().orEmpty()
                val retryAfter = conn.getHeaderField("Retry-After")
                false to AiError.classifyHttpError(code, errBody, retryAfter, "Brave Search").userMessage
            }
        } finally {
            conn.disconnect()
        }
    }
}
