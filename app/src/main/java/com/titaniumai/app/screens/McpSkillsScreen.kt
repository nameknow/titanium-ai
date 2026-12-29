package com.titaniumai.app.screens

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import com.titaniumai.app.data.McpServerConfig
import com.titaniumai.app.data.SkillItem
import com.titaniumai.app.ui.LocalTitaniumPalette

@Composable
fun McpSkillsScreen(
    controller: ChatController,
    onOpenDrawer: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val servers by controller.mcpServers.collectAsState()
    val skills by controller.skills.collectAsState()
    var showAddMcp by remember { mutableStateOf(false) }
    var showAddSkill by remember { mutableStateOf(false) }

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
            IconButton(onClick = onOpenDrawer) {
                Icon(Icons.Rounded.Menu, contentDescription = "Menü", tint = palette.onBackground)
            }
            Text(
                text = "MCP & Skills",
                style = MaterialTheme.typography.titleMedium,
                color = palette.onBackground,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                SectionHeader("MCP Sunucuları", onAdd = { showAddMcp = true })
            }
            if (servers.isEmpty()) {
                item {
                    Text(
                        text = "Henüz MCP sunucusu eklenmedi.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onSurfaceVariant
                    )
                }
            } else {
                items(servers, key = { it.id }) { server ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.surfaceContainer)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(server.name, style = MaterialTheme.typography.bodyLarge, color = palette.onBackground)
                            Text(server.endpointUrl, style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
                        }
                        Switch(
                            checked = server.enabled,
                            onCheckedChange = { controller.upsertMcpServer(server.copy(enabled = it)) }
                        )
                        IconButton(onClick = { controller.deleteMcpServer(server.id) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Sil", tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = palette.outlineVariant)
                Spacer(modifier = Modifier.height(6.dp))
                SectionHeader("Skills (Beceriler)", onAdd = { showAddSkill = true })
            }

            items(skills, key = { it.id }) { skill ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surfaceContainer)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(skill.name, style = MaterialTheme.typography.bodyLarge, color = palette.onBackground)
                        Text(skill.instruction, style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
                    }
                    Switch(
                        checked = skill.enabled,
                        onCheckedChange = { controller.upsertSkill(skill.copy(enabled = it)) }
                    )
                    IconButton(onClick = { controller.deleteSkill(skill.id) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Sil", tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }

    if (showAddMcp) {
        AddMcpDialog(
            onDismiss = { showAddMcp = false },
            onSave = { name, url ->
                controller.upsertMcpServer(McpServerConfig(name = name, endpointUrl = url))
                showAddMcp = false
            }
        )
    }

    if (showAddSkill) {
        AddSkillDialog(
            onDismiss = { showAddSkill = false },
            onSave = { name, instruction ->
                controller.upsertSkill(SkillItem(name = name, instruction = instruction))
                showAddSkill = false
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String, onAdd: () -> Unit) {
    val palette = LocalTitaniumPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = palette.onBackground)
        IconButton(onClick = onAdd, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Rounded.Add, contentDescription = "$title ekle", tint = palette.onBackground)
        }
    }
}

@Composable
private fun AddMcpDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("MCP Sunucusu Ekle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Ad") }, singleLine = true)
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Sunucu URL (https://...)") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && url.isNotBlank(), onClick = { onSave(name.trim(), url.trim()) }) {
                Text("Ekle")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } }
    )
}

@Composable
private fun AddSkillDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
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
