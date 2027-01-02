package com.titaniumai.app.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.MemoryCategory

@Composable
internal fun SaveToProjectNoteDialog(
    initialContent: String,
    onDismiss: () -> Unit,
    onConfirm: (title: String, content: String) -> Unit
) {
    val defaultTitle = remember(initialContent) {
        initialContent.lineSequence().firstOrNull { it.isNotBlank() }
            ?.replace(Regex("^#+\\s*"), "")
            ?.trim()
            ?.take(48)
            .orEmpty()
    }
    var title by remember(initialContent) { mutableStateOf(defaultTitle) }
    var content by remember(initialContent) { mutableStateOf(initialContent.take(2000)) }

    EditorialFormSheet(
        title = "Proje Notuna Kaydet",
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
            minLines = 3,
            maxLines = 7
        )
        EditorialPrimaryButton(
            label = "Kaydet",
            enabled = title.isNotBlank() && content.isNotBlank(),
            onClick = { onConfirm(title.trim(), content.trim()) }
        )
        EditorialSecondaryButton(label = "İptal", onClick = onDismiss)
    }
}

@Composable
internal fun SaveToMemoryDialog(
    initialContent: String,
    onDismiss: () -> Unit,
    onConfirm: (category: MemoryCategory, content: String) -> Unit
) {
    var category by remember { mutableStateOf(MemoryCategory.PRINCIPLES) }
    var content by remember(initialContent) { mutableStateOf(initialContent.take(500)) }

    EditorialFormSheet(
        title = "Hafızaya Ekle",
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
            label = "Hatırlanacak içerik",
            minLines = 3,
            maxLines = 6
        )
        EditorialPrimaryButton(
            label = "Kaydet",
            enabled = content.isNotBlank(),
            onClick = { onConfirm(category, content.trim()) }
        )
        EditorialSecondaryButton(label = "İptal", onClick = onDismiss)
    }
}
