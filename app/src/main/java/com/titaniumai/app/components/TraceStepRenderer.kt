package com.titaniumai.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.ai.trace.TraceSource
import com.titaniumai.app.ai.trace.TraceStep
import com.titaniumai.app.ai.trace.TraceStepStatus
import com.titaniumai.app.ai.trace.TraceStepType
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder

@Composable
fun TraceStepRenderer(
    steps: List<TraceStep>,
    modifier: Modifier = Modifier
) {
    if (steps.isEmpty()) return
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        steps.forEach { step ->
            TraceStepRow(step = step)
        }
    }
}

@Composable
private fun TraceStepRow(step: TraceStep) {
    val palette = LocalTitaniumPalette.current
    val uriHandler = LocalUriHandler.current
    val feedback = LocalTitaniumFeedback.current
    var showAll by remember(step.id) { mutableStateOf(false) }

    val textColor = if (step.status == TraceStepStatus.FAILED) palette.errorText else palette.onSurfaceVariant
    val label = step.summary.ifBlank { step.title }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
        ) {
            if (step.status == TraceStepStatus.RUNNING) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.5.dp,
                    color = palette.onSurfaceVariant
                )
            } else {
                val icon = when {
                    step.status == TraceStepStatus.FAILED -> Icons.Outlined.ErrorOutline
                    step.type == TraceStepType.WEB_SEARCH -> Icons.Outlined.Search
                    step.type == TraceStepType.GITHUB -> Icons.Outlined.Code
                    step.type == TraceStepType.MCP -> Icons.Outlined.Extension
                    step.type == TraceStepType.CAPABILITY -> Icons.Outlined.AutoAwesome
                    else -> Icons.Outlined.Build
                }
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (step.sources.isNotEmpty()) {
            val visibleSources = if (showAll || step.sources.size <= MAX_DEFAULT_CHIPS) {
                step.sources
            } else {
                step.sources.take(MAX_DEFAULT_CHIPS)
            }
            val hiddenCount = (step.sources.size - visibleSources.size).coerceAtLeast(0)

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(visibleSources, key = { "${step.id}_${it.url}_${it.title}" }) { source ->
                    SourceChip(
                        source = source,
                        onClick = {
                            runCatching { uriHandler.openUri(source.url) }
                                .onFailure { feedback.showError("Bağlantı açılamadı") }
                        }
                    )
                }
                if (hiddenCount > 0) {
                    item(key = "${step.id}_more") {
                        MoreSourcesChip(
                            count = hiddenCount,
                            onClick = { showAll = true }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceChip(
    source: TraceSource,
    onClick: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val shape = RoundedCornerShape(999.dp)
    val chipText = source.domain.ifBlank { source.title }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .semantics {
                role = Role.Button
                contentDescription = "Kaynağı aç: ${source.title}"
            }
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(shape)
                .background(palette.surfaceContainerHigh)
                .titaniumCardBorder(palette, shape)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Public,
                contentDescription = null,
                tint = palette.onSurfaceVariant,
                modifier = Modifier.size(12.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = chipText,
                style = MaterialTheme.typography.labelSmall,
                color = palette.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 160.dp)
            )
        }
    }
}

@Composable
private fun MoreSourcesChip(
    count: Int,
    onClick: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val shape = RoundedCornerShape(999.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .semantics {
                role = Role.Button
                contentDescription = "$count ek kaynağı göster"
            }
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .clip(shape)
                .background(palette.surfaceContainer)
                .titaniumCardBorder(palette, shape)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(
                text = "+$count",
                style = MaterialTheme.typography.labelSmall,
                color = palette.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

private const val MAX_DEFAULT_CHIPS = 4
