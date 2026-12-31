package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Menu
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.BrandIcon
import com.titaniumai.app.components.resolveMcpBrand
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.McpCatalog
import com.titaniumai.app.data.McpCatalogEntry
import com.titaniumai.app.data.McpServerConfig
import com.titaniumai.app.data.SkillItem
import com.titaniumai.app.ui.LocalTitaniumPalette

private enum class McpTab(val label: String) {
    CATALOG("MCP Katalog"),
    INSTALLED("Ekli MCP"),
    SKILLS("Skills")
}

@Composable
fun McpSkillsScreen(
    controller: ChatController,
    onOpenDrawer: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val servers by controller.mcpServers.collectAsState()
    val skills by controller.skills.collectAsState()
    var activeTab by remember { mutableStateOf(McpTab.CATALOG) }
    var showAddMcp by remember { mutableStateOf(false) }
    var showAddSkill by remember { mutableStateOf(false) }

    val installedUrls = remember(servers) { servers.map { it.endpointUrl.trimEnd('/') }.toSet() }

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
                text = "MCP & Skills",
                style = MaterialTheme.typography.titleMedium,
                color = palette.onBackground,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
            )
            IconButton(
                onClick = {
                    if (activeTab == McpTab.SKILLS) showAddSkill = true else showAddMcp = true
                }
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Özel Ekle", tint = palette.onBackground)
            }
        }

        // 3-tab segmented switcher: MCP Katalog | Ekli MCP | Skills
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surfaceContainer)
                .border(1.dp, palette.outlineVariant, RoundedCornerShape(14.dp))
                .padding(4.dp)
        ) {
            McpTab.entries.forEach { tab ->
                val selected = activeTab == tab
                val label = if (tab == McpTab.INSTALLED && servers.isNotEmpty()) {
                    "${tab.label} (${servers.size})"
                } else {
                    tab.label
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) palette.primaryAction else palette.surfaceContainer)
                        .clickable { activeTab = tab }
                        .padding(vertical = 9.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) palette.onPrimaryAction else palette.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        when (activeTab) {
            McpTab.CATALOG -> McpCatalogList(
                installedUrls = installedUrls,
                onInstall = { entry ->
                    controller.upsertMcpServer(
                        McpServerConfig(
                            id = entry.id,
                            name = entry.name,
                            endpointUrl = entry.endpointUrl,
                            enabled = true
                        )
                    )
                }
            )
            McpTab.INSTALLED -> InstalledMcpList(
                servers = servers,
                onToggle = { server, enabled -> controller.upsertMcpServer(server.copy(enabled = enabled)) },
                onDelete = { controller.deleteMcpServer(it) }
            )
            McpTab.SKILLS -> SkillsList(
                skills = skills,
                onToggle = { skill, enabled -> controller.upsertSkill(skill.copy(enabled = enabled)) },
                onDelete = { controller.deleteSkill(it) }
            )
        }
    }

    if (showAddMcp) {
        AddMcpDialog(
            onDismiss = { showAddMcp = false },
            onSave = { name, url ->
                controller.upsertMcpServer(McpServerConfig(name = name, endpointUrl = url))
                activeTab = McpTab.INSTALLED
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
private fun McpCatalogList(
    installedUrls: Set<String>,
    onInstall: (McpCatalogEntry) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(McpCatalog.entries, key = { it.id }) { entry ->
            val installed = entry.endpointUrl.trimEnd('/') in installedUrls
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surfaceContainer)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                BrandIcon(brand = resolveMcpBrand(entry.name, entry.endpointUrl), size = 22.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(entry.name, style = MaterialTheme.typography.bodyLarge, color = palette.onBackground)
                        Text(entry.authBadge, style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
                    }
                    Text(
                        text = entry.description,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (installed) palette.surfaceContainerHigh else palette.primaryAction)
                        .clickable(enabled = !installed) { onInstall(entry) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    if (installed) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Rounded.Check, null, tint = palette.onSurfaceVariant, modifier = Modifier.size(14.dp))
                            Text("Ekli", style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
                        }
                    } else {
                        Text("Ekle", style = MaterialTheme.typography.labelMedium, color = palette.onPrimaryAction)
                    }
                }
            }
        }
    }
}

@Composable
private fun InstalledMcpList(
    servers: List<McpServerConfig>,
    onToggle: (McpServerConfig, Boolean) -> Unit,
    onDelete: (String) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (servers.isEmpty()) {
            item {
                Text(
                    text = "Henüz ekli MCP sunucusu yok. MCP Katalog sekmesinden tek dokunuşla ekleyebilir veya sağ üstteki + ile özel sunucu tanımlayabilirsiniz.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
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
                    BrandIcon(brand = resolveMcpBrand(server.name, server.endpointUrl), size = 22.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(server.name, style = MaterialTheme.typography.bodyLarge, color = palette.onBackground)
                        Text(
                            text = server.endpointUrl,
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Switch(checked = server.enabled, onCheckedChange = { onToggle(server, it) })
                    IconButton(onClick = { onDelete(server.id) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Sil", tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SkillsList(
    skills: List<SkillItem>,
    onToggle: (SkillItem, Boolean) -> Unit,
    onDelete: (String) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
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
                Switch(checked = skill.enabled, onCheckedChange = { onToggle(skill, it) })
                IconButton(onClick = { onDelete(skill.id) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Sil", tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
