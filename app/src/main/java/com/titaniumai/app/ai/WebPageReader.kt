package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.trace.TraceSource
import com.titaniumai.app.ai.trace.TraceStepType
import com.titaniumai.app.data.SecretStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL

class WebPageReader(
    private val secretStore: SecretStore? = null,
    private val httpRequester: WebHttpRequester? = null,
    private val maxChars: Int = MAX_PAGE_CHARS
) {
    fun asAppTool(): AppTool = object : AppTool {
        override val isReadOnly: Boolean = true
        override val traceType: TraceStepType = TraceStepType.WEB_SEARCH
        override val definition = ToolDefinition(
            name = "web_read_page",
            description = "Belirtilen http/https web sayfasının metin içeriğini okur. Web aramasında doğru URL bulunduysa ancak fiyat veya teknik detay özet içinde kesildiyse kullan.",
            inputSchemaJson = """{"type":"object","properties":{"url":{"type":"string","description":"Okunacak tam http:// veya https:// adresi"},"query":{"type":"string","description":"İsteğe bağlı odaklanılacak konu veya anahtar kelime"}},"required":["url"]}"""
        )

        override suspend fun execute(args: JsonObject): ToolExecutionResult {
            val url = args.str("url")?.trim().orEmpty()
            val query = args.str("query")?.trim().orEmpty()
            if (!isValidHttpUrl(url)) {
                return ToolExecutionResult(
                    content = "Hata: 'url' yalnızca geçerli bir http:// veya https:// adresi olmalıdır.",
                    summary = "Geçersiz sayfa URL'si",
                    isError = true,
                    traceType = TraceStepType.WEB_SEARCH
                )
            }
            val (title, text, err) = readPage(url, query)
            if (text.isBlank()) {
                val reason = err ?: "Sayfa içeriği okunamadı."
                return ToolExecutionResult(
                    content = "Sayfa okunamadı ($url): $reason",
                    summary = "Sayfa okunamadı",
                    isError = true,
                    traceType = TraceStepType.WEB_SEARCH
                )
            }
            val clipped = clipContent(focusOnQuery(text, query), maxChars)
            val domain = TraceSource.extractDomain(url).ifBlank { url }
            val displayTitle = title.ifBlank { domain }
            return ToolExecutionResult(
                content = "$displayTitle | $url\n$clipped",
                summary = "Sayfa okundu · $domain",
                sources = listOf("[$displayTitle]($url)"),
                traceSources = listOf(TraceSource.fromUrl(displayTitle, url)),
                traceType = TraceStepType.WEB_SEARCH
            )
        }
    }

    internal suspend fun readPage(url: String, query: String = ""): Triple<String, String, String?> =
        withContext(Dispatchers.IO) {
            val tavilyKey = secretStore?.getTavilyApiKey().orEmpty().trim()
            if (tavilyKey.isNotBlank()) {
                val extracted = extractViaTavily(url, query, tavilyKey)
                if (extracted != null && extracted.second.isNotBlank()) {
                    return@withContext Triple(extracted.first, extracted.second, null)
                }
            }
            fetchHtmlAsText(url)
        }

    private suspend fun extractViaTavily(url: String, query: String, apiKey: String): Pair<String, String>? {
        val headers = mapOf(
            "Content-Type" to "application/json",
            "Accept" to "application/json",
            "Authorization" to "Bearer $apiKey"
        )
        val payload = buildJsonObject {
            put("urls", buildJsonArray { add(url) })
            put("format", "text")
            if (query.isNotBlank()) put("query", query)
        }.toString()
        val (_, http) = executeHttp("POST", "https://api.tavily.com/extract", headers, payload)
        if (http == null || http.statusCode !in 200..299) return null
        val root = JsonSafe.parse(http.body).asObj() ?: return null
        val first = root.arr("results")?.firstOrNull().asObj() ?: return null
        val raw = first.str("raw_content").orEmpty().ifBlank { first.str("content").orEmpty() }
            .replace(Regex("\\s+"), " ").trim()
        if (raw.isBlank()) return null
        return first.str("title").orEmpty().trim() to raw
    }

    private suspend fun fetchHtmlAsText(url: String): Triple<String, String, String?> {
        val headers = mapOf("User-Agent" to "Mozilla/5.0 (Linux; Android 15) TitaniumAI/3.5", "Accept" to "text/html,*/*")
        val (err, http) = executeHttp("GET", url, headers, null)
        if (err != null || http == null) return Triple("", "", err ?: "Bağlantı kurulamadı.")
        if (http.statusCode !in 200..299) return Triple("", "", "HTTP ${http.statusCode}")
        val title = TITLE_REGEX.find(http.body)?.groupValues?.getOrNull(1)?.let(::decodeEntities)?.trim().orEmpty()
        val plain = htmlToPlainText(http.body)
        return Triple(title, plain, if (plain.isBlank()) "Sayfada okunabilir metin bulunamadı." else null)
    }

    private suspend fun executeHttp(
        method: String,
        endpoint: String,
        headers: Map<String, String>,
        body: String?
    ): Pair<String?, WebHttpResponse?> = try {
        val response = httpRequester?.invoke(method, endpoint, headers, body)
            ?: defaultRequest(method, endpoint, headers, body)
        null to response
    } catch (c: CancellationException) {
        throw c
    } catch (t: Throwable) {
        AiError.classifyThrowable(t).userMessage to null
    }

    private fun defaultRequest(method: String, endpoint: String, headers: Map<String, String>, body: String?): WebHttpResponse {
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            if (body != null) doOutput = true
        }
        return try {
            if (body != null) conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            WebHttpResponse(code, text)
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val MAX_PAGE_CHARS = 4_000
        private val BLOCK_NOISE = Regex("(?is)<(script|style|noscript)[^>]*>.*?</\\1>|<!--.*?-->")
        private val TAG_REGEX = Regex("(?s)<[^>]+>")
        private val TITLE_REGEX = Regex("(?is)<title[^>]*>(.*?)</title>")

        internal fun isValidHttpUrl(url: String): Boolean =
            (url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)) &&
                url.length > 10 && !url.any { it.isWhitespace() }

        internal fun htmlToPlainText(html: String): String =
            decodeEntities(html.replace(BLOCK_NOISE, " ").replace(TAG_REGEX, " "))
                .replace(Regex("\\s+"), " ").trim()

        private fun decodeEntities(s: String): String = s
            .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<")
            .replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")

        internal fun focusOnQuery(text: String, query: String): String {
            if (query.isBlank() || text.length <= MAX_PAGE_CHARS) return text
            val tokens = query.lowercase().split(Regex("\\s+")).filter { it.length >= 3 }
            val hitIdx = tokens.mapNotNull { t -> text.lowercase().indexOf(t).takeIf { it >= 0 } }.minOrNull()
                ?: return text
            val start = (hitIdx - 300).coerceAtLeast(0)
            return if (start == 0) text else "..." + text.substring(start)
        }

        internal fun clipContent(text: String, limit: Int): String {
            val safeLimit = limit.coerceAtLeast(64)
            if (text.length <= safeLimit) return text
            return text.take(safeLimit - 3).trimEnd() + "..."
        }
    }
}
