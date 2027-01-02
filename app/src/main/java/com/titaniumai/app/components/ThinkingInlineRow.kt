package com.titaniumai.app.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.titaniumai.app.ai.trace.ProcessPhaseResolver
import com.titaniumai.app.ai.trace.TraceStep
import com.titaniumai.app.ai.trace.TraceStepCodec
import com.titaniumai.app.ai.trace.TraceStepStatus
import com.titaniumai.app.data.ProcessPhase
import com.titaniumai.app.ui.LocalTitaniumPalette

@Composable
fun ThinkingInlineRow(
    activePhase: ProcessPhase,
    thinking: String,
    searchTrace: String,
    thinkingSeconds: Int,
    searchSourceCount: Int,
    thinkingForcedByModel: Boolean = false,
    traceSteps: List<TraceStep> = emptyList(),
    modifier: Modifier = Modifier
) {
    val resolvedSteps = remember(traceSteps, searchTrace) {
        traceSteps.ifEmpty { TraceStepCodec.fromLegacyMarkdown(searchTrace) }
    }
    val hasTrace = resolvedSteps.isNotEmpty() || searchTrace.isNotBlank()
    val hasThinking = thinking.isNotBlank()
    val hasContent = hasThinking || hasTrace
    val inFlightCount = resolvedSteps.count { it.status == TraceStepStatus.RUNNING }
    val isLive = activePhase != ProcessPhase.IDLE
    if (!hasContent && !isLive) return

    val showChevron = ProcessPhaseResolver.showLiveChevron(
        activePhase = activePhase,
        inFlightToolCount = inFlightCount,
        hasAnyThinking = hasThinking,
        hasAnyTrace = hasTrace
    )
    val palette = LocalTitaniumPalette.current
    var expanded by rememberSaveable { mutableStateOf(false) }

    val forcedTag = if (thinkingForcedByModel) " (model varsayılanı)" else ""
    val label = when {
        activePhase == ProcessPhase.SEARCHING -> "Araştırılıyor..."
        activePhase == ProcessPhase.SYNTHESIZING -> "Yanıt hazırlanıyor..."
        activePhase == ProcessPhase.THINKING -> "Düşünüyor..."
        activePhase == ProcessPhase.RESPONDING -> "Yanıtlanıyor..."
        hasTrace && hasThinking -> {
            val sec = if (thinkingSeconds > 0) "$thinkingSeconds sn düşünüldü$forcedTag" else "düşünüldü$forcedTag"
            if (searchSourceCount > 0) "$searchSourceCount kaynak · $sec" else sec
        }
        hasTrace -> {
            if (searchSourceCount > 0) "$searchSourceCount kaynak araştırıldı"
            else resolvedSteps.lastOrNull()?.summary?.ifBlank { null } ?: "Araştırma tamamlandı"
        }
        else -> {
            if (thinkingSeconds > 0) "$thinkingSeconds sn düşünüldü$forcedTag" else "Düşünme süreci$forcedTag"
        }
    }

    val pulseAlpha = if (isLive) {
        val transition = rememberInfiniteTransition(label = "process_pulse")
        val value by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850),
                repeatMode = RepeatMode.Reverse
            ),
            label = "alpha"
        )
        value
    } else {
        1f
    }

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "chevron"
    )

    Column(modifier = modifier.fillMaxWidth()) {
        val rowModifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .heightIn(min = 48.dp)
            .then(
                if (showChevron && hasContent) {
                    Modifier
                        .semantics {
                            role = Role.Button
                            stateDescription = if (expanded) "Açık" else "Kapalı"
                        }
                        .clickable { expanded = !expanded }
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 2.dp, vertical = 4.dp)
            .alpha(pulseAlpha)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = rowModifier
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
            if (showChevron) {
                Spacer(modifier = Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = if (expanded) "Kapat" else "Aç",
                    tint = palette.onSurfaceVariant,
                    modifier = Modifier
                        .size(16.dp)
                        .rotate(chevronRotation)
                )
            }
        }

        AnimatedVisibility(
            visible = expanded && hasContent && showChevron,
            enter = expandVertically(tween(200)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
        ) {
            val barColor = palette.onSurfaceVariant.copy(alpha = 0.28f)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 10.dp)
                    .drawBehind {
                        drawLine(
                            color = barColor,
                            start = Offset(1.dp.toPx(), 0f),
                            end = Offset(1.dp.toPx(), size.height),
                            strokeWidth = 2.dp.toPx()
                        )
                    }
                    .padding(start = 14.dp)
            ) {
                if (resolvedSteps.isNotEmpty()) {
                    TraceStepRenderer(steps = resolvedSteps)
                } else if (searchTrace.isNotBlank()) {
                    MarkdownText(markdown = searchTrace.trim())
                }
                if (hasTrace && hasThinking) {
                    HorizontalDivider(
                        color = palette.outlineVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
                if (hasThinking) {
                    Text(
                        text = thinking.trim(),
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                        color = palette.onSurfaceVariant.copy(alpha = if (palette.isDark) 0.86f else 1f)
                    )
                }
            }
        }
    }
}
