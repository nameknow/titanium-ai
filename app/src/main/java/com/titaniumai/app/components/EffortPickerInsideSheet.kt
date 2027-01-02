package com.titaniumai.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.titaniumai.app.ai.capabilities.ReasoningCapabilities
import com.titaniumai.app.ai.capabilities.ReasoningMode
import com.titaniumai.app.data.ReasoningEffort
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder

private fun effortSubtitle(effort: ReasoningEffort, disabledMandatory: Boolean): String = when {
    disabledMandatory -> "Bu model akıl yürütmeyi zorunlu tutar."
    effort == ReasoningEffort.OFF -> "Akıl yürütme kapalı; en hızlı ve doğrudan yanıtlar."
    effort == ReasoningEffort.LOW -> "Hafif analiz; kısa sorular ve hızlı özetler için."
    effort == ReasoningEffort.MEDIUM -> "Hız ve derinlik arasında ideal günlük denge."
    else -> "Karmaşık kodlama, matematik ve derin analiz için."
}

@Composable
internal fun EffortPickerInsideSheet(
    capabilities: ReasoningCapabilities,
    selectedEffort: ReasoningEffort,
    onBack: () -> Unit,
    onSelect: (ReasoningEffort) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val effectiveSelected = capabilities.resolveEffectiveEffort(selectedEffort)
    val isMandatory = capabilities.mode == ReasoningMode.MANDATORY

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 20.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Geri",
                    tint = palette.onBackground
                )
            }
            Text(
                text = "Çaba",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = palette.onBackground
            )
        }

        Text(
            text = "Modelin yanıt vermeden önce ne kadar derin akıl yürüteceğini belirleyin.",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            ReasoningEffort.entries.forEach { effort ->
                val disabled = isMandatory && effort == ReasoningEffort.OFF
                val isSelected = effectiveSelected == effort && !disabled
                val shape = RoundedCornerShape(16.dp)
                val bgColor = when {
                    disabled -> palette.surfaceContainerHigh.copy(alpha = 0.45f)
                    isSelected -> palette.surfaceContainerHigh
                    else -> palette.surfaceContainerHigh.copy(alpha = 0.72f)
                }
                val borderMod = if (isSelected) {
                    Modifier.border(1.5.dp, palette.accent, shape)
                } else {
                    Modifier.titaniumCardBorder(palette, shape)
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .clip(shape)
                        .background(bgColor)
                        .then(borderMod)
                        .semantics { selected = isSelected }
                        .clickable(enabled = !disabled, role = Role.RadioButton) { onSelect(effort) }
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = effort.label,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (disabled) palette.onSurfaceVariant else palette.onBackground
                            )
                            if (effort == ReasoningEffort.MEDIUM) {
                                RecommendedPillBadge()
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = effortSubtitle(effort, disabled),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    if (isSelected) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(palette.accent)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Seçili",
                                tint = palette.onPrimaryAction,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RecommendedPillBadge(modifier: Modifier = Modifier) {
    val palette = LocalTitaniumPalette.current
    val pillBg = if (palette.isDark) palette.outlineVariant else palette.background
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(pillBg)
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Text(
            text = "Önerilen",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = palette.onSurfaceVariant
        )
    }
}
