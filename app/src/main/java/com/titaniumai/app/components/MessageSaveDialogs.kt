package com.titaniumai.app.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.titaniumai.app.ui.LocalTitaniumPalette

@Composable
internal fun SaveToProjectNoteDialog(
    initialContent: String,
    onDismiss: () -> Unit,
    onConfirm: (title: String, content: String) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val defaultTitle = remember(initialContent) {
        initialContent.lineSequence().firstOrNull { it.isNotBlank() }
            ?.replace(Regex("^#+\\s*"), "")
            ?.trim()
            ?.take(48)
            .orEmpty()
    }
    var title by remember(initialContent) { mutableStateOf(defaultTitle) }
    var content by remember(initialContent) { mutableStateOf(initialContent.take(2000)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceContainer,
        titleContentColor = palette.onBackground,
        textContentColor = palette.onBackground,
        title = { Text("Proje Notuna Kaydet") },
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
                    minLines = 3,
                    maxLines = 7,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() && content.isNotBlank(),
                onClick = { onConfirm(title.trim(), content.trim()) },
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
internal fun SaveToMemoryDialog(
    initialContent: String,
    onDismiss: () -> Unit,
    onConfirm: (category: MemoryCategory, content: String) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    var category by remember { mutableStateOf(MemoryCategory.PRINCIPLES) }
    var content by remember(initialContent) { mutableStateOf(initialContent.take(500)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceContainer,
        titleContentColor = palette.onBackground,
        textContentColor = palette.onBackground,
        title = { Text("Hafızaya Ekle") },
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
                    label = { Text("Hatırlanacak içerik") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = content.isNotBlank(),
                onClick = { onConfirm(category, content.trim()) },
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
