package com.titaniumai.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.TitaniumPalette

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class CodeBlock(val language: String, val code: String) : MdBlock
    data class BulletItem(val marker: String, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
}

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalTitaniumPalette.current
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }

    SelectionContainer(modifier = modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            blocks.forEach { block ->
                when (block) {
                    is MdBlock.Heading -> {
                        val style = when (block.level) {
                            1 -> MaterialTheme.typography.headlineSmall
                            2 -> MaterialTheme.typography.titleLarge
                            else -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            text = parseInline(block.text, palette),
                            style = style,
                            color = palette.onBackground,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    is MdBlock.Paragraph -> {
                        Text(
                            text = parseInline(block.text, palette),
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.onBackground
                        )
                    }

                    is MdBlock.BulletItem -> {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = block.marker,
                                style = MaterialTheme.typography.bodyLarge,
                                color = palette.onSurfaceVariant,
                                modifier = Modifier.width(22.dp)
                            )
                            Text(
                                text = parseInline(block.text, palette),
                                style = MaterialTheme.typography.bodyLarge,
                                color = palette.onBackground,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is MdBlock.Quote -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                                .padding(vertical = 2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .fillMaxHeight()
                                    .background(palette.onSurfaceVariant.copy(alpha = 0.4f))
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = parseInline(block.text, palette),
                                style = MaterialTheme.typography.bodyLarge.copy(fontStyle = FontStyle.Italic),
                                color = palette.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is MdBlock.CodeBlock -> CodeBlockView(block.language, block.code, palette)

                    is MdBlock.Table -> TableView(block.headers, block.rows, palette)
                }
            }
        }
    }
}

@Composable
private fun CodeBlockView(language: String, code: String, palette: TitaniumPalette) {
    val clipboard = LocalClipboardManager.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.codeSurface)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 2.dp)
        ) {
            Text(
                text = language.ifBlank { "kod" },
                style = MaterialTheme.typography.labelMedium,
                color = palette.onSurfaceVariant
            )
            IconButton(
                onClick = { clipboard.setText(AnnotatedString(code)) },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = "Kodu kopyala",
                    tint = palette.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Text(
            text = code,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 19.sp
            ),
            color = palette.onBackground,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
        )
    }
}

@Composable
private fun TableView(headers: List<String>, rows: List<List<String>>, palette: TitaniumPalette) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 4.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            headers.forEach { cell ->
                Text(
                    text = parseInline(cell, palette),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.onBackground,
                    modifier = Modifier.width(124.dp)
                )
            }
        }
        HorizontalDivider(
            color = palette.outlineVariant,
            modifier = Modifier.padding(vertical = 6.dp)
        )
        rows.forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                headers.indices.forEach { idx ->
                    Text(
                        text = parseInline(row.getOrNull(idx).orEmpty(), palette),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onBackground,
                        modifier = Modifier.width(124.dp)
                    )
                }
            }
        }
    }
}

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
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
        if (trimmed.startsWith("> ")) {
            out.add(MdBlock.Quote(trimmed.removePrefix("> ").trim()))
            i++; continue
        }
        if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
            out.add(MdBlock.BulletItem("•", trimmed.drop(2).trim()))
            i++; continue
        }
        val numMatch = Regex("^(\\d+\\.)\\s+(.*)$").find(trimmed)
        if (numMatch != null) {
            out.add(MdBlock.BulletItem(numMatch.groupValues[1], numMatch.groupValues[2]))
            i++; continue
        }
        if (trimmed.startsWith("|") && i + 1 < lines.size && lines[i + 1].trim().contains("---")) {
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
                next.startsWith("|") || Regex("^\\d+\\.\\s+").containsMatchIn(next)
            ) break
            para.append(' ').append(next)
            i++
        }
        out.add(MdBlock.Paragraph(para.toString()))
    }
    return out
}

private fun splitTableRow(row: String): List<String> =
    row.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }

private fun parseInline(text: String, palette: TitaniumPalette): AnnotatedString = buildAnnotatedString {
    val tokenRegex = Regex("(`[^`]+`|\\*\\*[^*]+\\*\\*|~~[^~]+~~|\\*[^*]+\\*)")
    var cursor = 0
    tokenRegex.findAll(text).forEach { match ->
        if (match.range.first > cursor) {
            append(text.substring(cursor, match.range.first))
        }
        val token = match.value
        when {
            token.startsWith("`") -> {
                pushStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = palette.codeSurface,
                        fontSize = 14.sp
                    )
                )
                append(" ${token.drop(1).dropLast(1)} ")
                pop()
            }
            token.startsWith("**") -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold))
                append(token.drop(2).dropLast(2))
                pop()
            }
            token.startsWith("~~") -> {
                pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                append(token.drop(2).dropLast(2))
                pop()
            }
            token.startsWith("*") -> {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                append(token.drop(1).dropLast(1))
                pop()
            }
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) append(text.substring(cursor))
}
