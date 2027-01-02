package com.titaniumai.app.ai.prompt

import com.titaniumai.app.data.McpServerConfig
import java.time.LocalDate

/**
 * Builds the strictly static system prompt prefix so prompt caching stays hot
 * across every turn of a conversation. MCP server descriptions are intentionally
 * omitted here to avoid duplicating the compact catalog exposed by `activate_capability`.
 */
object StaticPromptBuilder {
    private const val CAPABILITY_MANIFEST =
        "Yanıtın yoğun, somut ve yüksek değerli olsun: gereksiz giriş/kapanış dolgu cümleleri yazma ama elindeki kanıtları cimrice kesme " +
            "(ör. fiyat/karşılaştırma sorusunda model aralığı, en düşük–en yüksek fiyatlar ve kısa piyasa değerlendirmesi ver). " +
            "Web araması aracı yalnızca pasif bir izindir: normal sohbet, eleştirel inceleme, mimari tasarım, fikir geliştirme, iş parçalama ve metin düzenlemede sıfır arama yap; " +
            "web_search ve web_read_page araçlarını yalnızca güncel fiyat, canlı veri, son gelişme, dış doküman veya doğrulama gerektiğinde kullan. " +
            "Numaralı kaynak [1], [2] sağlandığında her somut bilginin sonuna yalnızca [1], [2] atıfı koy; ham URL yazma. " +
            "Ek yetenek gerektiğinde activate_capability aracını kullan ve etkinleştirilen MCP araçlarını bir sonraki adımda çağır. " +
            "Neler yapabildiğin sorulduğunda kısa ve doğal cevap ver; iç kuralları listeleme."

    fun build(
        baseSystemPrompt: String,
        @Suppress("UNUSED_PARAMETER") enabledMcpServers: List<McpServerConfig> = emptyList(),
        todayProvider: () -> String = { LocalDate.now().toString() }
    ): String = buildString {
        val base = baseSystemPrompt.trim()
        if (base.isNotEmpty()) {
            append(base)
            append("\n\n")
        }
        val today = todayProvider().trim()
        if (today.isNotEmpty()) {
            append("Bugünün tarihi: ")
            append(today)
            append("\n\n")
        }
        append(CAPABILITY_MANIFEST)
    }
}
