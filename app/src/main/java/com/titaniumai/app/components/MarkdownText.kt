package com.titaniumai.app.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.titaniumai.app.ai.trace.TraceSource
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.TitaniumPalette

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    citations: List<TraceSource> = emptyList()
) {
    val palette = LocalTitaniumPalette.current
    val uriHandler = LocalUriHandler.current
    val feedback = LocalTitaniumFeedback.current
    val onLinkError: () -> Unit = { feedback.showError("Bağlantı açılamadı") }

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
                            text = buildInlineAnnotated(block.text, palette, uriHandler, onLinkError, citations),
                            style = style,
                            color = palette.onBackground,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    is MdBlock.Paragraph -> {
                        Text(
                            text = buildInlineAnnotated(block.text, palette, uriHandler, onLinkError, citations),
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
                                modifier = Modifier
                                    .widthIn(min = 24.dp)
                                    .padding(end = 6.dp)
                            )
                            Text(
                                text = buildInlineAnnotated(block.text, palette, uriHandler, onLinkError, citations),
                                style = MaterialTheme.typography.bodyLarge,
                                color = palette.onBackground,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is MdBlock.Quote -> {
                        val barColor = palette.onSurfaceVariant.copy(alpha = 0.4f)
                        Text(
                            text = buildInlineAnnotated(block.text, palette, uriHandler, onLinkError, citations),
                            style = MaterialTheme.typography.bodyLarge.copy(fontStyle = FontStyle.Italic),
                            color = palette.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                                .drawBehind {
                                    drawLine(
                                        color = barColor,
                                        start = Offset(1.dp.toPx(), 0f),
                                        end = Offset(1.dp.toPx(), size.height),
                                        strokeWidth = 2.dp.toPx()
                                    )
                                }
                                .padding(start = 14.dp)
                        )
                    }

                    is MdBlock.CodeBlock -> CodeBlockView(block.language, block.code, palette)

                    is MdBlock.Table -> TableView(block.headers, block.rows, palette, uriHandler, onLinkError, citations)
                }
            }
        }
    }
}

internal fun buildInlineAnnotated(
    text: String,
    palette: TitaniumPalette,
    uriHandler: UriHandler,
    onLinkError: () -> Unit,
    citations: List<TraceSource> = emptyList()
): AnnotatedString {
    val linkColor = if (palette.isDark) Color(0xFF8AB4F8) else Color(0xFF1A56DB)
    val tokens = MarkdownParser.parseInlineTokens(text)
    return buildAnnotatedString {
        appendInlineTokens(tokens, palette, linkColor, uriHandler, onLinkError, citations)
    }
}

private fun AnnotatedString.Builder.appendInlineTokens(
    tokens: List<InlineToken>,
    palette: TitaniumPalette,
    linkColor: Color,
    uriHandler: UriHandler,
    onLinkError: () -> Unit,
    citations: List<TraceSource>
) {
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
                appendInlineTokens(token.children, palette, linkColor, uriHandler, onLinkError, citations)
                pop()
            }
            is InlineToken.Strike -> {
                pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                appendInlineTokens(token.children, palette, linkColor, uriHandler, onLinkError, citations)
                pop()
            }
            is InlineToken.Italic -> {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                appendInlineTokens(token.children, palette, linkColor, uriHandler, onLinkError, citations)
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
                        try {
                            uriHandler.openUri(token.url)
                        } catch (_: Throwable) {
                            onLinkError()
                        }
                    }
                )
                withLink(annotation) { append(token.label) }
            }
            is InlineToken.Citation -> {
                val target = (citations.firstOrNull { it.citationIndex == token.index } ?: citations.getOrNull(token.index - 1))
                    ?.takeIf { it.url.startsWith("http://", ignoreCase = true) || it.url.startsWith("https://", ignoreCase = true) }
                if (target != null) {
                    val badgeStyle = SpanStyle(
                        color = linkColor,
                        background = linkColor.copy(alpha = if (palette.isDark) 0.18f else 0.12f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontStyle = FontStyle.Normal
                    )
                    val annotation = LinkAnnotation.Url(
                        url = target.url,
                        styles = TextLinkStyles(style = badgeStyle),
                        linkInteractionListener = {
                            try {
                                uriHandler.openUri(target.url)
                            } catch (_: Throwable) {
                                onLinkError()
                            }
                        }
                    )
                    withLink(annotation) { append(" [${token.index}] ") }
                } else {
                    pushStyle(SpanStyle(color = palette.onSurfaceVariant, fontSize = 12.sp, fontStyle = FontStyle.Normal))
                    append("[${token.index}]")
                    pop()
                }
            }
        }
    }
}
