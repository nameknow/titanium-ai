package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.titaniumai.app.components.resolveModelBrand
import com.titaniumai.app.components.resolveProviderBrand
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.SettingsStore
import com.titaniumai.app.ui.LocalTitaniumPalette
import kotlinx.coroutines.launch

@Composable
fun ModelsScreen(
    controller: ChatController,
    settingsStore: SettingsStore,
    onOpenDrawer: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val settings by settingsStore.settings.collectAsState()
    val customModels by controller.customModels.collectAsState()
    val allModels = remember(customModels) { controller.allModels() }
    val activeModel = remember(allModels, settings.activeModelId) {
        com.titaniumai.app.data.DefaultCatalog.resolveModel(allModels, settings.activeModelId)
    }
    val grouped = remember(allModels) { allModels.groupBy { it.provider } }
    var showAddDialog by remember { mutableStateOf(false) }
    var showSyncDialog by remember { mutableStateOf(false) }
    var syncNotice by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            IconButton(onClick = onOpenDrawer) {
                Icon(Icons.Rounded.Menu, contentDescription = "Menü", tint = palette.onBackground)
            }
            Text(
                text = "Modeller",
                style = MaterialTheme.typography.titleMedium,
                color = palette.onBackground,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
            )
            IconButton(onClick = { showSyncDialog = true }) {
                Icon(Icons.Rounded.Sync, contentDescription = "Modelleri Çek", tint = palette.onBackground)
            }
            IconButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Rounded.Add, contentDescription = "Model Ekle", tint = palette.onBackground)
            }
        }

        if (!syncNotice.isNullOrBlank()) {
            Text(
                text = syncNotice.orEmpty(),
                style = MaterialTheme.typography.labelMedium,
                color = palette.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            grouped.forEach { (provider, models) ->
                item(key = "hdr_${provider.name}") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 2.dp, top = 6.dp, bottom = 2.dp)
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
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = model.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = palette.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (model.badge.isNotBlank()) {
                                    Text(
                                        text = model.badge,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.onSurfaceVariant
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
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                item(key = "div_${provider.name}") {
                    HorizontalDivider(color = palette.outlineVariant, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }

    if (showAddDialog) {
        AddCustomModelDialog(
            onDismiss = { showAddDialog = false },
            onAdd = { model ->
                controller.addCustomModel(model)
                settingsStore.update { it.copy(activeModelId = model.uniqueKey) }
                showAddDialog = false
            }
        )
    }

    if (showSyncDialog) {
        SyncProviderModelsDialog(
            onDismiss = { showSyncDialog = false },
            onSync = { provider ->
                showSyncDialog = false
                syncNotice = "${provider.displayName} modelleri çekiliyor..."
                scope.launch {
                    val res = controller.syncProviderModels(provider)
                    syncNotice = res.fold(
                        onSuccess = { count -> "${provider.displayName}: $count yeni model eklendi." },
                        onFailure = { err -> "${provider.displayName} hatası: ${err.message}" }
                    )
                }
            }
        )
    }
}

@Composable
private fun SyncProviderModelsDialog(
    onDismiss: () -> Unit,
    onSync: (ProviderId) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sağlayıcıdan Modelleri Çek") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(ProviderId.entries, key = { it.name }) { provider ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSync(provider) }
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        BrandIcon(brand = resolveProviderBrand(provider), size = 18.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(provider.displayName, style = MaterialTheme.typography.bodyMedium, color = palette.onBackground)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Kapat") } }
    )
}

@Composable
private fun AddCustomModelDialog(
    onDismiss: () -> Unit,
    onAdd: (ModelSpec) -> Unit
) {
    var modelId by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var selectedProvider by remember { mutableStateOf(ProviderId.OPENROUTER) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Özel Model Ekle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = modelId,
                    onValueChange = { modelId = it },
                    label = { Text("Model ID (ör. openai/gpt-6.3-astra)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Görünen Ad") },
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text("Sağlayıcı", style = MaterialTheme.typography.labelMedium)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    ProviderId.entries.forEach { prov ->
                        TextButton(onClick = { selectedProvider = prov }) {
                            Text(
                                text = if (selectedProvider == prov) "[${prov.displayName}]" else prov.displayName,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = modelId.isNotBlank(),
                onClick = {
                    val cleanId = modelId.trim()
                    onAdd(
                        ModelSpec(
                            id = cleanId,
                            displayName = displayName.trim().ifBlank { cleanId },
                            provider = selectedProvider,
                            isCustom = true
                        )
                    )
                }
            ) { Text("Ekle") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } }
    )
}
