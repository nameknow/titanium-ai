package com.titaniumai.app.ai.agent

/**
 * Detects and strips raw leaked tool-call markup (such as DeepSeek DSML blocks or
 * `<tool_call>` tags) and catches transient mid-search filler responses so the agent
 * loop can force a clean tool-free final synthesis step.
 */
object ToolLeakSanitizer {
    private val RAW_LEAK_PATTERNS = listOf(
        Regex("""<\s*[|｜]\s*[|｜]\s*DSML\s*[|｜]\s*[|｜]""", RegexOption.IGNORE_CASE),
        Regex("""<\s*/?\s*(tool_call|function_call|tool_calls)\b""", RegexOption.IGNORE_CASE),
        Regex("""<\|tool_calls_section_begin\|>""", RegexOption.IGNORE_CASE)
    )

    private val STRIP_BLOCK_PATTERNS = listOf(
        Regex(
            """<\s*[|｜]\s*[|｜]\s*DSML\s*[|｜]\s*[|｜]\s*calls\s*>[\s\S]*?(?:<\s*/\s*[|｜]\s*[|｜]\s*DSML\s*[|｜]\s*[|｜]\s*calls\s*>|$)""",
            RegexOption.IGNORE_CASE
        ),
        Regex(
            """<\s*[|｜]\s*[|｜]\s*DSML\s*[|｜]\s*[|｜]\s*invoke[\s\S]*?(?:<\s*/\s*[|｜]\s*[|｜]\s*DSML\s*[|｜]\s*[|｜]\s*invoke\s*>|$)""",
            RegexOption.IGNORE_CASE
        ),
        Regex("""<\s*/?\s*[|｜]\s*[|｜]\s*DSML\s*[|｜]\s*[|｜][^>]*>""", RegexOption.IGNORE_CASE),
        Regex("""<tool_call>[\s\S]*?(?:</tool_call>|$)""", RegexOption.IGNORE_CASE),
        Regex("""<function_call>[\s\S]*?(?:</function_call>|$)""", RegexOption.IGNORE_CASE),
        Regex("""<\|tool_calls_section_begin\|>[\s\S]*?(?:<\|tool_calls_section_end\|>|$)""", RegexOption.IGNORE_CASE)
    )

    private val TRANSIENT_FILLER_REGEX = Regex(
        """(bakıyorum|tarıyorum|araştırıyorum|kontrol ediyorum|inceliyorum|aramaya devam|searching|looking up|checking|let me search)""",
        RegexOption.IGNORE_CASE
    )

    fun containsRawToolCallLeak(text: String): Boolean {
        if (text.isBlank()) return false
        return RAW_LEAK_PATTERNS.any { it.containsMatchIn(text) }
    }

    fun stripRawToolCallLeak(text: String): String {
        if (text.isBlank() || !containsRawToolCallLeak(text)) return text
        var cleaned = text
        STRIP_BLOCK_PATTERNS.forEach { regex ->
            cleaned = regex.replace(cleaned, "")
        }
        return cleaned.replace(Regex("""\n{3,}"""), "\n\n").trim()
    }

    fun isTransientSearchFiller(text: String, hadToolTurns: Boolean): Boolean {
        if (!hadToolTurns) return false
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.length > 220) return false
        if (trimmed.contains("\n|") || trimmed.contains("\n- ") || trimmed.contains("###")) return false
        return TRANSIENT_FILLER_REGEX.containsMatchIn(trimmed)
    }
}
