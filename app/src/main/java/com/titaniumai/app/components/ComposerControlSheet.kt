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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.AppSettings
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ReasoningEffort
import com.titaniumai.app.ui.LocalTitaniumPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComposerControlSheet(
    settings: AppSettings,
    models: List<ModelSpec>,
    initialPickingModel: Boolean = false,
    onDismiss: () -> Unit,
    onPickImage: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickFile: () -> Unit,
    onVisionUnsupported: (String) -> Unit,
    onSelectModel: (ModelSpec) -> Unit,
    onSelectEffort: (ReasoningEffort) -> Unit,
    onToggleWebSearch: (Boolean) -> Unit,
    onToggleMcpSkills: (Boolean) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pickingModel by remember(initialPickingModel) { mutableStateOf(initialPickingModel) }

    val activeModel = remember(models, settings.activeModelId) {
        com.titaniumai.app.data.DefaultCatalog.resolveModel(models, settings.activeModelId)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surfaceContainer,
        contentColor = palette.onBackground,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        if (pickingModel) {
            ModelPickerInsideSheet(
                models = models,
                activeModelKey = activeModel.uniqueKey,
                onBack = {
                    if (initialPickingModel) onDismiss() else pickingModel = false
                },
                onSelect = {
                    onSelectModel(it)
                    if (initialPickingModel) onDismiss() else pickingModel = false
                }
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AttachmentTile(
                        label = "Görsel",
                        icon = Icons.Outlined.Image,
                        enabledVisual = activeModel.supportsVision,
                        modifier = Modifier.weight(1f)
                    ) {
                        onDismiss()
                        if (activeModel.supportsVision) {
                            onPickImage()
                        } else {
                            onVisionUnsupported("${activeModel.displayName} görsel desteklemiyor. Vision destekli bir model seçin.")
                        }
                    }
                    AttachmentTile(
                        label = "Kamera",
                        icon = Icons.Outlined.PhotoCamera,
                        enabledVisual = activeModel.supportsVision,
                        modifier = Modifier.weight(1f)
                    ) {
                        onDismiss()
                        if (activeModel.supportsVision) {
                            onTakePhoto()
                        } else {
                            onVisionUnsupported("${activeModel.displayName} görsel desteklemiyor. Vision destekli bir model seçin.")
                        }
                    }
                    AttachmentTile(
                        label = "Dosya",
                        icon = Icons.Outlined.Description,
                        enabledVisual = true,
                        modifier = Modifier.weight(1f)
                    ) {
                        onDismiss()
                        onPickFile()
                    }
                }

                if (!activeModel.supportsVision) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "${activeModel.displayName} yalnızca metin destekler (görsel kapalı).",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = palette.outlineVariant)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { pickingModel = true }
                        .padding(vertical = 14.dp)
                ) {
                    Icon(Icons.Outlined.Memory, null, tint = palette.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("Model", style = MaterialTheme.typography.bodyLarge, color = palette.onBackground, modifier = Modifier.weight(1f))
                    BrandIcon(brand = resolveModelBrand(activeModel), size = 16.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = activeModel.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(Icons.Rounded.ChevronRight, null, tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }

                HorizontalDivider(color = palette.outlineVariant)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp)
                ) {
                    Text("Efor", style = MaterialTheme.typography.bodyLarge, color = palette.onBackground)
                    Spacer(modifier = Modifier.width(12.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .border(1.dp, palette.outlineVariant, RoundedCornerShape(999.dp))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        ReasoningEffort.entries.forEach { effort ->
                            val selected = settings.reasoningEffort == effort
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) palette.primaryAction else palette.surfaceContainer)
                                    .clickable { onSelectEffort(effort) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = effort.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) palette.onPrimaryAction else palette.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = palette.outlineVariant)

                ToggleControlRow("Web Araması", Icons.Outlined.Public, settings.webSearchEnabled, onToggleWebSearch)
                ToggleControlRow("MCP & Skills", Icons.Outlined.Extension, settings.mcpSkillsEnabled, onToggleMcpSkills)
            }
        }
    }
}
