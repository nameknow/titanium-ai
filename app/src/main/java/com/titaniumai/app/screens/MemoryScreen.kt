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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.EditorialChoiceChip
import com.titaniumai.app.components.EditorialTextField
import com.titaniumai.app.components.LocalTitaniumFeedback
import com.titaniumai.app.components.editorialSwitchColors
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.MemoryCategory
import com.titaniumai.app.data.MemoryItem
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder

@Composable
fun MemoryScreen(
    controller: ChatController,
    onOpenDrawer: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val feedback = LocalTitaniumFeedback.current
    val memories by controller.memories.collectAsState()

    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<MemoryCategory?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingMemory by remember { mutableStateOf<MemoryItem?>(null) }

    val filtered = remember(memories, query, selectedCategory) {
        val q = query.trim()
        memories.filter { item ->
            (selectedCategory == null || item.category == selectedCategory) &&
                (q.isEmpty() || item.content.contains(q, ignoreCase = true) || item.category.label.contains(q, ignoreCase = true))
        }
    }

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
                Icon(Icons.Outlined.Menu, "Menü", tint = palette.onBackground)
            }
            Text(
                text = "Hafıza",
                style = MaterialTheme.typography.titleLarge,
                color = palette.onBackground,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
            )
            IconButton(onClick = { showCreateDialog = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.Add, "Hafıza ekle", tint = palette.onBackground)
            }
        }

        EditorialTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = "Hafızada ara...",
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
            singleLine = true,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            EditorialChoiceChip(
                label = "Tümü",
                selected = selectedCategory == null,
                onClick = { selectedCategory = null }
            )
            MemoryCategory.entries.forEach { cat ->
                EditorialChoiceChip(
                    label = cat.label,
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat }
                )
            }
        }

        if (filtered.isEmpty()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Psychology,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(40.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = if (memories.isEmpty()) "Yerel hafıza boş" else "Eşleşen hafıza bulunamadı",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.onBackground
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Çalışma tarzınızı, proje ilkelerinizi ve kalıcı tercihlerinizi burada şeffaf biçimde yönetebilirsiniz.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(filtered, key = { it.id }) { item ->
                    MemoryItemCard(
                        item = item,
                        onToggle = { enabled ->
                            controller.upsertMemory(item.copy(enabled = enabled, updatedAt = System.currentTimeMillis()))
                        },
                        onEdit = { editingMemory = item },
                        onDelete = {
                            controller.deleteMemory(item.id)
                            feedback.showInfo("Hafıza maddesi silindi")
                        }
                    )
                }
            }
        }
    }

    if (showCreateDialog || editingMemory != null) {
        val current = editingMemory
        MemoryEditorDialog(
            initial = current,
            onDismiss = {
                showCreateDialog = false
                editingMemory = null
            },
            onSave = { category, content ->
                val now = System.currentTimeMillis()
                val toSave = current?.copy(category = category, content = content, updatedAt = now)
                    ?: MemoryItem(category = category, content = content, enabled = true, createdAt = now, updatedAt = now)
                controller.upsertMemory(toSave)
                showCreateDialog = false
                editingMemory = null
                feedback.showInfo("Hafıza kaydedildi", haptic = true)
            }
        )
    }
}

@Composable
private fun MemoryItemCard(
    item: MemoryItem,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val shape = RoundedCornerShape(14.dp)
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.surfaceContainer)
            .titaniumCardBorder(palette, shape)
            .clickable(onClick = onEdit)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = item.category.label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = palette.accent,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = item.enabled,
                onCheckedChange = onToggle,
                colors = editorialSwitchColors()
            )
            IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.DeleteOutline, "Sil", tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        }
        Text(
            text = item.content,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onBackground
        )
    }
}
