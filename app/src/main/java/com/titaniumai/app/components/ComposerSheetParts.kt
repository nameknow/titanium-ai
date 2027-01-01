package com.titaniumai.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.ModelCategory
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder

internal fun formatContextWindow(tokens: Int): String = when {
    tokens >= 1_000_000 -> "${tokens / 1_000_000}M"
    tokens >= 1_000 -> "${tokens / 1_000}K"
    else -> "$tokens"
}

@Composable
internal fun AttachmentTile(
    label: String,
    icon: ImageVector,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val contentTint = if (enabled) palette.onBackground else palette.onSurfaceVariant.copy(alpha = 0.45f)
    val shape = RoundedCornerShape(16.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(palette.surfaceContainerHigh.copy(alpha = if (enabled) 1f else 0.55f))
            .titaniumCardBorder(palette, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 16.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = contentTint, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = contentTint)
    }
}

@Composable
internal fun ToggleControlRow(
    label: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 8.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = palette.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Text(text = label, style = MaterialTheme.typography.bodyLarge, color = palette.onBackground, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onPrimaryAction,
                checkedTrackColor = palette.primaryAction,
                uncheckedThumbColor = palette.onSurfaceVariant,
                uncheckedTrackColor = palette.surfaceContainerHigh,
                uncheckedBorderColor = palette.outlineVariant
            )
        )
    }
}

private enum class PickerCategoryFilter(val label: String) {
    ALL("Tümü"),
    CHAT("Sohbet"),
    IMAGE("Görsel")
}

@Composable
fun ModelPickerInsideSheet(
    models: List<ModelSpec>,
    activeModelKey: String,
    onBack: () -> Unit,
    onSelect: (ModelSpec) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    var searchQuery by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableStateOf(PickerCategoryFilter.ALL) }
    val filtered = remember(models, searchQuery, categoryFilter) {
        val byCat = when (categoryFilter) {
            PickerCategoryFilter.ALL -> models
            PickerCategoryFilter.CHAT -> models.filter { it.category == ModelCategory.CHAT }
            PickerCategoryFilter.IMAGE -> models.filter { it.category == ModelCategory.IMAGE_GEN }
        }
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) byCat
        else byCat.filter {
            it.displayName.lowercase().contains(q) ||
                it.id.lowercase().contains(q) ||
                it.provider.displayName.lowercase().contains(q)
        }
    }

    val tabs = remember(models) {
        listOf(
            EditorialTabItem(PickerCategoryFilter.ALL, PickerCategoryFilter.ALL.label, models.size),
            EditorialTabItem(PickerCategoryFilter.CHAT, PickerCategoryFilter.CHAT.label, models.count { it.category == ModelCategory.CHAT }),
            EditorialTabItem(PickerCategoryFilter.IMAGE, PickerCategoryFilter.IMAGE.label, models.count { it.category == ModelCategory.IMAGE_GEN })
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Geri", tint = palette.onBackground)
            }
            Text("Model Seç", style = MaterialTheme.typography.titleMedium, color = palette.onBackground)
        }
        TitaniumEditorialTabs(
            items = tabs,
            selected = categoryFilter,
            onSelect = { categoryFilter = it },
            scrollable = true
        )
        TitaniumTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = "Model ara",
            placeholder = "Ad, kimlik veya sağlayıcı...",
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (filtered.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = "Eşleşen model bulunamadı.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                    )
                }
            }
            items(filtered, key = { it.uniqueKey }) { model ->
                val selected = model.uniqueKey == activeModelKey
                val capabilities = buildList {
                    if (model.category == ModelCategory.IMAGE_GEN) add("Görsel Üretim")
                    else {
                        add(formatContextWindow(model.contextWindow))
                        if (model.supportsVision) add("Vision")
                        if (model.supportsReasoning) add("Akıl Yürütme")
                    }
                }.joinToString(" · ")
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) palette.surfaceContainerHigh else palette.surfaceContainer)
                        .clickable { onSelect(model) }
                        .padding(horizontal = 12.dp, vertical = 11.dp)
                ) {
                    BrandIcon(brand = resolveModelBrand(model), size = 18.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = model.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                color = palette.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (model.badge.isNotBlank()) {
                                Text(model.badge, style = MaterialTheme.typography.labelMedium, color = palette.accent)
                            }
                        }
                        Text(
                            text = "${model.provider.displayName} · $capabilities",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (selected) {
                        Icon(Icons.Rounded.Check, contentDescription = "Seçili", tint = palette.accent, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
