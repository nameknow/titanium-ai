package com.titaniumai.app.components

sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class CodeBlock(val language: String, val code: String) : MdBlock
    data class BulletItem(val marker: String, val text: String, val indentLevel: Int = 0) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
}

sealed interface InlineToken {
    data class Plain(val text: String) : InlineToken
    data class Bold(val text: String) : InlineToken
    data class Italic(val text: String) : InlineToken
    data class Strike(val text: String) : InlineToken
    data class Code(val text: String) : InlineToken
    data class Link(val label: String, val url: String) : InlineToken
}

object MarkdownParser {
    private val ORDERED_LIST_REGEX = Regex("^(\\d+\\.)\\s+(.*)$")
    private val TABLE_SEP_REGEX = Regex("^\\|?[\\s:|-]+\\|?$")
    private val ESCAPE_REGEX = Regex("""\\([*_`~\\\[\]])""")
    private val INLINE_REGEX = Regex(
        """(`[^`\n]+`|\\[*_`~\\\[\]]|\[[^\]\n]+]\(https?://[^\s)]+\)|\*\*(?:\\.|[^*\n])+\*\*|~~(?:\\.|[^~\n])+~~|\*(?:\\.|[^*\n])+\*)"""
    )

    fun splitStablePrefix(raw: String): Pair<String, String> {
        val normalized = raw.replace("\r\n", "\n")
        var inCodeFence = false
        var lastSafeBoundary = 0
        var lineStart = 0
        val len = normalized.length
        while (lineStart < len) {
            val nl = normalized.indexOf('\n', lineStart)
            val lineEnd = if (nl >= 0) nl else len
            val trimmed = normalized.substring(lineStart, lineEnd).trim()
            if (trimmed.startsWith("```")) {
                inCodeFence = !inCodeFence
                if (!inCodeFence && nl >= 0) {
                    lastSafeBoundary = nl + 1
                }
            } else if (!inCodeFence && trimmed.isEmpty() && nl >= 0) {
                lastSafeBoundary = nl + 1
            }
            lineStart = if (nl >= 0) nl + 1 else len
        }
        return if (lastSafeBoundary <= 0) "" to normalized
        else normalized.substring(0, lastSafeBoundary) to normalized.substring(lastSafeBoundary)
    }

    fun parseBlocks(raw: String): List<MdBlock> {
        val lines = raw.replace("\r\n", "\n").split("\n")
        val out = mutableListOf<MdBlock>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            if (trimmed.isEmpty()) {
                i++
                continue
            }
            if (trimmed.startsWith("```")) {
                val lang = trimmed.removePrefix("```").trim()
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    if (code.isNotEmpty()) code.append('\n')
                    code.append(lines[i])
                    i++
                }
                if (i < lines.size) i++
                out.add(MdBlock.CodeBlock(lang, code.toString()))
                continue
            }
            if (trimmed.startsWith("### ")) {
                out.add(MdBlock.Heading(3, trimmed.removePrefix("### ").trim()))
                i++; continue
            }
            if (trimmed.startsWith("## ")) {
                out.add(MdBlock.Heading(2, trimmed.removePrefix("## ").trim()))
                i++; continue
            }
            if (trimmed.startsWith("# ")) {
                out.add(MdBlock.Heading(1, trimmed.removePrefix("# ").trim()))
                i++; continue
            }
            if (trimmed.startsWith("> ") || trimmed == ">") {
                val quoteBuf = StringBuilder(trimmed.removePrefix(">").trim())
                i++
                while (i < lines.size) {
                    val nextTrim = lines[i].trim()
                    if (nextTrim.startsWith("> ") || nextTrim == ">") {
                        quoteBuf.append('\n').append(nextTrim.removePrefix(">").trim())
                        i++
                    } else {
                        break
                    }
                }
                out.add(MdBlock.Quote(quoteBuf.toString()))
                continue
            }
            val leadingSpaces = countLeadingSpaces(line)
            val indentLevel = (leadingSpaces / 2).coerceIn(0, 4)
            if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
                out.add(MdBlock.BulletItem("•", trimmed.drop(2).trim(), indentLevel))
                i++; continue
            }
            val numMatch = ORDERED_LIST_REGEX.find(trimmed)
            if (numMatch != null) {
                out.add(MdBlock.BulletItem(numMatch.groupValues[1], numMatch.groupValues[2], indentLevel))
                i++; continue
            }
            if (trimmed.startsWith("|") && i + 1 < lines.size && isTableSeparator(lines[i + 1].trim())) {
                val headers = splitTableRow(trimmed)
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].trim().startsWith("|")) {
                    rows.add(splitTableRow(lines[i].trim()))
                    i++
                }
                out.add(MdBlock.Table(headers, rows))
                continue
            }
            val para = StringBuilder(trimmed)
            i++
            while (i < lines.size) {
                val next = lines[i].trim()
                if (next.isEmpty() || next.startsWith("```") || next.startsWith("#") ||
                    next.startsWith("- ") || next.startsWith("* ") || next.startsWith("> ") ||
                    next.startsWith("|") || ORDERED_LIST_REGEX.containsMatchIn(next)
                ) break
                para.append(' ').append(next)
                i++
            }
            out.add(MdBlock.Paragraph(para.toString()))
        }
        return out
    }

    fun parseInlineTokens(text: String): List<InlineToken> {
        val tokens = mutableListOf<InlineToken>()
        var cursor = 0
        INLINE_REGEX.findAll(text).forEach { match ->
            if (match.range.first > cursor) {
                appendPlain(tokens, text.substring(cursor, match.range.first))
            }
            val raw = match.value
            when {
                raw.startsWith("`") -> tokens.add(InlineToken.Code(raw.drop(1).dropLast(1)))
                raw.startsWith("\\") && raw.length == 2 -> appendPlain(tokens, raw.substring(1))
                raw.startsWith("[") -> {
                    val splitIdx = raw.indexOf("](")
                    if (splitIdx > 1 && raw.endsWith(")")) {
                        val label = unescapeInline(raw.substring(1, splitIdx))
                        val url = raw.substring(splitIdx + 2, raw.length - 1)
                        tokens.add(InlineToken.Link(label, url))
                    } else {
                        appendPlain(tokens, raw)
                    }
                }
                raw.startsWith("**") -> tokens.add(InlineToken.Bold(unescapeInline(raw.drop(2).dropLast(2))))
                raw.startsWith("~~") -> tokens.add(InlineToken.Strike(unescapeInline(raw.drop(2).dropLast(2))))
                raw.startsWith("*") -> tokens.add(InlineToken.Italic(unescapeInline(raw.drop(1).dropLast(1))))
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            appendPlain(tokens, text.substring(cursor))
        }
        return tokens
    }

    private fun appendPlain(tokens: MutableList<InlineToken>, segment: String) {
        if (segment.isEmpty()) return
        val last = tokens.lastOrNull()
        if (last is InlineToken.Plain) {
            tokens[tokens.lastIndex] = InlineToken.Plain(last.text + segment)
        } else {
            tokens.add(InlineToken.Plain(segment))
        }
    }

    private fun unescapeInline(segment: String): String =
        ESCAPE_REGEX.replace(segment) { it.groupValues[1] }

    private fun countLeadingSpaces(line: String): Int {
        var count = 0
        for (ch in line) {
            when (ch) {
                ' ' -> count++
                '\t' -> count += 2
                else -> break
            }
        }
        return count
    }

    private fun isTableSeparator(line: String): Boolean =
        line.contains("---") && TABLE_SEP_REGEX.matches(line)

    private fun splitTableRow(row: String): List<String> =
        row.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }
}
