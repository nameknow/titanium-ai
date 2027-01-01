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
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.BrandIcon
import com.titaniumai.app.components.ConfirmDestructiveDialog
import com.titaniumai.app.components.EditorialTabItem
import com.titaniumai.app.components.LocalTitaniumFeedback
import com.titaniumai.app.components.TitaniumEditorialTabs
import com.titaniumai.app.components.TitaniumTextField
import com.titaniumai.app.components.formatContextWindow
import com.titaniumai.app.components.resolveModelBrand
import com.titaniumai.app.components.resolveProviderBrand
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.DefaultCatalog
import com.titaniumai.app.data.ModelCategory
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.SettingsStore
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder

private enum class ModelsCategoryTab(val label: String) {
    ALL("Tümü"),
    CHAT("Sohbet"),
    IMAGE("Görsel")
}

@Composable
fun ModelsScreen(
    controller: ChatController,
    settingsStore: SettingsStore,
    onOpenDrawer: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val feedback = LocalTitaniumFeedback.current
    val settings by settingsStore.settings.collectAsState()
    val customModels by controller.customModels.collectAsState()
    val allModels = remember(customModels) { controller.allModels() }
    val activeModel = remember(allModels, settings.activeModelId) {
        DefaultCatalog.resolveModel(allModels, settings.activeModelId)
    }

    var activeTab by remember { mutableStateOf(ModelsCategoryTab.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddSheet by remember { mutableStateOf(false) }
    var showSyncSheet by remember { mutableStateOf(false) }
    var deletingModel by remember { mutableStateOf<ModelSpec?>(null) }

    val tabs = remember(allModels) {
        listOf(
            EditorialTabItem(ModelsCategoryTab.ALL, ModelsCategoryTab.ALL.label, allModels.size),
            EditorialTabItem(ModelsCategoryTab.CHAT, ModelsCategoryTab.CHAT.label, allModels.count { it.category == ModelCategory.CHAT }),
            EditorialTabItem(ModelsCategoryTab.IMAGE, ModelsCategoryTab.IMAGE.label, allModels.count { it.category == ModelCategory.IMAGE_GEN })
        )
    }

    val filtered = remember(allModels, searchQuery, activeTab) {
        val byCat = when (activeTab) {
            ModelsCategoryTab.ALL -> allModels
            ModelsCategoryTab.CHAT -> allModels.filter { it.category == ModelCategory.CHAT }
            ModelsCategoryTab.IMAGE -> allModels.filter { it.category == ModelCategory.IMAGE_GEN }
        }
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) byCat
        else byCat.filter {
            it.displayName.lowercase().contains(q) ||
                it.id.lowercase().contains(q) ||
                it.provider.displayName.lowercase().contains(q)
        }
    }
    val grouped = remember(filtered) { filtered.groupBy { it.provider } }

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

        TitaniumEditorialTabs(
            items = tabs,
            selected = activeTab,
            onSelect = { activeTab = it },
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
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (activeTab == ModelsCategoryTab.IMAGE) {
                item(key = "image_default_hint") {
                    Text(
                        text = "Yıldızladığınız görsel modeli, sohbet modellerinin generate_image aracıyla görsel üretirken varsayılan olarak kullanılır.",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp, start = 4.dp)
                    )
                }
            }
            if (grouped.isEmpty()) {
                item(key = "no_models") {
                    Text(
                        text = "Aramayla eşleşen model bulunamadı.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp, start = 4.dp)
                    )
                }
            }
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
                    val isSelected = model.uniqueKey == activeModel.uniqueKey
                    val isDefaultImg = model.category == ModelCategory.IMAGE_GEN && settings.defaultImageModelId == model.uniqueKey
                    val shape = RoundedCornerShape(14.dp)
                    val meta = buildList {
                        if (model.category == ModelCategory.IMAGE_GEN) {
                            add("Görsel Üretim")
                            if (isDefaultImg) add("Varsayılan Görsel")
                        } else {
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
                            .clip(shape)
                            .background(if (isSelected) palette.surfaceContainerHigh else palette.surfaceContainer)
                            .titaniumCardBorder(palette, shape)
                            .clickable { settingsStore.update { it.copy(activeModelId = model.uniqueKey) } }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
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
                                        color = palette.accent,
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
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.onSurfaceVariant.copy(alpha = if (palette.isDark) 0.85f else 0.92f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (model.category == ModelCategory.IMAGE_GEN) {
                            IconButton(
                                onClick = {
                                    settingsStore.update { it.copy(defaultImageModelId = model.uniqueKey) }
                                    feedback.showInfo("${model.displayName} varsayılan görsel modeli oldu")
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (isDefaultImg) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                                    contentDescription = "Varsayılan görsel modeli yap",
                                    tint = if (isDefaultImg) palette.accent else palette.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        if (model.isCustom) {
                            IconButton(
                                onClick = { deletingModel = model },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "${model.displayName} sil",
                                    tint = palette.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Aktif",
                                tint = palette.accent,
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
                feedback.showInfo("${model.displayName} eklendi")
            }
        )
    }

    if (showSyncSheet) {
        SyncProviderModelsSheet(
            controller = controller,
            onDismiss = { showSyncSheet = false },
            onSuccess = { msg ->
                showSyncSheet = false
                feedback.showInfo(msg)
            }
        )
    }

    deletingModel?.let { target ->
        ConfirmDestructiveDialog(
            title = "Özel model silinsin mi?",
            message = "\"${target.displayName}\" kaldırılacak. Aktif modelse varsayılan bir modele geçilir.",
            confirmLabel = "Sil",
            onDismiss = { deletingModel = null },
            onConfirm = {
                deletingModel = null
                controller.deleteCustomModel(target.provider, target.id)
                feedback.showInfo("${target.displayName} silindi", haptic = true)
            }
        )
    }
}
