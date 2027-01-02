package com.titaniumai.app.ai.agent

import com.titaniumai.app.ai.ToolExecutionResult

data class AgentBudgetConfig(
    val maxSteps: Int = 8,
    val maxTotalToolCalls: Int = 16,
    val maxWebCalls: Int = DEFAULT_MAX_WEB_CALLS,
    val maxCallsPerServer: Int = 10,
    val maxConsecutiveErrorsPerTool: Int = 2,
    val maxSingleOutputChars: Int = DEFAULT_MAX_SINGLE_OUTPUT_CHARS,
    val maxTotalOutputChars: Int = DEFAULT_MAX_TOTAL_OUTPUT_CHARS,
    val maxParallelReadOnly: Int = 3,
    val maxWebResults: Int = DEFAULT_MAX_WEB_RESULTS,
    val maxWebSnippetChars: Int = DEFAULT_MAX_WEB_SNIPPET_CHARS
) {
    companion object {
        const val DEFAULT_MAX_WEB_CALLS = 6
        const val DEFAULT_MAX_SINGLE_OUTPUT_CHARS = 6_000
        const val DEFAULT_MAX_TOTAL_OUTPUT_CHARS = 32_000
        const val DEFAULT_MAX_WEB_RESULTS = 4
        const val DEFAULT_MAX_WEB_SNIPPET_CHARS = 520
    }
}

/**
 * Thread-safe per-turn guard enforcing total tool call limits, per-turn web call caps,
 * per-server call limits, repeated error circuit breakers, and single/total output size caps.
 */
class AgentBudgetTracker(val config: AgentBudgetConfig = AgentBudgetConfig()) {
    private val lock = Any()
    private var totalCalls: Int = 0
    private var webCalls: Int = 0
    private var totalOutputChars: Int = 0
    private val callsPerServer = mutableMapOf<String, Int>()
    private val consecutiveErrorsByTool = mutableMapOf<String, Int>()

    fun tryAcquireCall(toolName: String, serverId: String?): String? = synchronized(lock) {
        val errCount = consecutiveErrorsByTool[toolName] ?: 0
        if (errCount >= config.maxConsecutiveErrorsPerTool) {
            return "'$toolName' aracı art arda $errCount kez hata verdiği için bu turda durduruldu. Farklı bir yaklaşım dene."
        }
        if (totalCalls >= config.maxTotalToolCalls) {
            return "Tur başına maksimum araç çağrısı (${config.maxTotalToolCalls}) sınırına ulaşıldı; mevcut verilerle yanıtla."
        }
        if (isWebToolName(toolName)) {
            if (webCalls >= config.maxWebCalls) {
                return "Bu turda web araştırma sınırına (${config.maxWebCalls} çağrı) ulaşıldı; elindeki kaynaklarla nihai cevabı yaz."
            }
            webCalls++
        }
        if (!serverId.isNullOrBlank()) {
            val srvCount = callsPerServer[serverId] ?: 0
            if (srvCount >= config.maxCallsPerServer) {
                return "Bu MCP sunucusu için tur başına çağrı sınırına (${config.maxCallsPerServer}) ulaşıldı."
            }
            callsPerServer[serverId] = srvCount + 1
        }
        totalCalls++
        null
    }

    fun isWebBudgetExhausted(): Boolean = synchronized(lock) { webCalls >= config.maxWebCalls }

    fun recordAndClip(toolName: String, rawResult: ToolExecutionResult): ToolExecutionResult = synchronized(lock) {
        if (rawResult.isError) {
            consecutiveErrorsByTool[toolName] = (consecutiveErrorsByTool[toolName] ?: 0) + 1
        } else {
            consecutiveErrorsByTool[toolName] = 0
        }

        val remainingBudget = (config.maxTotalOutputChars - totalOutputChars).coerceAtLeast(0)
        val allowedChars = minOf(config.maxSingleOutputChars, remainingBudget)
        val clippedContent = when {
            allowedChars <= 0 -> "[Araç çıktısı tur toplam boyut sınırına (${config.maxTotalOutputChars} karakter) ulaştığı için kırpıldı.]"
            rawResult.content.length > allowedChars -> {
                val marker = "\n... [çıktı $allowedChars karakter sınırında kırpıldı]"
                val takeLen = (allowedChars - marker.length).coerceAtLeast(0)
                rawResult.content.take(takeLen) + marker
            }
            else -> rawResult.content
        }
        totalOutputChars += clippedContent.length
        rawResult.copy(content = clippedContent)
    }

    fun totalCallsExecuted(): Int = synchronized(lock) { totalCalls }
    fun totalWebCallsExecuted(): Int = synchronized(lock) { webCalls }
    fun totalCharsAccumulated(): Int = synchronized(lock) { totalOutputChars }

    private fun isWebToolName(toolName: String): Boolean =
        toolName == "web_search" || toolName == "web_read_page"
}
