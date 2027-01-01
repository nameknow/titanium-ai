package com.titaniumai.app.ai.trace

import com.titaniumai.app.ai.JsonSafe
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.net.URI

@Serializable
data class TraceSource(
    val title: String,
    val url: String,
    val domain: String
) {
    companion object {
        fun fromUrl(title: String, url: String): TraceSource {
            val cleanUrl = url.trim()
            val domain = extractDomain(cleanUrl)
            val cleanTitle = title.trim().ifBlank { domain.ifBlank { cleanUrl } }
            return TraceSource(
                title = cleanTitle,
                url = cleanUrl,
                domain = domain.ifBlank { cleanTitle.take(28) }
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
    fun encode(steps: List<TraceStep>): String =
        if (steps.isEmpty()) "" else runCatching { JsonSafe.json.encodeToString(steps) }.getOrDefault("")

    fun decode(raw: String): List<TraceStep> =
        if (raw.isBlank()) emptyList()
        else runCatching { JsonSafe.json.decodeFromString<List<TraceStep>>(raw) }.getOrDefault(emptyList())
}
