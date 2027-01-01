package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.BrandIcon
import com.titaniumai.app.components.TitaniumSheetActions
import com.titaniumai.app.components.TitaniumSheetSurface
import com.titaniumai.app.components.TitaniumTextField
import com.titaniumai.app.components.resolveProviderBrand
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.ui.LocalTitaniumPalette
import kotlinx.coroutines.launch

@Composable
internal fun ProviderPillSelector(
    selected: ProviderId,
    onSelect: (ProviderId) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val shape = RoundedCornerShape(12.dp)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Sağlayıcı",
            style = MaterialTheme.typography.labelMedium,
            color = palette.onSurfaceVariant
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ProviderId.entries, key = { it.name }) { provider ->
                val active = provider == selected
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(shape)
                        .background(if (active) palette.surfaceContainerHigh else palette.surfaceContainer)
                        .border(
                            width = 1.dp,
                            color = if (active) palette.primaryAction else Color.Transparent,
                            shape = shape
                        )
                        .clickable { onSelect(provider) }
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    BrandIcon(brand = resolveProviderBrand(provider), size = 16.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = provider.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) palette.onBackground else palette.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
internal fun AddCustomModelSheet(
    onDismiss: () -> Unit,
    onAdd: (ModelSpec) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    var modelId by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var provider by remember { mutableStateOf(ProviderId.OPENROUTER) }
    var reasoning by remember { mutableStateOf(true) }
    var vision by remember { mutableStateOf(true) }

    TitaniumSheetSurface(
        title = "Özel Model Ekle",
        subtitle = "Sağlayıcıyı seçin ve API model kimliğini girin.",
        onDismiss = onDismiss
    ) {
        ProviderPillSelector(selected = provider, onSelect = { provider = it })

        TitaniumTextField(
            value = modelId,
            onValueChange = { modelId = it },
            label = "Model Kimliği",
            placeholder = "ör. qwen/qwen4-max"
        )
        TitaniumTextField(
            value = displayName,
            onValueChange = { displayName = it },
            label = "Görünen Ad (İsteğe bağlı)",
            placeholder = "ör. Qwen4 Max"
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surfaceContainerHigh)
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Text("Akıl yürütme (Reasoning)", style = MaterialTheme.typography.bodyMedium, color = palette.onBackground)
            Switch(checked = reasoning, onCheckedChange = { reasoning = it })
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surfaceContainerHigh)
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Text("Görsel desteği (Vision)", style = MaterialTheme.typography.bodyMedium, color = palette.onBackground)
            Switch(checked = vision, onCheckedChange = { vision = it })
        }

        TitaniumSheetActions(
            confirmLabel = "Ekle",
            confirmEnabled = modelId.isNotBlank(),
            onCancel = onDismiss,
            onConfirm = {
                val id = modelId.trim()
                onAdd(
                    ModelSpec(
                        id = id,
                        displayName = displayName.trim().ifBlank { id },
                        provider = provider,
                        supportsReasoning = reasoning,
                        supportsVision = vision,
                        isCustom = true
                    )
                )
            }
        )
    }
}

@Composable
internal fun SyncProviderModelsSheet(
    controller: ChatController,
    onDismiss: () -> Unit,
    onDone: (String) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(ProviderId.OPENROUTER) }
    var loading by remember { mutableStateOf(false) }

    TitaniumSheetSurface(
        title = "Canlı Modelleri Çek",
        subtitle = "Seçili sağlayıcının /models uç noktasından güncel modelleri ekler.",
        onDismiss = { if (!loading) onDismiss() }
    ) {
        ProviderPillSelector(selected = selected, onSelect = { if (!loading) selected = it })

        if (loading) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text("${selected.displayName} modelleri alınıyor...", style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
            }
        }

        TitaniumSheetActions(
            confirmLabel = "Modelleri Çek",
            confirmEnabled = !loading,
            onCancel = { if (!loading) onDismiss() },
            onConfirm = {
                loading = true
                scope.launch {
                    val res = controller.syncProviderModels(selected)
                    loading = false
                    res.fold(
                        onSuccess = { count -> onDone("${selected.displayName}: $count yeni model eklendi.") },
                        onFailure = { err -> onDone("${selected.displayName} hatası: ${err.message ?: "Bilinmeyen hata"}") }
                    )
                }
            }
        )
    }
}
