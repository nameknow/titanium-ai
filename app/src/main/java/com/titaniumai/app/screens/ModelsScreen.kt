package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.BrandIcon
import com.titaniumai.app.components.TitaniumSheetActions
import com.titaniumai.app.components.TitaniumSheetSurface
import com.titaniumai.app.components.TitaniumTextField
import com.titaniumai.app.components.resolveModelBrand
import com.titaniumai.app.components.resolveProviderBrand
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.DefaultCatalog
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.SettingsStore
import com.titaniumai.app.ui.LocalTitaniumPalette
import kotlinx.coroutines.launch

@Composable
fun ModelsScreen(
    settingsStore: SettingsStore,
    controller: ChatController,
    onOpenDrawer: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val settings by settingsStore.settings.collectAsState()
    val customModels by controller.customModels.collectAsState()
    val allModels = remember(customModels) { controller.allModels() }
    val activeModel = remember(allModels, settings.activeModelId) {
        DefaultCatalog.resolveModel(allModels, settings.activeModelId)
    }
    val grouped = remember(allModels) { allModels.groupBy { it.provider } }
    var showAddSheet by remember { mutableStateOf(false) }
    var showSyncSheet by remember { mutableStateOf(false) }
    var syncNotice by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            IconButton(onClick = onOpenDrawer, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Menu, contentDescription = "Menü", tint = palette.onBackground)
            }
            Text(
                text = "Modeller",
                style = MaterialTheme.typography.titleMedium,
                color = palette.onBackground,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
            )
            IconButton(onClick = { showSyncSheet = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Canlı Modelleri Çek", tint = palette.onBackground)
            }
            IconButton(onClick = { showAddSheet = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = "Özel Model Ekle", tint = palette.onBackground)
            }
        }

        if (!syncNotice.isNullOrBlank()) {
            Text(
                text = syncNotice.orEmpty(),
                style = MaterialTheme.typography.labelMedium,
                color = palette.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.surfaceContainerHigh)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            grouped.forEach { (provider, models) ->
                item(key = "hdr_${provider.name}") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp)
                    ) {
                        BrandIcon(brand = resolveProviderBrand(provider), size = 16.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = provider.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.onSurfaceVariant
                        )
                    }
                }
                items(models, key = { it.uniqueKey }) { model ->
                    val active = activeModel.uniqueKey == model.uniqueKey
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) palette.surfaceContainerHigh else palette.surfaceContainer)
                            .clickable {
                                settingsStore.update { it.copy(activeModelId = model.uniqueKey) }
                            }
                            .padding(horizontal = 14.dp, vertical = 11.dp)
                    ) {
                        BrandIcon(brand = resolveModelBrand(model), size = 20.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = model.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = palette.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (model.badge.isNotBlank()) {
                                    Text(
                                        text = model.badge,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.onSurfaceVariant,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(palette.background)
                                            .padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Text(
                                text = model.id,
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (model.isCustom) {
                            IconButton(
                                onClick = { controller.deleteCustomModel(model.provider, model.id) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Sil",
                                    tint = palette.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (active) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Aktif",
                                tint = palette.onBackground,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddSheet) {
        AddCustomModelSheet(
            onDismiss = { showAddSheet = false },
            onAdd = { model ->
                controller.addCustomModel(model)
                settingsStore.update { it.copy(activeModelId = model.uniqueKey) }
                showAddSheet = false
            }
        )
    }

    if (showSyncSheet) {
        SyncProviderModelsSheet(
            controller = controller,
            onDismiss = { showSyncSheet = false },
            onDone = { msg ->
                syncNotice = msg
                showSyncSheet = false
            }
        )
    }
}

@Composable
private fun ProviderPillSelector(
    selected: ProviderId,
    onSelect: (ProviderId) -> Unit
) {
    val palette = LocalTitaniumPalette.current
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
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) palette.primaryAction else palette.surfaceContainerHigh)
                        .clickable { onSelect(provider) }
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    BrandIcon(
                        brand = resolveProviderBrand(provider),
                        size = 15.dp,
                        tint = if (active) palette.onPrimaryAction else palette.onBackground
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = provider.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (active) palette.onPrimaryAction else palette.onBackground,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun AddCustomModelSheet(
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
private fun SyncProviderModelsSheet(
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
