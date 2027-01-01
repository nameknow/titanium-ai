package com.titaniumai.app.ai

import java.net.URI

object McpUrlValidator {
    private val exactLocalCleartextHosts = setOf(
        "localhost",
        "127.0.0.1",
        "10.0.2.2",
        "10.0.3.2",
        "192.168.0.1",
        "192.168.1.1"
    )
    private val localCleartextSuffixes = listOf(
        ".local",
        ".lan",
        ".home.arpa",
        ".internal"
    )

    fun validate(rawUrl: String): String? {
        val clean = rawUrl.trim()
        if (clean.isEmpty()) return "Endpoint URL boş olamaz."
        if (clean.any { it.isWhitespace() }) return "URL içinde boşluk olamaz."
        val uri = runCatching { URI(clean) }.getOrNull() ?: return "Geçerli bir URL girin (ör. https://mcp.example.com/mcp)."
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        if (host.isBlank()) return "URL içinde geçerli bir alan adı (host) bulunamadı."

        return when (scheme) {
            "https" -> null
            "http" -> {
                if (isPermittedLocalHost(host)) null
                else "Android ağ güvenliği ham LAN IP adreslerinde http:// bağlantısını engeller. Yerel sunucu için .local (mDNS, ör. http://bilgisayar.local:3000/mcp), localhost/127.0.0.1 veya https:// kullanın."
            }
            else -> "Yalnızca https:// (veya yerel ağda izinli .local / localhost http://) URL'leri desteklenir."
        }
    }

    private fun isPermittedLocalHost(host: String): Boolean =
        host in exactLocalCleartextHosts || localCleartextSuffixes.any { host.endsWith(it) && host.length > it.length }
}
