package com.titaniumai.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.titaniumai.app.ai.trace.TraceSource
import com.titaniumai.app.ui.TitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder
import kotlinx.coroutines.delay

@Composable
internal fun CodeBlockView(language: String, code: String, palette: TitaniumPalette) {
    val clipboard = LocalClipboardManager.current
    val feedback = LocalTitaniumFeedback.current
    var copied by remember(code) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500L)
            copied = false
        }
    }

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
                onClick = {
                    clipboard.setText(AnnotatedString(code))
                    copied = true
                    feedback.showInfo("Panoya kopyalandı", haptic = true)
                },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = if (copied) Icons.Rounded.Check else Icons.Outlined.ContentCopy,
                    contentDescription = if (copied) "Kopyalandı" else "Kodu kopyala",
                    tint = if (copied) palette.onBackground else palette.onSurfaceVariant,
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
internal fun TableView(
    headers: List<String>,
    rows: List<List<String>>,
    palette: TitaniumPalette,
    uriHandler: UriHandler,
    onLinkError: () -> Unit,
    citations: List<TraceSource> = emptyList()
) {
    val shape = RoundedCornerShape(12.dp)
    if (headers.size <= 3) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(palette.surfaceContainer)
                .titaniumCardBorder(palette, shape)
                .padding(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                headers.forEachIndexed { idx, cell ->
                    Text(
                        text = buildInlineAnnotated(cell, palette, uriHandler, onLinkError, citations),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.onBackground,
                        softWrap = true,
                        modifier = Modifier.weight(if (idx == 0) 1f else 1.1f)
                    )
                }
            }
            HorizontalDivider(color = palette.outlineVariant, modifier = Modifier.padding(vertical = 7.dp))
            rows.forEachIndexed { rowIdx, row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    headers.indices.forEach { idx ->
                        Text(
                            text = buildInlineAnnotated(row.getOrNull(idx).orEmpty(), palette, uriHandler, onLinkError, citations),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.onBackground,
                            softWrap = true,
                            modifier = Modifier.weight(if (idx == 0) 1f else 1.1f)
                        )
                    }
                }
                if (rowIdx < rows.lastIndex) {
                    HorizontalDivider(color = palette.outlineVariant.copy(alpha = 0.55f), modifier = Modifier.padding(vertical = 2.dp))
                }
            }
        }
        return
    }

    val colWidths = remember(headers, rows) { computeColumnWidths(headers, rows) }
    val totalWidth = remember(colWidths) {
        colWidths.fold(0.dp) { acc, w -> acc + w } + (14.dp * (colWidths.size - 1).coerceAtLeast(0))
    }
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.surfaceContainer)
            .titaniumCardBorder(palette, shape)
            .padding(12.dp)
    ) {
        if (scrollState.canScrollForward) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
            ) {
                Text("Kaydır", style = MaterialTheme.typography.labelSmall, color = palette.onSurfaceVariant)
                Spacer(modifier = Modifier.width(3.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                    contentDescription = null,
                    tint = palette.onSurfaceVariant,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                headers.forEachIndexed { idx, cell ->
                    Text(
                        text = buildInlineAnnotated(cell, palette, uriHandler, onLinkError, citations),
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
                    .padding(vertical = 7.dp)
            )
            rows.forEachIndexed { rowIdx, row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    headers.indices.forEach { idx ->
                        Text(
                            text = buildInlineAnnotated(row.getOrNull(idx).orEmpty(), palette, uriHandler, onLinkError, citations),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.onBackground,
                            modifier = Modifier.width(colWidths.getOrElse(idx) { 120.dp })
                        )
                    }
                }
                if (rowIdx < rows.lastIndex) {
                    HorizontalDivider(
                        color = palette.outlineVariant.copy(alpha = 0.55f),
                        modifier = Modifier
                            .width(totalWidth.coerceAtLeast(180.dp))
                            .padding(vertical = 2.dp)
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
        (longest * 8 + 24).coerceIn(84, 220).dp
    }
