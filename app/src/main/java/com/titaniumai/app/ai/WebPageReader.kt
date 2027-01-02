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
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.URL

class WebPageReader(
    private val secretStore: SecretStore? = null,
    private val httpRequester: WebHttpRequester? = null,
    private val maxChars: Int = MAX_PAGE_CHARS,
    private val hostResolver: (String) -> Array<InetAddress> = { InetAddress.getAllByName(it) }
) {
    fun asAppTool(): AppTool = object : AppTool {
        override val isReadOnly: Boolean = true
        override val isOutboundWebTool: Boolean = true
        override val traceType: TraceStepType = TraceStepType.WEB_SEARCH
        override val definition = ToolDefinition(
            name = "web_read_page",
            description = "Belirtilen http/https web sayfasının metin içeriğini okur. Web aramasında doğru URL bulunduysa ancak fiyat veya teknik detay özet içinde kesildiyse kullan.",
            inputSchemaJson = """{"type":"object","properties":{"url":{"type":"string","description":"Okunacak tam http:// veya https:// adresi"},"query":{"type":"string","description":"İsteğe bağlı odaklanılacak konu veya anahtar kelime"}},"required":["url"]}"""
        )

        override suspend fun execute(args: JsonObject): ToolExecutionResult {
            val url = args.str("url")?.trim().orEmpty()
            val query = args.str("query")?.trim().orEmpty()
            val urlError = validatePublicHttpUrl(url, hostResolver)
            if (urlError != null) {
                return ToolExecutionResult(
                    content = "Hata: $urlError",
                    summary = "Geçersiz veya engellenen URL",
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
            val urlErr = validatePublicHttpUrl(url, hostResolver)
            if (urlErr != null) return@withContext Triple("", "", urlErr)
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
        val headers = mapOf("User-Agent" to "Mozilla/5.0 (Linux; Android 15) TitaniumAI/5.0", "Accept" to "text/html,*/*")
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
        var currentUrl = endpoint
        var redirects = 0
        while (true) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 10_000
                readTimeout = 15_000
                instanceFollowRedirects = false
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
                if (body != null && redirects == 0) doOutput = true
            }
            try {
                if (body != null && redirects == 0) conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                if (code in REDIRECT_CODES) {
                    if (redirects >= MAX_REDIRECTS) throw IllegalStateException("Çok fazla yönlendirme (>$MAX_REDIRECTS).")
                    val loc = conn.getHeaderField("Location")?.trim().orEmpty()
                    if (loc.isBlank()) throw IllegalStateException("Yönlendirme adresi boş.")
                    val resolved = URI(currentUrl).resolve(loc).toString()
                    val ssrfErr = validatePublicHttpUrl(resolved, hostResolver)
                    if (ssrfErr != null) throw SecurityException(ssrfErr)
                    currentUrl = resolved
                    redirects++
                    continue
                }
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val bytes = stream?.use { readBoundedBytes(it, MAX_RESPONSE_BYTES) } ?: ByteArray(0)
                return WebHttpResponse(code, String(bytes, Charsets.UTF_8))
            } finally {
                conn.disconnect()
            }
        }
    }

    companion object {
        const val MAX_PAGE_CHARS = 4_000
        const val MAX_RESPONSE_BYTES = 512 * 1024
        const val MAX_REDIRECTS = 3
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private val BLOCK_NOISE = Regex("(?is)<(script|style|noscript)[^>]*>.*?</\\1>|<!--.*?-->")
        private val TAG_REGEX = Regex("(?s)<[^>]+>")
        private val TITLE_REGEX = Regex("(?is)<title[^>]*>(.*?)</title>")

        internal fun readBoundedBytes(input: java.io.InputStream, maxBytes: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8 * 1024)
            var remaining = maxBytes
            while (remaining > 0) {
                val read = input.read(buf, 0, minOf(buf.size, remaining))
                if (read <= 0) break
                out.write(buf, 0, read)
                remaining -= read
            }
            return out.toByteArray()
        }

        internal fun isValidHttpUrl(url: String): Boolean =
            (url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)) &&
                url.length > 10 && !url.any { it.isWhitespace() }

        internal fun validatePublicHttpUrl(
            url: String,
            resolver: (String) -> Array<InetAddress> = { InetAddress.getAllByName(it) }
        ): String? {
            if (!isValidHttpUrl(url)) return "'url' yalnızca geçerli bir http:// veya https:// adresi olmalıdır."
            val host = runCatching { URI(url).host?.lowercase()?.trimEnd('.') }.getOrNull().orEmpty()
            if (host.isBlank() || host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) {
                return "Yerel veya özel ağ adreslerine erişim engellendi."
            }
            val addrs = runCatching { resolver(host) }.getOrNull()
            if (addrs == null || addrs.isEmpty()) {
                return "Alan adı çözümlenemediği için sayfa engellendi."
            }
            if (addrs.any { isBlockedAddress(it) }) {
                return "Özel veya dahili IP adreslerine erişim güvenlik nedeniyle engellendi."
            }
            return null
        }

        private fun isBlockedIpv4Bytes(b0: Int, b1: Int): Boolean {
            if (b0 == 0 || b0 == 127 || b0 == 10) return true
            if (b0 == 100 && b1 in 64..127) return true
            if (b0 == 169 && b1 == 254) return true
            if (b0 == 172 && b1 in 16..31) return true
            if (b0 == 192 && b1 == 168) return true
            return false
        }

        internal fun isBlockedAddress(addr: InetAddress): Boolean {
            if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
                addr.isSiteLocalAddress || addr.isMulticastAddress
            ) return true
            val b = addr.address
            if (addr is Inet4Address && b.size == 4) {
                return isBlockedIpv4Bytes(b[0].toInt() and 0xFF, b[1].toInt() and 0xFF)
            }
            if (addr is Inet6Address && b.size == 16) {
                val isV4Mapped = (0..9).all { b[it] == 0.toByte() } &&
                    (b[10].toInt() and 0xFF) == 0xFF &&
                    (b[11].toInt() and 0xFF) == 0xFF
                if (isV4Mapped) {
                    return isBlockedIpv4Bytes(b[12].toInt() and 0xFF, b[13].toInt() and 0xFF)
                }
                val first = b[0].toInt() and 0xFF
                if ((first and 0xFE) == 0xFC) return true
            }
            return false
        }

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
