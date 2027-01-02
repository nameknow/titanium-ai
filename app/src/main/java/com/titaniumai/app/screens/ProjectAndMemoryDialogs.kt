package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.titaniumai.app.components.EditorialChoiceChip
import com.titaniumai.app.components.EditorialFormSheet
import com.titaniumai.app.components.EditorialPrimaryButton
import com.titaniumai.app.components.EditorialSecondaryButton
import com.titaniumai.app.components.EditorialTextField
import com.titaniumai.app.components.editorialSwitchColors
import com.titaniumai.app.data.MemoryCategory
import com.titaniumai.app.data.MemoryItem
import com.titaniumai.app.data.ProjectItem
import com.titaniumai.app.data.ProjectNote
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder

@Composable
internal fun ProjectEditorDialog(
    initial: ProjectItem?,
    onDismiss: () -> Unit,
    onSave: (name: String, description: String, instruction: String) -> Unit
) {
    var name by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var description by remember(initial?.id) { mutableStateOf(initial?.description.orEmpty()) }
    var instruction by remember(initial?.id) { mutableStateOf(initial?.instruction.orEmpty()) }

    EditorialFormSheet(
        title = if (initial == null) "Yeni Proje" else "Projeyi Düzenle",
        onDismiss = onDismiss
    ) {
        EditorialTextField(
            value = name,
            onValueChange = { name = it },
            label = "Proje adı",
            singleLine = true
        )
        EditorialTextField(
            value = description,
            onValueChange = { description = it },
            label = "Kısa açıklama (isteğe bağlı)",
            maxLines = 2
        )
        EditorialTextField(
            value = instruction,
            onValueChange = { instruction = it },
            label = "Proje özel talimatı",
            placeholder = "Bu projedeki hedefler, sınırlar ve dikkat edilecek ilkeler...",
            minLines = 3,
            maxLines = 6
        )
        EditorialPrimaryButton(
            label = if (initial == null) "Proje Oluştur" else "Kaydet",
            enabled = name.isNotBlank(),
            onClick = { onSave(name.trim(), description.trim(), instruction.trim()) }
        )
        EditorialSecondaryButton(label = "İptal", onClick = onDismiss)
    }
}

@Composable
internal fun ProjectNoteEditorDialog(
    initial: ProjectNote?,
    onDismiss: () -> Unit,
    onSave: (title: String, content: String) -> Unit
) {
    var title by remember(initial?.id) { mutableStateOf(initial?.title.orEmpty()) }
    var content by remember(initial?.id) { mutableStateOf(initial?.content.orEmpty()) }

    EditorialFormSheet(
        title = if (initial == null) "Sabit Bilgi Kartı Ekle" else "Bilgi Kartını Düzenle",
        onDismiss = onDismiss
    ) {
        EditorialTextField(
            value = title,
            onValueChange = { title = it },
            label = "Kart başlığı",
            singleLine = true
        )
        EditorialTextField(
            value = content,
            onValueChange = { content = it },
            label = "İçerik",
            placeholder = "Oturumlarda sabit tutulacak karar, kısıt veya referans...",
            minLines = 4,
            maxLines = 8
        )
        EditorialPrimaryButton(
            label = "Kaydet",
            enabled = title.isNotBlank() && content.isNotBlank(),
            onClick = { onSave(title.trim(), content.trim()) }
        )
        EditorialSecondaryButton(label = "İptal", onClick = onDismiss)
    }
}

@Composable
internal fun MemoryEditorDialog(
    initial: MemoryItem?,
    onDismiss: () -> Unit,
    onSave: (category: MemoryCategory, content: String) -> Unit
) {
    var category by remember(initial?.id) { mutableStateOf(initial?.category ?: MemoryCategory.WORK_STYLE) }
    var content by remember(initial?.id) { mutableStateOf(initial?.content.orEmpty()) }

    EditorialFormSheet(
        title = if (initial == null) "Hafıza Maddesi Ekle" else "Hafızayı Düzenle",
        onDismiss = onDismiss
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            MemoryCategory.entries.forEach { cat ->
                EditorialChoiceChip(
                    label = cat.label,
                    selected = category == cat,
                    onClick = { category = cat }
                )
            }
        }
        EditorialTextField(
            value = content,
            onValueChange = { content = it },
            label = "Hatırlanacak ilke veya tercih",
            placeholder = "Çalışma tarzınız, iletişim tercihiniz veya kalıcı bir ilke...",
            minLines = 3,
            maxLines = 6
        )
        EditorialPrimaryButton(
            label = "Kaydet",
            enabled = content.isNotBlank(),
            onClick = { onSave(category, content.trim()) }
        )
        EditorialSecondaryButton(label = "İptal", onClick = onDismiss)
    }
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = note.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = palette.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = note.enabled,
                onCheckedChange = onToggle,
                colors = editorialSwitchColors()
            )
            IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Kartı sil",
                    tint = palette.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Text(
            text = note.content,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onSurfaceVariant,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis
        )
    }
}
