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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.ai.McpDiscoveryResult
import com.titaniumai.app.components.BrandIcon
import com.titaniumai.app.components.resolveMcpBrand
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.McpServerConfig
import com.titaniumai.app.data.McpTrustMode
import com.titaniumai.app.ui.LocalTitaniumPalette
import kotlinx.coroutines.launch

@Composable
internal fun InstalledMcpList(
    servers: List<McpServerConfig>,
    controller: ChatController,
    onToggle: (McpServerConfig, Boolean) -> Unit,
    onTrustChange: (McpServerConfig, McpTrustMode) -> Unit,
    onDelete: (String) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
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
                InstalledMcpServerCard(
                    server = server,
                    controller = controller,
                    onToggle = { onToggle(server, it) },
                    onTrustChange = { onTrustChange(server, it) },
                    onDelete = { onDelete(server.id) }
                )
            }
        }
    }
}

@Composable
private fun InstalledMcpServerCard(
    server: McpServerConfig,
    controller: ChatController,
    onToggle: (Boolean) -> Unit,
    onTrustChange: (McpTrustMode) -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val scope = rememberCoroutineScope()
    var showTokenEditor by remember(server.id) { mutableStateOf(false) }
    var tokenDraft by remember(server.id) { mutableStateOf(controller.getMcpToken(server.id)) }
    var hasToken by remember(server.id) { mutableStateOf(controller.hasMcpToken(server.id)) }
    var discovering by remember(server.id) { mutableStateOf(false) }
    var discoveryResult by remember(server.id) { mutableStateOf<McpDiscoveryResult?>(null) }

    val successColor = if (palette.isDark) Color(0xFF81C784) else Color(0xFF2E7D32)
    val badgeText = if (server.discoveredToolCount > 0) "${server.discoveredToolCount} araç" else "Keşfedilmedi"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surfaceContainer)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            BrandIcon(brand = resolveMcpBrand(server.name, server.endpointUrl), size = 22.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = server.name,
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (server.discoveredToolCount > 0) successColor else palette.onSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.surfaceContainerHigh)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = server.endpointUrl,
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(checked = server.enabled, onCheckedChange = onToggle)
            IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.DeleteOutline, "Sil", tint = palette.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, palette.outlineVariant, RoundedCornerShape(10.dp))
                .padding(3.dp)
        ) {
            McpTrustMode.entries.forEach { mode ->
                val selected = server.trustMode == mode
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) palette.primaryAction else palette.surfaceContainer)
                        .clickable { onTrustChange(mode) }
                        .padding(vertical = 7.dp)
                ) {
                    Text(
                        text = mode.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) palette.onPrimaryAction else palette.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.surfaceContainerHigh)
                    .clickable { showTokenEditor = !showTokenEditor }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Outlined.Key, null, tint = palette.onSurfaceVariant, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (hasToken) "Token Kayıtlı" else "Bearer Token",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onBackground
                )
            }

            OutlinedButton(
                enabled = !discovering,
                onClick = {
                    discovering = true
                    discoveryResult = null
                    scope.launch {
                        val res = controller.discoverMcpServer(
                            server = server,
                            tokenOverride = if (showTokenEditor) tokenDraft else null
                        )
                        hasToken = controller.hasMcpToken(server.id)
                        discoveryResult = res
                        discovering = false
                    }
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (discovering) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                } else {
                    Icon(Icons.Rounded.Refresh, null, tint = palette.onBackground, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = if (server.discoveredToolCount > 0) "Araçları Yenile" else "Bağlan & Keşfet",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (showTokenEditor) {
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = tokenDraft,
                onValueChange = { tokenDraft = it },
                label = { Text("Bearer Token (Keystore şifreli)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = {
                    controller.saveMcpToken(server.id, tokenDraft)
                    hasToken = tokenDraft.isNotBlank()
                    showTokenEditor = false
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primaryAction,
                    contentColor = palette.onPrimaryAction
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.align(Alignment.End)
            ) {
                Text("Token Kaydet")
            }
        }

        discoveryResult?.let { res ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = res.message,
                style = MaterialTheme.typography.labelMedium,
                color = if (res.success) successColor else palette.errorText
            )
            if (res.success && res.tools.isNotEmpty()) {
                val names = res.tools.take(8).joinToString(", ") { it.remoteName }
                val suffix = if (res.tools.size > 8) " (+${res.tools.size - 8})" else ""
                Text(
                    text = "Araçlar: $names$suffix",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}
