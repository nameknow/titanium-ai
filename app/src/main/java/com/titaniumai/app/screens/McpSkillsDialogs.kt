package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.McpTrustMode
import com.titaniumai.app.ui.LocalTitaniumPalette

@Composable
internal fun AddMcpDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, url: String, bearerToken: String, trustMode: McpTrustMode) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var trustMode by remember { mutableStateOf(McpTrustMode.ASK_ALWAYS) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Özel MCP Sunucusu Ekle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Ad") }, singleLine = true)
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Sunucu URL (https://...)") }, singleLine = true)
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text("Bearer Token (isteğe bağlı)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
                Text("Güven Politikası", style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, palette.outlineVariant, RoundedCornerShape(10.dp))
                        .padding(3.dp)
                ) {
                    McpTrustMode.entries.forEach { mode ->
                        val selected = trustMode == mode
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) palette.primaryAction else palette.surfaceContainer)
                                .clickable { trustMode = mode }
                                .padding(vertical = 8.dp)
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) palette.onPrimaryAction else palette.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && url.isNotBlank(),
                onClick = { onSave(name.trim(), url.trim(), token.trim(), trustMode) }
            ) { Text("Ekle") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } }
    )
}

@Composable
internal fun AddSkillDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var instruction by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Yeni Skill Ekle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Skill Adı") }, singleLine = true)
                OutlinedTextField(value = instruction, onValueChange = { instruction = it }, label = { Text("Talimat") }, minLines = 3)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && instruction.isNotBlank(), onClick = { onSave(name.trim(), instruction.trim()) }) {
                Text("Ekle")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } }
    )
}
