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
    data class Bold(val children: List<InlineToken>) : InlineToken {
        constructor(text: String) : this(listOf(Plain(text)))
        val text: String get() = children.joinToString("") { it.plainText() }
    }
    data class Italic(val children: List<InlineToken>) : InlineToken {
        constructor(text: String) : this(listOf(Plain(text)))
        val text: String get() = children.joinToString("") { it.plainText() }
    }
    data class Strike(val children: List<InlineToken>) : InlineToken {
        constructor(text: String) : this(listOf(Plain(text)))
        val text: String get() = children.joinToString("") { it.plainText() }
    }
    data class Code(val text: String) : InlineToken
    data class Link(val label: String, val url: String) : InlineToken
    data class Citation(val index: Int) : InlineToken

    fun plainText(): String = when (this) {
        is Plain -> text
        is Bold -> text
        is Italic -> text
        is Strike -> text
        is Code -> text
        is Link -> label
        is Citation -> "[$index]"
    }
}

object MarkdownParser {
    private val ORDERED_LIST_REGEX = Regex("^(\\d+\\.)\\s+(.*)$")
    private val TABLE_SEP_REGEX = Regex("^\\|?[\\s:|-]+\\|?$")
    private val ESCAPE_REGEX = Regex("""\\([*_`~\\\[\]])""")
    private val LINK_PREFIX_REGEX = Regex("""^\[([^\]\n]+)]\((https?://[^\s)]+)\)""")
    private val CITATION_PREFIX_REGEX = Regex("""^\[([1-9]\d?(?:\s*[-–]\s*[1-9]\d?)?(?:\s*,\s*[1-9]\d?(?:\s*[-–]\s*[1-9]\d?)?)*)](?!\()""")
    private const val MAX_INLINE_DEPTH = 4
    private const val ESCAPABLE_CHARS = "*_`~\\[]"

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
                if (!inCodeFence && nl >= 0) lastSafeBoundary = nl + 1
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
            if (trimmed.isEmpty()) { i++; continue }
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
            if (trimmed.startsWith("### ")) { out.add(MdBlock.Heading(3, trimmed.removePrefix("### ").trim())); i++; continue }
            if (trimmed.startsWith("## ")) { out.add(MdBlock.Heading(2, trimmed.removePrefix("## ").trim())); i++; continue }
            if (trimmed.startsWith("# ")) { out.add(MdBlock.Heading(1, trimmed.removePrefix("# ").trim())); i++; continue }
            if (trimmed.startsWith("> ") || trimmed == ">") {
                val quoteBuf = StringBuilder(trimmed.removePrefix(">").trim())
                i++
                while (i < lines.size) {
                    val nextTrim = lines[i].trim()
                    if (nextTrim.startsWith("> ") || nextTrim == ">") {
                        quoteBuf.append('\n').append(nextTrim.removePrefix(">").trim())
                        i++
                    } else break
                }
                out.add(MdBlock.Quote(quoteBuf.toString()))
                continue
            }
            val indentLevel = (countLeadingSpaces(line) / 2).coerceIn(0, 4)
            if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
                out.add(MdBlock.BulletItem("•", trimmed.drop(2).trim(), indentLevel)); i++; continue
            }
            val numMatch = ORDERED_LIST_REGEX.find(trimmed)
            if (numMatch != null) {
                out.add(MdBlock.BulletItem(numMatch.groupValues[1], numMatch.groupValues[2], indentLevel)); i++; continue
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

    fun parseInlineTokens(text: String, depth: Int = 0): List<InlineToken> {
        val tokens = mutableListOf<InlineToken>()
        var i = 0
        val len = text.length
        while (i < len) {
            val ch = text[i]
            if (ch == '\\' && i + 1 < len && text[i + 1] in ESCAPABLE_CHARS) {
                appendPlain(tokens, text[i + 1].toString())
                i += 2
                continue
            }
            if (ch == '`') {
                val close = findClosingMarker(text, i + 1, "`", allowEscape = false)
                if (close > i + 1) {
                    tokens.add(InlineToken.Code(text.substring(i + 1, close)))
                    i = close + 1
                    continue
                }
            }
            if (ch == '[') {
                val tail = text.substring(i)
                val linkMatch = LINK_PREFIX_REGEX.find(tail)
                if (linkMatch != null) {
                    val label = unescapeInline(linkMatch.groupValues[1])
                    val url = linkMatch.groupValues[2]
                    tokens.add(InlineToken.Link(label, url))
                    i += linkMatch.value.length
                    continue
                }
                val citMatch = CITATION_PREFIX_REGEX.find(tail)
                if (citMatch != null) {
                    expandCitationIndices(citMatch.groupValues[1]).forEach { idx ->
                        tokens.add(InlineToken.Citation(idx))
                    }
                    i += citMatch.value.length
                    continue
                }
            }
            if (depth < MAX_INLINE_DEPTH) {
                if (text.startsWith("**", i)) {
                    val close = findClosingMarker(text, i + 2, "**", allowEscape = true)
                    if (close > i + 2) {
                        val inner = parseInlineTokens(text.substring(i + 2, close), depth + 1)
                        tokens.add(InlineToken.Bold(inner))
                        i = close + 2
                        continue
                    }
                }
                if (text.startsWith("~~", i)) {
                    val close = findClosingMarker(text, i + 2, "~~", allowEscape = true)
                    if (close > i + 2) {
                        val inner = parseInlineTokens(text.substring(i + 2, close), depth + 1)
                        tokens.add(InlineToken.Strike(inner))
                        i = close + 2
                        continue
                    }
                }
                if (ch == '*' && !text.startsWith("**", i)) {
                    val close = findClosingSingleAsterisk(text, i + 1)
                    if (close > i + 1) {
                        val inner = parseInlineTokens(text.substring(i + 1, close), depth + 1)
                        tokens.add(InlineToken.Italic(inner))
                        i = close + 1
                        continue
                    }
                }
            }
            appendPlain(tokens, ch.toString())
            i++
        }
        return tokens
    }

    private fun findClosingMarker(text: String, start: Int, marker: String, allowEscape: Boolean): Int {
        var i = start
        val len = text.length
        while (i < len) {
            if (text[i] == '\n') return -1
            if (allowEscape && text[i] == '\\' && i + 1 < len) { i += 2; continue }
            if (text.startsWith(marker, i)) return i
            i++
        }
        return -1
    }

    private fun findClosingSingleAsterisk(text: String, start: Int): Int {
        var i = start
        val len = text.length
        while (i < len) {
            if (text[i] == '\n') return -1
            if (text[i] == '\\' && i + 1 < len) { i += 2; continue }
            if (text.startsWith("**", i)) {
                val innerBoldEnd = findClosingMarker(text, i + 2, "**", allowEscape = true)
                if (innerBoldEnd > i + 2) {
                    i = innerBoldEnd + 2
                    continue
                }
                return -1
            }
            if (text[i] == '*') return i
            i++
        }
        return -1
    }

    private fun appendPlain(tokens: MutableList<InlineToken>, segment: String) {
        if (segment.isEmpty()) return
        val last = tokens.lastOrNull()
        if (last is InlineToken.Plain) tokens[tokens.lastIndex] = InlineToken.Plain(last.text + segment)
        else tokens.add(InlineToken.Plain(segment))
    }

    private fun expandCitationIndices(raw: String): List<Int> {
        val out = mutableListOf<Int>()
        raw.split(",").forEach { part ->
            val bounds = part.trim().split(Regex("""\s*[-–]\s*"""))
            if (bounds.size == 2) {
                val start = bounds[0].toIntOrNull()
                val end = bounds[1].toIntOrNull()
                if (start != null && end != null && end >= start && (end - start) <= 10) {
                    for (n in start..end) out.add(n)
                }
            } else {
                part.trim().toIntOrNull()?.let { out.add(it) }
            }
        }
        return out
    }

    private fun unescapeInline(segment: String): String = ESCAPE_REGEX.replace(segment) { it.groupValues[1] }

    private fun countLeadingSpaces(line: String): Int {
        var count = 0
        for (ch in line) {
            when (ch) { ' ' -> count++; '\t' -> count += 2; else -> break }
        }
        return count
    }

    private fun isTableSeparator(line: String): Boolean = line.contains("---") && TABLE_SEP_REGEX.matches(line)
    private fun splitTableRow(row: String): List<String> {
        val inner = row.trim().removePrefix("|").removeSuffix("|")
        val cells = mutableListOf<String>()
        val buf = StringBuilder()
        var inCode = false
        var bracketDepth = 0
        var parenDepth = 0
        var i = 0
        while (i < inner.length) {
            val ch = inner[i]
            if (ch == '\\' && i + 1 < inner.length && inner[i + 1] == '|') {
                buf.append('|')
                i += 2
                continue
            }
            if (ch == '`') { inCode = !inCode; buf.append(ch); i++; continue }
            if (!inCode) {
                when (ch) {
                    '[' -> bracketDepth++
                    ']' -> if (bracketDepth > 0) bracketDepth--
                    '(' -> if (bracketDepth == 0) parenDepth++
                    ')' -> if (parenDepth > 0) parenDepth--
                    '|' -> if (bracketDepth == 0 && parenDepth == 0) {
                        cells.add(buf.toString().trim())
                        buf.clear()
                        i++
                        continue
                    }
                }
            }
            buf.append(ch)
            i++
        }
        cells.add(buf.toString().trim())
        return cells
    }
}
