package com.titaniumai.app.ai.trace

import com.titaniumai.app.ai.JsonSafe
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.net.URI

@Serializable
data class TraceSource(
    val title: String,
    val url: String,
    val domain: String,
    val citationIndex: Int? = null
) {
    companion object {
        fun fromUrl(title: String, url: String, citationIndex: Int? = null): TraceSource {
            val cleanUrl = url.trim()
            val domain = extractDomain(cleanUrl)
            val cleanTitle = title.trim().ifBlank { domain.ifBlank { cleanUrl } }
            return TraceSource(
                title = cleanTitle,
                url = cleanUrl,
                domain = domain.ifBlank { cleanTitle.take(28) },
                citationIndex = citationIndex
            )
        }

        fun extractDomain(url: String): String {
            val raw = url.trim()
            if (raw.isEmpty()) return ""
            return runCatching {
                URI(raw).host?.lowercase()?.removePrefix("www.").orEmpty()
            }.getOrDefault("")
        }
    }
}

@Serializable
enum class TraceStepType {
    WEB_SEARCH,
    GITHUB,
    MCP,
    CAPABILITY,
    IMAGE_GEN,
    TOOL
}

@Serializable
enum class TraceStepStatus {
    RUNNING,
    COMPLETED,
    FAILED
}

@Serializable
data class TraceStep(
    val id: String,
    val type: TraceStepType,
    val title: String,
    val summary: String,
    val status: TraceStepStatus,
    val sources: List<TraceSource> = emptyList()
)

object TraceStepCodec {
    private val HEADER_REGEX = Regex("""^\*\*(.+?)\*\*(?::|\s+[—-])\s*(.*)$""")
    private val QUERY_REGEX = Regex("""^Sorgu\s*\((.+?)\):\s*(.+)$""")
    private val LINK_REGEX = Regex("""^-\s+\[(.+?)]\((https?://[^)\s]+)\)$""")
    private val ERROR_WORDS = listOf("hata", "başarısız", "engellendi", "reddedildi", "bulunamadı")

    fun encode(steps: List<TraceStep>): String =
        if (steps.isEmpty()) "" else runCatching { JsonSafe.json.encodeToString(steps) }.getOrDefault("")

    fun decode(raw: String): List<TraceStep> =
        if (raw.isBlank()) emptyList()
        else runCatching { JsonSafe.json.decodeFromString<List<TraceStep>>(raw) }.getOrDefault(emptyList())

    fun fromLegacyMarkdown(raw: String): List<TraceStep> {
        if (raw.isBlank()) return emptyList()
        val steps = mutableListOf<TraceStep>()
        var currentTitle = ""
        var currentType = TraceStepType.TOOL
        var currentSummary = ""
        var currentStatus = TraceStepStatus.COMPLETED
        val currentSources = mutableListOf<TraceSource>()
        var hasCurrent = false

        fun flush() {
            if (!hasCurrent) return
            val title = currentTitle.ifBlank { "Araştırma" }
            val summary = currentSummary.ifBlank {
                if (currentSources.isNotEmpty()) "$title · ${currentSources.size} kaynak" else title
            }
            steps.add(
                TraceStep(
                    id = "legacy_${steps.size}",
                    type = currentType,
                    title = title,
                    summary = summary,
                    status = currentStatus,
                    sources = currentSources.toList()
                )
            )
            currentTitle = ""
            currentType = TraceStepType.TOOL
            currentSummary = ""
            currentStatus = TraceStepStatus.COMPLETED
            currentSources.clear()
            hasCurrent = false
        }

        raw.replace("\r\n", "\n").lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@forEach
            val header = HEADER_REGEX.matchEntire(trimmed)
            if (header != null) {
                flush()
                val toolName = header.groupValues[1].trim()
                val summary = header.groupValues[2].trim()
                currentType = inferLegacyType(toolName)
                currentTitle = toolName
                currentSummary = summary
                val lower = summary.lowercase()
                currentStatus = if (ERROR_WORDS.any { lower.contains(it) }) TraceStepStatus.FAILED else TraceStepStatus.COMPLETED
                hasCurrent = true
                return@forEach
            }
            val query = QUERY_REGEX.matchEntire(trimmed)
            if (query != null) {
                flush()
                currentType = TraceStepType.WEB_SEARCH
                currentTitle = "Web araması (${query.groupValues[1].trim()})"
                currentSummary = query.groupValues[2].trim()
                currentStatus = TraceStepStatus.COMPLETED
                hasCurrent = true
                return@forEach
            }
            val link = LINK_REGEX.matchEntire(trimmed)
            if (link != null) {
                if (!hasCurrent) {
                    currentType = TraceStepType.WEB_SEARCH
                    currentTitle = "Web araması"
                    currentSummary = ""
                    currentStatus = TraceStepStatus.COMPLETED
                    hasCurrent = true
                }
                currentSources.add(TraceSource.fromUrl(link.groupValues[1], link.groupValues[2]))
            }
        }
        flush()
        return steps
    }

    private fun inferLegacyType(toolName: String): TraceStepType {
        val lower = toolName.lowercase()
        return when {
            lower == "web_search" || lower == "web_read_page" -> TraceStepType.WEB_SEARCH
            lower.startsWith("github_") -> TraceStepType.GITHUB
            lower.startsWith("mcp_") -> TraceStepType.MCP
            lower == "activate_capability" -> TraceStepType.CAPABILITY
            lower == "generate_image" -> TraceStepType.IMAGE_GEN
            else -> TraceStepType.TOOL
        }
    }
}
