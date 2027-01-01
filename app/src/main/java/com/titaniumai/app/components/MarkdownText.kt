package com.titaniumai.app.components

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.TitaniumPalette

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier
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
                            text = buildInlineAnnotated(block.text, palette, uriHandler, onLinkError),
                            style = style,
                            color = palette.onBackground,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    is MdBlock.Paragraph -> {
                        Text(
                            text = buildInlineAnnotated(block.text, palette, uriHandler, onLinkError),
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
                                text = buildInlineAnnotated(block.text, palette, uriHandler, onLinkError),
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
                                text = buildInlineAnnotated(block.text, palette, uriHandler, onLinkError),
                                style = MaterialTheme.typography.bodyLarge.copy(fontStyle = FontStyle.Italic),
                                color = palette.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is MdBlock.CodeBlock -> CodeBlockView(block.language, block.code, palette)

                    is MdBlock.Table -> TableView(block.headers, block.rows, palette, uriHandler, onLinkError)
                }
            }
        }
    }
}

internal fun buildInlineAnnotated(
    text: String,
    palette: TitaniumPalette,
    uriHandler: UriHandler,
    onLinkError: () -> Unit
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
                            try {
                                uriHandler.openUri(token.url)
                            } catch (_: Throwable) {
                                onLinkError()
                            }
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
