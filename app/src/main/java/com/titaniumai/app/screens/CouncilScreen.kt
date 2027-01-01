package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.BrandIcon
import com.titaniumai.app.components.ConfirmDestructiveDialog
import com.titaniumai.app.components.LocalTitaniumFeedback
import com.titaniumai.app.components.TitaniumTonalButton
import com.titaniumai.app.components.resolveModelBrand
import com.titaniumai.app.data.AgentCouncil
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.DefaultCatalog
import com.titaniumai.app.data.DefaultCouncilPresets
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.SettingsStore
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder

@Composable
fun CouncilScreen(
    controller: ChatController,
    settingsStore: SettingsStore,
    onOpenDrawer: () -> Unit,
    onNavigateToChat: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val feedback = LocalTitaniumFeedback.current
    val settings by settingsStore.settings.collectAsState()
    val councils by controller.councils.collectAsState()
    val customModels by controller.customModels.collectAsState()
    val allModels = remember(customModels) { controller.allModels() }
    val activeCouncilId = remember(settings.activeModelId) { AgentCouncil.extractCouncilId(settings.activeModelId) }

    var editingCouncil by remember { mutableStateOf<AgentCouncil?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deletingCouncil by remember { mutableStateOf<AgentCouncil?>(null) }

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
                text = "Modeller Konseyi",
                style = MaterialTheme.typography.titleMedium,
                color = palette.onBackground,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
            )
            IconButton(
                onClick = { editingCouncil = null; showEditor = true },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Yeni Orkestra Oluştur", tint = palette.onBackground)
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (councils.isEmpty()) {
                item(key = "empty_council") {
                    val shape = RoundedCornerShape(16.dp)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(palette.surfaceContainer)
                            .titaniumCardBorder(palette, shape)
                            .padding(18.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Outlined.Hub, contentDescription = null, tint = palette.onBackground, modifier = Modifier.size(22.dp))
                            Text("Çok-Modelli Ajan Ekibi", style = MaterialTheme.typography.titleMedium, color = palette.onBackground)
                        }
                        Text(
                            text = "Farklı modelleri Yönlendirici, Araştırmacı, Uzman ve Baş Sentezci rollerine atayarak tek bir orkestra kurabilirsiniz. Basit sorular hızlı modelle, zor görevler uzman konsey ile çözülür.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                val presets = DefaultCouncilPresets.buildRecommended(allModels, controller.configuredProviders())
                                presets.forEach { controller.upsertCouncil(it) }
                                feedback.showInfo("${presets.size} hazır orkestra eklendi", haptic = true)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primaryAction, contentColor = palette.onPrimaryAction),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text("Hazır Şablonla Başla")
                        }
                        TitaniumTonalButton(
                            label = "Özel Orkestra Oluştur",
                            onClick = { editingCouncil = null; showEditor = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else {
                items(councils, key = { it.id }) { council ->
                    CouncilCard(
                        council = council,
                        models = allModels,
                        isActive = council.id == activeCouncilId,
                        onActivate = {
                            controller.selectCouncil(council.id)
                            feedback.showInfo("${council.displayChipName} etkinleştirildi", haptic = true)
                            onNavigateToChat()
                        },
                        onEdit = { editingCouncil = council; showEditor = true },
                        onDelete = { deletingCouncil = council }
                    )
                }
            }
        }
    }

    if (showEditor) {
        CouncilEditorSheet(
            initial = editingCouncil,
            models = allModels,
            onDismiss = { showEditor = false },
            onSave = { saved ->
                controller.upsertCouncil(saved)
                showEditor = false
                feedback.showInfo("${saved.displayChipName} kaydedildi", haptic = true)
            }
        )
    }

    deletingCouncil?.let { target ->
        ConfirmDestructiveDialog(
            title = "Orkestra silinsin mi?",
            message = "\"${target.displayChipName}\" kalıcı olarak silinecek.",
            confirmLabel = "Sil",
            onDismiss = { deletingCouncil = null },
            onConfirm = {
                deletingCouncil = null
                controller.deleteCouncil(target.id)
                feedback.showInfo("${target.displayChipName} silindi", haptic = true)
            }
        )
    }
}

@Composable
private fun CouncilCard(
    council: AgentCouncil,
    models: List<ModelSpec>,
    isActive: Boolean,
    onActivate: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val shape = RoundedCornerShape(16.dp)
    val roles = remember(council, models) {
        buildList {
            add("Yönlendirici" to DefaultCatalog.resolveModel(models, council.routerModelKey))
            add("Araştırmacı" to DefaultCatalog.resolveModel(models, council.researcherModelKey))
            add("Uzman" to DefaultCatalog.resolveModel(models, council.specialistModelKey))
            add("Sentezci" to DefaultCatalog.resolveModel(models, council.synthesizerModelKey))
            if (council.criticEnabled && council.criticModelKey.isNotBlank()) {
                add("Eleştirmen" to DefaultCatalog.resolveModel(models, council.criticModelKey))
            }
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.surfaceContainer)
            .then(
                if (isActive) Modifier.border(1.dp, palette.onBackground.copy(alpha = 0.5f), shape)
                else Modifier.titaniumCardBorder(palette, shape)
            )
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Hub, contentDescription = null, tint = palette.onBackground, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = council.displayChipName,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${council.strategy.label} · ${council.roleSummary()}",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onSurfaceVariant
                )
            }
            if (isActive) {
                Text(
                    text = "Aktif",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.onPrimaryAction,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.primaryAction)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            roles.forEach { (role, model) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = role,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.onSurfaceVariant,
                        modifier = Modifier.width(88.dp)
                    )
                    BrandIcon(brand = resolveModelBrand(model), size = 14.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = model.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        HorizontalDivider(color = palette.outlineVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onActivate,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isActive) palette.surfaceContainerHigh else palette.primaryAction,
                    contentColor = if (isActive) palette.onBackground else palette.onPrimaryAction
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
                if (isActive) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sohbete Dön", maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else {
                    Text("Kullan", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.Edit, contentDescription = "Düzenle", tint = palette.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Sil", tint = palette.errorText, modifier = Modifier.size(20.dp))
            }
        }
    }
}
