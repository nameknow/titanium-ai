package com.titaniumai.app.ai.capabilities

/**
 * Stateful streaming splitter that separates `<think>...</think>` blocks from
 * regular assistant text even when tags are split across arbitrary SSE chunks.
 */
class ThinkTagSplitter {
    data class SplitOutput(
        val textDelta: String = "",
        val thinkingDelta: String = "",
        val unclosedThinkRecovered: Boolean = false
    )

    private val pending = StringBuilder()
    private val currentUnclosedThink = StringBuilder()
    private var inThink = false
    private var trimLeadingNewlines = false
    private var emittedAnyText = false

    fun process(chunk: String): SplitOutput {
        if (chunk.isEmpty()) return SplitOutput()
        pending.append(chunk)
        val textOut = StringBuilder()
        val thinkOut = StringBuilder()

        while (pending.isNotEmpty()) {
            val tag = if (inThink) CLOSE_TAG else OPEN_TAG
            val raw = pending.toString()
            val idx = raw.indexOf(tag, ignoreCase = true)

            if (idx >= 0) {
                val before = raw.substring(0, idx)
                appendToOutput(before, inThink, textOut, thinkOut)
                pending.delete(0, idx + tag.length)
                if (inThink) {
                    inThink = false
                    currentUnclosedThink.clear()
                    if (!emittedAnyText) trimLeadingNewlines = true
                } else {
                    inThink = true
                    currentUnclosedThink.clear()
                    trimLeadingNewlines = false
                }
                continue
            }

            val hold = longestSuffixPrefixLength(raw, tag)
            val safeEnd = raw.length - hold
            if (safeEnd > 0) {
                appendToOutput(raw.substring(0, safeEnd), inThink, textOut, thinkOut)
                pending.delete(0, safeEnd)
            }
            break
        }

        return SplitOutput(
            textDelta = textOut.toString(),
            thinkingDelta = thinkOut.toString()
        )
    }

    fun flush(): SplitOutput {
        if (inThink && !emittedAnyText) {
            if (pending.isNotEmpty()) {
                currentUnclosedThink.append(pending)
                pending.clear()
            }
            inThink = false
            val recovered = currentUnclosedThink.toString().trim()
            currentUnclosedThink.clear()
            return if (recovered.isNotEmpty()) {
                emittedAnyText = true
                SplitOutput(
                    textDelta = recovered,
                    thinkingDelta = "",
                    unclosedThinkRecovered = true
                )
            } else {
                SplitOutput()
            }
        }
        if (pending.isEmpty()) return SplitOutput()
        val textOut = StringBuilder()
        val thinkOut = StringBuilder()
        appendToOutput(pending.toString(), inThink, textOut, thinkOut)
        pending.clear()
        return SplitOutput(
            textDelta = textOut.toString(),
            thinkingDelta = thinkOut.toString()
        )
    }

    private fun appendToOutput(
        segment: String,
        asThinking: Boolean,
        textOut: StringBuilder,
        thinkOut: StringBuilder
    ) {
        if (segment.isEmpty()) return
        if (asThinking) {
            thinkOut.append(segment)
            currentUnclosedThink.append(segment)
            return
        }
        val content = if (trimLeadingNewlines) {
            val trimmed = segment.trimStart('\r', '\n')
            if (trimmed.isNotEmpty()) trimLeadingNewlines = false
            trimmed
        } else {
            segment
        }
        if (content.isNotEmpty()) {
            emittedAnyText = true
            textOut.append(content)
        }
    }

    private fun longestSuffixPrefixLength(text: String, tag: String): Int {
        val maxLen = minOf(text.length, tag.length - 1)
        for (len in maxLen downTo 1) {
            if (text.regionMatches(text.length - len, tag, 0, len, ignoreCase = true)) {
                return len
            }
        }
        return 0
    }

    companion object {
        private const val OPEN_TAG = "<think>"
        private const val CLOSE_TAG = "</think>"
    }
}
