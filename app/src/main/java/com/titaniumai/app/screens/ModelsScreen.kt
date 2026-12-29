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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Menu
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.SettingsStore
import com.titaniumai.app.ui.LocalTitaniumPalette

@Composable
fun ModelsScreen(
    controller: ChatController,
    settingsStore: SettingsStore,
    onOpenDrawer: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val settings by settingsStore.settings.collectAsState()
    val customModels by controller.customModels.collectAsState()
    val grouped = remember(customModels) {
        controller.allModels().groupBy { it.provider }
    }
    var showAddDialog by remember { mutableStateOf(false) }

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
            IconButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Rounded.Add, contentDescription = "Model Ekle", tint = palette.onBackground)
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            grouped.forEach { (provider, models) ->
                item(key = "hdr_${provider.name}") {
                    Text(
                        text = provider.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                    )
                }
                items(models, key = { "${it.provider.name}_${it.id}" }) { model ->
                    val active = settings.activeModelId == model.id
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) palette.surfaceContainerHigh else palette.surfaceContainer)
                            .clickable {
                                settingsStore.update { it.copy(activeModelId = model.id) }
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(model.displayName, style = MaterialTheme.typography.bodyLarge, color = palette.onBackground)
                            Text(model.id, style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
                        }
                        if (model.isCustom) {
                            IconButton(onClick = { controller.deleteCustomModel(model.id) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Sil", tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                        }
                        if (active) {
                            Icon(Icons.Rounded.Check, contentDescription = "Aktif", tint = palette.onBackground, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                item(key = "div_${provider.name}") {
                    HorizontalDivider(color = palette.outlineVariant)
                }
            }
        }
    }

    if (showAddDialog) {
        AddCustomModelDialog(
            onDismiss = { showAddDialog = false },
            onAdd = { model ->
                controller.addCustomModel(model)
                settingsStore.update { it.copy(activeModelId = model.id) }
                showAddDialog = false
            }
        )
    }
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
                OutlinedTextField(value = modelId, onValueChange = { modelId = it }, label = { Text("Model ID (ör. openai/gpt-4.1-mini)") }, singleLine = true)
                OutlinedTextField(value = displayName, onValueChange = { displayName = it }, label = { Text("Görünen Ad") }, singleLine = true)
                Spacer(modifier = Modifier.height(4.dp))
                Text("Sağlayıcı", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(ProviderId.OPENROUTER, ProviderId.GEMINI, ProviderId.CUSTOM).forEach { prov ->
                        TextButton(onClick = { selectedProvider = prov }) {
                            Text(if (selectedProvider == prov) "[${prov.displayName}]" else prov.displayName, style = MaterialTheme.typography.labelMedium)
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
                    onAdd(ModelSpec(id = cleanId, displayName = displayName.trim().ifBlank { cleanId }, provider = selectedProvider, isCustom = true))
                }
            ) { Text("Ekle") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } }
    )
}
