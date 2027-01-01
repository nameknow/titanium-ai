package com.titaniumai.app.ai.agent

import com.titaniumai.app.ai.ToolTurnRecord

/**
 * Keeps multi-step agent memory growth linear by preserving the latest tool step
 * verbatim while compacting older bulky tool outputs (>500 chars) down to a
 * high-signal excerpt (~320 chars) ONLY in the outgoing request copy.
 * Call metadata (`thoughtSignature`, `providerCallId`) and thinking blocks remain untouched.
 */
object ToolTurnCompactor {
    private const val COMPACT_THRESHOLD_CHARS = 500
    const val DEFAULT_OLDER_MAX_CHARS = 320
    private val HIGH_SIGNAL_REGEX = Regex(
        """(\[\d+]|^\s*#{1,4}\s|^\s*\d+\s*[:|]|\b(?:fun|class|interface|object|val|var|def|function|const|import|error|exception|failed|http\s+[45]\d\d)\b|"[^"]+"\s*:|\d{1,3}(?:\.\d{3})+(?:,\d{2})?\s*(?:tl|₺)|\d{4}-\d{2}-\d{2}|[$€]\s*\d+)""",
        RegexOption.IGNORE_CASE
    )
    private const val COMPACT_TAG = " …[özetlendi]"

    fun compactForNextStep(
        toolTurns: List<ToolTurnRecord>,
        maxOlderResultChars: Int = DEFAULT_OLDER_MAX_CHARS
    ): List<ToolTurnRecord> {
        if (toolTurns.size <= 1) return toolTurns
        val cap = maxOlderResultChars.coerceAtLeast(80)
        val lastIdx = toolTurns.lastIndex
        return toolTurns.mapIndexed { idx, record ->
            if (idx == lastIdx) {
                record
            } else {
                val compactedResults = record.results.map { output ->
                    if (output.content.length <= COMPACT_THRESHOLD_CHARS) output
                    else output.copy(content = compactContent(output.content, cap))
                }
                record.copy(results = compactedResults)
            }
        }
    }

    internal fun compactContent(raw: String, maxChars: Int = DEFAULT_OLDER_MAX_CHARS): String {
        val normalized = raw.replace("\r\n", "\n").trim()
        if (normalized.length <= maxChars) return normalized
        val budget = (maxChars - COMPACT_TAG.length).coerceAtLeast(40)
        val lines = normalized.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val prioritized = lines.filter { HIGH_SIGNAL_REGEX.containsMatchIn(it) }
        val pool = if (prioritized.isNotEmpty()) prioritized + lines.filterNot { it in prioritized } else lines
        val buf = StringBuilder()
        for (line in pool) {
            if (buf.length >= budget) break
            val sep = if (buf.isEmpty()) "" else "\n"
            val remaining = budget - buf.length - sep.length
            if (remaining <= 0) break
            buf.append(sep)
            buf.append(if (line.length <= remaining) line else line.take(remaining).trimEnd())
        }
        val body = buf.toString().ifBlank { normalized.take(budget).trimEnd() }
        return body.take(budget).trimEnd() + COMPACT_TAG
    }
}
