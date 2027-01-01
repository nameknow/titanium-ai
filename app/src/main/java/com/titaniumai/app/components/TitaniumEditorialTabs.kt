package com.titaniumai.app.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.ui.LocalTitaniumPalette

data class EditorialTabItem<T>(
    val value: T,
    val label: String,
    val count: Int? = null
)

@Composable
fun <T> TitaniumEditorialTabs(
    items: List<EditorialTabItem<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = false
) {
    val palette = LocalTitaniumPalette.current
    val baseModifier = modifier
        .fillMaxWidth()
        .drawBehind {
            val stroke = 1.dp.toPx()
            drawLine(
                color = palette.outlineVariant,
                start = Offset(0f, size.height - stroke / 2f),
                end = Offset(size.width, size.height - stroke / 2f),
                strokeWidth = stroke
            )
        }
        .let { if (scrollable) it.horizontalScroll(rememberScrollState()) else it }

    Row(
        horizontalArrangement = if (scrollable) Arrangement.spacedBy(20.dp) else Arrangement.spacedBy(8.dp),
        modifier = baseModifier.padding(horizontal = 16.dp)
    ) {
        items.forEach { item ->
            val isSelected = item.value == selected
            val displayText = if (item.count != null && item.count > 0) {
                "${item.label} (${item.count})"
            } else {
                item.label
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .let { if (scrollable) it else it.weight(1f) }
                    .heightIn(min = 48.dp)
                    .selectable(
                        selected = isSelected,
                        role = Role.Tab,
                        onClick = { onSelect(item.value) }
                    )
                    .drawBehind {
                        if (isSelected) {
                            val indicatorHeight = 2.5.dp.toPx()
                            drawLine(
                                color = palette.accent,
                                start = Offset(0f, size.height - indicatorHeight / 2f),
                                end = Offset(size.width, size.height - indicatorHeight / 2f),
                                strokeWidth = indicatorHeight
                            )
                        }
                    }
                    .padding(horizontal = 6.dp, vertical = 12.dp)
            ) {
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    color = if (isSelected) palette.onBackground else palette.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
