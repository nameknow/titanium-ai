package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.ai.McpDiscoveryResult
import com.titaniumai.app.components.BrandIcon
import com.titaniumai.app.components.ConfirmDestructiveDialog
import com.titaniumai.app.components.LocalTitaniumFeedback
import com.titaniumai.app.components.SecureScreenEffect
import com.titaniumai.app.components.TitaniumSegmentedRow
import com.titaniumai.app.components.TitaniumTextField
import com.titaniumai.app.components.TitaniumTonalButton
import com.titaniumai.app.components.resolveMcpBrand
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.McpServerConfig
import com.titaniumai.app.data.McpTrustMode
import com.titaniumai.app.ui.LocalTitaniumPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun InstalledMcpList(
    servers: List<McpServerConfig>,
    controller: ChatController,
    autoDiscoverServerId: String?,
    onAutoDiscoverHandled: () -> Unit,
    onToggle: (McpServerConfig, Boolean) -> Unit,
    onTrustChange: (McpServerConfig, McpTrustMode) -> Unit,
    onDelete: (String) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (servers.isEmpty()) {
            item {
                Text(
                    text = "Henüz ekli MCP sunucusu yok. 'MCP Katalog' sekmesinden tek dokunuşla ekleyebilirsiniz.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
        } else {
            items(servers, key = { it.id }) { server ->
                InstalledMcpServerCard(
                    server = server,
                    controller = controller,
                    shouldAutoDiscover = server.id == autoDiscoverServerId,
                    onAutoDiscoverHandled = onAutoDiscoverHandled,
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
    shouldAutoDiscover: Boolean,
    onAutoDiscoverHandled: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onTrustChange: (McpTrustMode) -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val feedback = LocalTitaniumFeedback.current
    val scope = rememberCoroutineScope()
    var showTokenEditor by remember(server.id) { mutableStateOf(false) }
    var tokenDraft by remember(server.id) { mutableStateOf("") }
    var hasToken by remember(server.id) { mutableStateOf(false) }
    var discovering by remember(server.id) { mutableStateOf(false) }
    var discoveryResult by remember(server.id) { mutableStateOf<McpDiscoveryResult?>(null) }
    var confirmDelete by remember(server.id) { mutableStateOf(false) }
    var confirmTrust by remember(server.id) { mutableStateOf(false) }

    SecureScreenEffect(enabled = showTokenEditor)

    LaunchedEffect(server.id) {
        val (loadedToken, loadedHas) = withContext(Dispatchers.IO) {
            controller.getMcpToken(server.id) to controller.hasMcpToken(server.id)
        }
        tokenDraft = loadedToken
        hasToken = loadedHas
    }

    LaunchedEffect(shouldAutoDiscover, server.id) {
        if (shouldAutoDiscover) {
            onAutoDiscoverHandled()
            discovering = true
            discoveryResult = null
            discoveryResult = controller.discoverMcpServer(server)
            discovering = false
        }
    }

    val successColor = if (palette.isDark) Color(0xFF81C784) else Color(0xFF2E7D32)
    val needsToken = discoveryResult?.let { res ->
        !res.success && (
            res.message.contains("401") ||
                res.message.contains("403") ||
                res.message.contains("unauthorized", ignoreCase = true) ||
                res.message.contains("token", ignoreCase = true) ||
                res.message.contains("yetki", ignoreCase = true)
            )
    } == true

    val statusSummary = buildString {
        when {
            discovering -> append("Bağlanıyor...")
            needsToken -> append("Token gerekli")
            discoveryResult?.success == false -> append("Hata")
            server.discoveredToolCount > 0 -> append("${server.discoveredToolCount} araç")
            else -> append("Henüz keşfedilmedi")
        }
        if (hasToken) append(" · Token kayıtlı")
    }
    val shape = RoundedCornerShape(16.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.surfaceContainer)
            .then(
                if (!palette.isDark) Modifier.border(1.dp, palette.outlineVariant, shape)
                else Modifier
            )
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            BrandIcon(brand = resolveMcpBrand(server.name, server.endpointUrl), size = 20.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(server.name, style = MaterialTheme.typography.bodyLarge, color = palette.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(server.endpointUrl, style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = statusSummary,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (needsToken || discoveryResult?.success == false) palette.errorText else palette.onSurfaceVariant.copy(alpha = 0.85f)
                )
            }
            Switch(checked = server.enabled, onCheckedChange = onToggle)
            IconButton(onClick = { confirmDelete = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.DeleteOutline, "${server.name} sil", tint = palette.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        TitaniumSegmentedRow(
            options = McpTrustMode.entries,
            selected = server.trustMode,
            labelOf = { it.label },
            onSelect = { next ->
                if (next == McpTrustMode.TRUSTED && server.trustMode != McpTrustMode.TRUSTED) {
                    confirmTrust = true
                } else {
                    onTrustChange(next)
                }
            }
        )

        if (showTokenEditor) {
            Spacer(modifier = Modifier.height(10.dp))
            TitaniumTextField(
                value = tokenDraft,
                onValueChange = { tokenDraft = it },
                label = "Bearer Token",
                placeholder = "İsteğe bağlı — Keystore ile şifrelenir",
                isSecret = true
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = {
                    val toSave = tokenDraft
                    scope.launch {
                        withContext(Dispatchers.IO) { controller.saveMcpToken(server.id, toSave) }
                        hasToken = toSave.isNotBlank()
                        showTokenEditor = false
                        feedback.showInfo("Bearer token kaydedildi")
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.primaryAction, contentColor = palette.onPrimaryAction),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp)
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
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            TitaniumTonalButton(
                label = if (hasToken) "Token" else "Token Ekle",
                onClick = { showTokenEditor = !showTokenEditor },
                leading = { Icon(Icons.Outlined.Key, null, tint = palette.onBackground, modifier = Modifier.size(16.dp)) }
            )
            TitaniumTonalButton(
                label = if (server.discoveredToolCount > 0) "Araçları Yenile" else "Bağlan & Keşfet",
                enabled = !discovering,
                onClick = {
                    discovering = true
                    discoveryResult = null
                    scope.launch {
                        discoveryResult = controller.discoverMcpServer(server)
                        discovering = false
                    }
                },
                leading = {
                    if (discovering) CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Rounded.Refresh, null, tint = palette.onBackground, modifier = Modifier.size(16.dp))
                },
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (confirmTrust) {
        ConfirmDestructiveDialog(
            title = "${server.name} güvenilsin mi?",
            message = "Bu sunucudaki tüm araçlar bundan sonra onay sorulmadan otomatik çalıştırılacak. İstediğin zaman 'Her zaman sor' moduna dönebilirsin.",
            confirmLabel = "Evet, Güven",
            onDismiss = { confirmTrust = false },
            onConfirm = {
                confirmTrust = false
                onTrustChange(McpTrustMode.TRUSTED)
                feedback.showInfo("${server.name} güvenilen olarak ayarlandı", haptic = true)
            }
        )
    }

    if (confirmDelete) {
        ConfirmDestructiveDialog(
            title = "${server.name} silinsin mi?",
            message = "Sunucu ve kayıtlı Bearer token kalıcı olarak silinecek.",
            confirmLabel = "Sil",
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                onDelete()
                feedback.showInfo("${server.name} silindi", haptic = true)
            }
        )
    }
}
