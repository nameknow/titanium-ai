package com.titaniumai.app.components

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lightbulb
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.AppSettings
import com.titaniumai.app.data.DefaultCatalog
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ReasoningEffort
import com.titaniumai.app.data.ThinkingStyle
import com.titaniumai.app.data.WebSearchMode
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
    onSelectThinkingStyle: (ThinkingStyle) -> Unit,
    onSelectWebSearchMode: (WebSearchMode) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pickingModel by remember(initialPickingModel) { mutableStateOf(initialPickingModel) }

    val activeModel = remember(models, settings.activeModelId) {
        DefaultCatalog.resolveModel(models, settings.activeModelId)
    }
    val supportsVision = activeModel.supportsVision
    val selectionLabel = activeModel.displayName

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surfaceContainer,
        contentColor = palette.onBackground,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        if (pickingModel) {
            if (!initialPickingModel) {
                androidx.activity.compose.BackHandler { pickingModel = false }
            }
            ModelPickerInsideSheet(
                models = models,
                activeModelKey = activeModel.uniqueKey,
                onBack = { if (initialPickingModel) onDismiss() else pickingModel = false },
                onSelect = {
                    onSelectModel(it)
                    if (initialPickingModel) onDismiss() else pickingModel = false
                }
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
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
                        enabled = supportsVision,
                        modifier = Modifier.weight(1f)
                    ) {
                        onDismiss()
                        if (supportsVision) onPickImage()
                        else onVisionUnsupported("$selectionLabel görsel desteklemiyor.")
                    }
                    AttachmentTile(
                        label = "Kamera",
                        icon = Icons.Outlined.PhotoCamera,
                        enabled = supportsVision,
                        modifier = Modifier.weight(1f)
                    ) {
                        onDismiss()
                        if (supportsVision) onTakePhoto()
                        else onVisionUnsupported("$selectionLabel görsel desteklemiyor.")
                    }
                    AttachmentTile(
                        label = "Dosya",
                        icon = Icons.Outlined.Description,
                        enabled = true,
                        modifier = Modifier.weight(1f)
                    ) {
                        onDismiss()
                        onPickFile()
                    }
                }

                if (!supportsVision) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "$selectionLabel yalnızca metin destekler (görsel kapalı).",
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
                        .heightIn(min = 48.dp)
                        .clickable { pickingModel = true }
                        .padding(vertical = 12.dp)
                ) {
                    Icon(Icons.Outlined.Memory, null, tint = palette.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("Model", style = MaterialTheme.typography.bodyLarge, color = palette.onBackground, modifier = Modifier.weight(1f))
                    BrandIcon(brand = resolveModelBrand(activeModel), size = 16.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = selectionLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(Icons.Rounded.ChevronRight, null, tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }

                HorizontalDivider(color = palette.outlineVariant)

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                ) {
                    val caps = activeModel.reasoningCapabilities
                    Text("Efor", style = MaterialTheme.typography.bodyLarge, color = palette.onBackground)
                    when (caps.mode) {
                        com.titaniumai.app.ai.capabilities.ReasoningMode.NONE -> {
                            Text(
                                text = "Bu model efor ayarı desteklemiyor.",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.onSurfaceVariant
                            )
                        }
                        com.titaniumai.app.ai.capabilities.ReasoningMode.MANDATORY -> {
                            TitaniumSegmentedRow(
                                options = ReasoningEffort.entries,
                                selected = caps.resolveEffectiveEffort(settings.reasoningEffort),
                                disabledOptions = setOf(ReasoningEffort.OFF),
                                labelOf = { it.label },
                                onSelect = onSelectEffort
                            )
                            Text(
                                text = "Bu model akıl yürütmeyi zorunlu tutar.",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.onSurfaceVariant
                            )
                        }
                        com.titaniumai.app.ai.capabilities.ReasoningMode.OPTIONAL,
                        com.titaniumai.app.ai.capabilities.ReasoningMode.ADAPTIVE -> {
                            TitaniumSegmentedRow(
                                options = ReasoningEffort.entries,
                                selected = settings.reasoningEffort,
                                labelOf = { it.label },
                                onSelect = onSelectEffort
                            )
                        }
                    }
                }

                HorizontalDivider(color = palette.outlineVariant)

                val styleHint = when (settings.thinkingStyle) {
                    ThinkingStyle.BALANCED -> "Hızlı, doğrudan ve dengeli problem çözme."
                    ThinkingStyle.INVENTION -> "İlk İlkeler + Tersine Çevirme + Doğrulanabilir mekanizma disiplini."
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lightbulb, null, tint = palette.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Düşünme Stili", style = MaterialTheme.typography.bodyLarge, color = palette.onBackground)
                    }
                    TitaniumSegmentedRow(
                        options = ThinkingStyle.entries,
                        selected = settings.thinkingStyle,
                        labelOf = { it.label },
                        onSelect = onSelectThinkingStyle
                    )
                    Text(
                        text = styleHint,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.onSurfaceVariant
                    )
                }

                HorizontalDivider(color = palette.outlineVariant)

                val webMode = settings.effectiveWebSearchMode
                val webHint = when (webMode) {
                    WebSearchMode.OFF -> "Yalnızca model bilgisi ve ekli kaynaklar kullanılır."
                    WebSearchMode.FAST -> "Tek turda kanıt paketlenir — en düşük token ve en yüksek hız."
                    WebSearchMode.DEEP -> "Model otonom web araması ve sayfa okuma araçlarını kullanır."
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Public, null, tint = palette.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Web Araması", style = MaterialTheme.typography.bodyLarge, color = palette.onBackground)
                    }
                    TitaniumSegmentedRow(
                        options = WebSearchMode.entries,
                        selected = webMode,
                        labelOf = { it.label },
                        onSelect = onSelectWebSearchMode
                    )
                    Text(
                        text = webHint,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.onSurfaceVariant
                    )
                }
            }
        }
    }
}
