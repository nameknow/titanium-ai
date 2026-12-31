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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.TitaniumPalette

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalTitaniumPalette.current
    val uriHandler = LocalUriHandler.current
    val (stablePrefix, activeTail) = remember(markdown) { MarkdownParser.splitStablePrefix(markdown) }
    val stableBlocks = remember(stablePrefix) {
        if (stablePrefix.isEmpty()) emptyList() else MarkdownParser.parseBlocks(stablePrefix)
    }
    val tailBlocks = remember(activeTail) {
        if (activeTail.isEmpty()) emptyList() else MarkdownParser.parseBlocks(activeTail)
    }
    val blocks = remember(stableBlocks, tailBlocks) { stableBlocks + tailBlocks }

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
                            text = buildInlineAnnotated(block.text, palette, uriHandler),
                            style = style,
                            color = palette.onBackground,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    is MdBlock.Paragraph -> {
                        Text(
                            text = buildInlineAnnotated(block.text, palette, uriHandler),
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.onBackground
                        )
                    }

                    is MdBlock.BulletItem -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (block.indentLevel * 16).dp)
                        ) {
                            Text(
                                text = block.marker,
                                style = MaterialTheme.typography.bodyLarge,
                                color = palette.onSurfaceVariant,
                                modifier = Modifier.width(24.dp)
                            )
                            Text(
                                text = buildInlineAnnotated(block.text, palette, uriHandler),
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
                                text = buildInlineAnnotated(block.text, palette, uriHandler),
                                style = MaterialTheme.typography.bodyLarge.copy(fontStyle = FontStyle.Italic),
                                color = palette.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is MdBlock.CodeBlock -> CodeBlockView(block.language, block.code, palette)

                    is MdBlock.Table -> TableView(block.headers, block.rows, palette, uriHandler)
                }
            }
        }
    }
}

@Composable
private fun CodeBlockView(language: String, code: String, palette: TitaniumPalette) {
    val clipboard = LocalClipboardManager.current
    val highlighted = remember(code, language, palette.isDark) {
        CodeHighlighter.highlight(code, language, palette.isDark)
    }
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
                .padding(start = 14.dp, end = 2.dp)
        ) {
            Text(
                text = language.ifBlank { "kod" },
                style = MaterialTheme.typography.labelMedium,
                color = palette.onSurfaceVariant
            )
            IconButton(
                onClick = { clipboard.setText(AnnotatedString(code)) },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = "Kodu kopyala",
                    tint = palette.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Text(
            text = highlighted,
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
private fun TableView(
    headers: List<String>,
    rows: List<List<String>>,
    palette: TitaniumPalette,
    uriHandler: UriHandler
) {
    val colWidths = remember(headers, rows) { computeColumnWidths(headers, rows) }
    val totalWidth = remember(colWidths) {
        colWidths.fold(0.dp) { acc, w -> acc + w } + (16.dp * (colWidths.size - 1).coerceAtLeast(0))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 4.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            headers.forEachIndexed { idx, cell ->
                Text(
                    text = buildInlineAnnotated(cell, palette, uriHandler),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.onBackground,
                    modifier = Modifier.width(colWidths.getOrElse(idx) { 120.dp })
                )
            }
        }
        HorizontalDivider(
            color = palette.outlineVariant,
            modifier = Modifier
                .width(totalWidth.coerceAtLeast(180.dp))
                .padding(vertical = 6.dp)
        )
        rows.forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                headers.indices.forEach { idx ->
                    Text(
                        text = buildInlineAnnotated(row.getOrNull(idx).orEmpty(), palette, uriHandler),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onBackground,
                        modifier = Modifier.width(colWidths.getOrElse(idx) { 120.dp })
                    )
                }
            }
        }
    }
}

private fun computeColumnWidths(headers: List<String>, rows: List<List<String>>): List<Dp> =
    headers.indices.map { idx ->
        val headerLen = headers[idx].length
        val maxCellLen = rows.maxOfOrNull { it.getOrNull(idx)?.length ?: 0 } ?: 0
        val longest = maxOf(headerLen, maxCellLen)
        (longest * 8 + 24).coerceIn(84, 240).dp
    }

private fun buildInlineAnnotated(
    text: String,
    palette: TitaniumPalette,
    uriHandler: UriHandler
): AnnotatedString {
    val linkColor = if (palette.isDark) Color(0xFF8AB4F8) else Color(0xFF1A56DB)
    val tokens = MarkdownParser.parseInlineTokens(text)
    return buildAnnotatedString {
        tokens.forEach { token ->
            when (token) {
                is InlineToken.Plain -> append(token.text)
                is InlineToken.Code -> {
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = palette.codeSurface,
                            fontSize = 14.sp
                        )
                    )
                    append(" ${token.text} ")
                    pop()
                }
                is InlineToken.Bold -> {
                    pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold))
                    append(token.text)
                    pop()
                }
                is InlineToken.Strike -> {
                    pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                    append(token.text)
                    pop()
                }
                is InlineToken.Italic -> {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(token.text)
                    pop()
                }
                is InlineToken.Link -> {
                    val annotation = LinkAnnotation.Url(
                        url = token.url,
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = linkColor,
                                textDecoration = TextDecoration.Underline
                            )
                        ),
                        linkInteractionListener = {
                            try { uriHandler.openUri(token.url) } catch (_: Throwable) {}
                        }
                    )
                    withLink(annotation) {
                        append(token.label)
                    }
                }
            }
        }
    }
}
