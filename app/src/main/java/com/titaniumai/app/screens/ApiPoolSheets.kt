package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Add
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.TitaniumTextField
import com.titaniumai.app.components.TitaniumTonalButton
import com.titaniumai.app.data.ApiKeyEntry
import com.titaniumai.app.data.KeyRotationPool
import com.titaniumai.app.data.KeystoreVault
import com.titaniumai.app.data.ModelApiBinding
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.SecretReadStatus
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder

internal sealed interface ApiEditorTarget {
    data class Provider(val provider: ProviderId) : ApiEditorTarget
    data object GitHub : ApiEditorTarget
    data object WebSearch : ApiEditorTarget
}

internal data class ConnectedProviderUi(
    val provider: ProviderId,
    val statusText: String,
    val isError: Boolean
)

internal data class ApiScreenState(
    val loaded: Boolean = false,
    val failedLabels: List<String> = emptyList(),
    val connectedProviders: List<ConnectedProviderUi> = emptyList(),
    val connectedProviderIds: Set<ProviderId> = emptySet(),
    val bindings: List<ModelApiBinding> = emptyList(),
    val hasGitHub: Boolean = false,
    val gitHubError: Boolean = false,
    val hasWebSearch: Boolean = false,
    val webSearchStatus: String = "Kayıtlı",
    val webSearchError: Boolean = false
) {
    val hasAnyConnected: Boolean get() = connectedProviders.isNotEmpty() || hasGitHub || hasWebSearch
}

internal fun loadApiScreenState(vault: KeystoreVault): ApiScreenState {
    val failedLabels = vault.listDecryptFailureLabels()
    val providers = mutableListOf<ConnectedProviderUi>()
    val providerIds = mutableSetOf<ProviderId>()
    ProviderId.entries.forEach { provider ->
        val pool = vault.getApiKeyPool(provider)
        val activePoolCount = pool.count { it.enabled && it.apiKey.isNotBlank() }
        val status = if (provider.requiresApiKey) vault.readApiKeyStatus(provider) else null
        val isConnected = if (provider.requiresApiKey) {
            activePoolCount > 0 || status !is SecretReadStatus.Missing
        } else {
            vault.hasCustomBaseUrl(provider)
        }
        if (isConnected) {
            providerIds.add(provider)
            val isErr = status is SecretReadStatus.DecryptFailed && activePoolCount == 0
            val subtitle = when {
                isErr -> "Çözülemedi — yeniden girin"
                !provider.requiresApiKey -> vault.getBaseUrl(provider).ifBlank { "Yerel" }
                activePoolCount > 1 -> "$activePoolCount anahtarlı havuz"
                vault.hasCustomBaseUrl(provider) -> "1 anahtar · Özel URL"
                else -> "Kayıtlı"
            }
            providers.add(ConnectedProviderUi(provider, subtitle, isErr))
        }
    }
    val ghStatus = vault.readGitHubTokenStatus()
    val braveStatus = vault.readBraveKeyStatus()
    val tavilyStatus = vault.readTavilyKeyStatus()
    val webErr = braveStatus is SecretReadStatus.DecryptFailed || tavilyStatus is SecretReadStatus.DecryptFailed
    val webParts = buildList {
        if (tavilyStatus is SecretReadStatus.Ok) add("Tavily")
        if (braveStatus is SecretReadStatus.Ok) add("Brave")
    }
    return ApiScreenState(
        loaded = true,
        failedLabels = failedLabels,
        connectedProviders = providers,
        connectedProviderIds = providerIds,
        bindings = vault.listModelApiBindings(),
        hasGitHub = ghStatus !is SecretReadStatus.Missing,
        gitHubError = ghStatus is SecretReadStatus.DecryptFailed,
        hasWebSearch = braveStatus !is SecretReadStatus.Missing || tavilyStatus !is SecretReadStatus.Missing,
        webSearchStatus = when {
            webErr -> "Çözülemedi — yeniden girin"
            webParts.isNotEmpty() -> webParts.joinToString(" · ")
            else -> "Kayıtlı"
        },
        webSearchError = webErr
    )
}

@Composable
internal fun ProviderKeyPoolSection(
    provider: ProviderId,
    pool: List<ApiKeyEntry>,
    onAddKey: (label: String, key: String) -> Unit,
    onToggleKey: (keyId: String, enabled: Boolean) -> Unit,
    onRemoveKey: (keyId: String) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    var showAddForm by remember(provider) { mutableStateOf(false) }
    var newLabel by remember(provider) { mutableStateOf("") }
    var newKey by remember(provider) { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Çoklu API Havuzu (${pool.count { it.enabled }}/${pool.size} aktif)",
            style = MaterialTheme.typography.labelMedium,
            color = palette.onSurfaceVariant
        )
        Text(
            text = "429/402/401 kota veya limit hatasında havuzdaki sıradaki aktif anahtara otomatik geçilir.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.onSurfaceVariant
        )

        pool.forEach { entry ->
            val cooldownSec = KeyRotationPool.remainingCooldownSeconds(entry.id)
            val errLabel = KeyRotationPool.lastErrorLabel(entry.id)
            val shape = RoundedCornerShape(12.dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(shape)
                    .background(palette.surfaceContainerHigh)
                    .titaniumCardBorder(palette, shape)
                    .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.label.ifBlank { "Anahtar" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val statusLine = when {
                        cooldownSec > 0 -> "Dinlenmede (${cooldownSec}s)${if (errLabel.isNotBlank()) " · $errLabel" else ""}"
                        !entry.enabled -> "Devre dışı"
                        else -> maskApiKey(entry.apiKey)
                    }
                    Text(
                        text = statusLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (cooldownSec > 0) palette.errorText else palette.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(checked = entry.enabled, onCheckedChange = { onToggleKey(entry.id, it) })
                IconButton(onClick = { onRemoveKey(entry.id) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.DeleteOutline, "${entry.label} sil", tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
        }

        if (showAddForm) {
            TitaniumTextField(
                value = newLabel,
                onValueChange = { newLabel = it },
                label = "Anahtar Etiketi (İsteğe bağlı)",
                placeholder = "ör. Yedek Hesap #2"
            )
            TitaniumTextField(
                value = newKey,
                onValueChange = { newKey = it },
                label = "Yeni API Anahtarı",
                placeholder = provider.keyHint,
                isSecret = true
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                TitaniumTonalButton(
                    label = "İptal",
                    onClick = { showAddForm = false; newLabel = ""; newKey = "" },
                    modifier = Modifier.weight(1f)
                )
                TitaniumTonalButton(
                    label = "Havuza Ekle",
                    enabled = newKey.isNotBlank(),
                    onClick = {
                        onAddKey(newLabel.trim(), newKey.trim())
                        newLabel = ""
                        newKey = ""
                        showAddForm = false
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            TitaniumTonalButton(
                label = "Havuza Yedek Anahtar Ekle",
                onClick = { showAddForm = true },
                leading = { Icon(Icons.Rounded.Add, null, tint = palette.onBackground, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun maskApiKey(key: String): String {
    val clean = key.trim()
    if (clean.length <= 8) return "••••••••"
    return "${clean.take(4)}••••${clean.takeLast(4)}"
}
