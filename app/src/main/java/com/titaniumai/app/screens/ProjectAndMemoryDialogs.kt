package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.ui.draw.clip
import com.titaniumai.app.ui.titaniumCardBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.MemoryCategory
import com.titaniumai.app.data.MemoryItem
import com.titaniumai.app.data.ProjectItem
import com.titaniumai.app.data.ProjectNote
import com.titaniumai.app.ui.LocalTitaniumPalette

@Composable
internal fun ProjectEditorDialog(
    initial: ProjectItem?,
    onDismiss: () -> Unit,
    onSave: (name: String, description: String, instruction: String) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    var name by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var description by remember(initial?.id) { mutableStateOf(initial?.description.orEmpty()) }
    var instruction by remember(initial?.id) { mutableStateOf(initial?.instruction.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceContainer,
        titleContentColor = palette.onBackground,
        textContentColor = palette.onBackground,
        title = { Text(if (initial == null) "Yeni Proje" else "Projeyi Düzenle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Proje adı") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Kısa açıklama (isteğe bağlı)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = instruction,
                    onValueChange = { instruction = it },
                    label = { Text("Proje özel talimatı") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onSave(name.trim(), description.trim(), instruction.trim()) },
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("Kaydet") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("İptal", color = palette.onSurfaceVariant)
            }
        }
    )
}

@Composable
internal fun ProjectNoteEditorDialog(
    initial: ProjectNote?,
    onDismiss: () -> Unit,
    onSave: (title: String, content: String) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    var title by remember(initial?.id) { mutableStateOf(initial?.title.orEmpty()) }
    var content by remember(initial?.id) { mutableStateOf(initial?.content.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceContainer,
        titleContentColor = palette.onBackground,
        textContentColor = palette.onBackground,
        title = { Text(if (initial == null) "Sabit Bilgi Kartı Ekle" else "Bilgi Kartını Düzenle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Kart başlığı") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("İçerik") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() && content.isNotBlank(),
                onClick = { onSave(title.trim(), content.trim()) },
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("Kaydet") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("İptal", color = palette.onSurfaceVariant)
            }
        }
    )
}

@Composable
internal fun MemoryEditorDialog(
    initial: MemoryItem?,
    onDismiss: () -> Unit,
    onSave: (category: MemoryCategory, content: String) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    var category by remember(initial?.id) { mutableStateOf(initial?.category ?: MemoryCategory.WORK_STYLE) }
    var content by remember(initial?.id) { mutableStateOf(initial?.content.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceContainer,
        titleContentColor = palette.onBackground,
        textContentColor = palette.onBackground,
        title = { Text(if (initial == null) "Hafıza Maddesi Ekle" else "Hafızayı Düzenle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    MemoryCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.label) },
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Hatırlanacak ilke veya tercih") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = content.isNotBlank(),
                onClick = { onSave(category, content.trim()) },
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("Kaydet") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("İptal", color = palette.onSurfaceVariant)
            }
        }
    )
}

@Composable
internal fun ProjectNoteCard(
    note: ProjectNote,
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
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(
                text = note.title,
                style = androidx.compose.material3.MaterialTheme.typography.titleSmall.copy(
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                ),
                color = palette.onBackground,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            androidx.compose.material3.Switch(checked = note.enabled, onCheckedChange = onToggle)
            androidx.compose.material3.IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                androidx.compose.material3.Icon(
                    imageVector = androidx.compose.material.icons.Icons.Outlined.DeleteOutline,
                    contentDescription = "Kartı sil",
                    tint = palette.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Text(
            text = note.content,
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = palette.onSurfaceVariant,
            maxLines = 4,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}
