package com.titaniumai.app.screens

import android.app.Activity
import android.view.WindowManager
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.BrandKey
import com.titaniumai.app.components.TitaniumTonalButton
import com.titaniumai.app.components.resolveProviderBrand
import com.titaniumai.app.data.KeystoreVault
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.SecretReadStatus
import com.titaniumai.app.ui.LocalTitaniumPalette

internal sealed interface ApiEditorTarget {
    data class Provider(val provider: ProviderId) : ApiEditorTarget
    data object GitHub : ApiEditorTarget
    data object WebSearch : ApiEditorTarget
}

@Composable
fun ApiScreen(
    vault: KeystoreVault,
    onOpenDrawer: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val view = LocalView.current
    var refreshTick by remember { mutableIntStateOf(0) }
    var showAddPicker by remember { mutableStateOf(false) }
    var activeEditor by remember { mutableStateOf<ApiEditorTarget?>(null) }

    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val hadSecure = window != null && (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        if (window != null && !hadSecure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            if (window != null && !hadSecure) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    val failedLabels = remember(refreshTick) { vault.listDecryptFailureLabels() }
    val connectedProviders = remember(refreshTick) {
        ProviderId.entries.filter { provider ->
            if (provider.requiresApiKey) {
                vault.readApiKeyStatus(provider) !is SecretReadStatus.Missing
            } else {
                vault.hasCustomBaseUrl(provider)
            }
        }
    }
    val hasGitHub = remember(refreshTick) { vault.readGitHubTokenStatus() !is SecretReadStatus.Missing }
    val hasWebSearch = remember(refreshTick) {
        vault.readBraveKeyStatus() !is SecretReadStatus.Missing ||
            vault.readTavilyKeyStatus() !is SecretReadStatus.Missing
    }
    val hasAnyConnected = connectedProviders.isNotEmpty() || hasGitHub || hasWebSearch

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
            IconButton(onClick = onOpenDrawer, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Menu, contentDescription = "Menü", tint = palette.onBackground)
            }
            Text(
                text = "API Anahtarları",
                style = MaterialTheme.typography.titleMedium,
                color = palette.onBackground,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
            )
            IconButton(onClick = { showAddPicker = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = "API Ekle", tint = palette.onBackground)
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "vault_note") {
                Text(
                    text = "Anahtarlar cihazda Android Keystore (AES-256-GCM) ile şifrelenir. Ekran görüntüsü koruması etkindir.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant
                )
            }

            if (failedLabels.isNotEmpty()) {
                item(key = "keystore_decrypt_warning") {
                    Text(
                        text = "Şifre çözme uyarısı: ${failedLabels.joinToString(", ")} çözülemedi. İlgili satıra dokunup anahtarı yeniden kaydedin.",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.errorText,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.surfaceContainerHigh)
                            .padding(12.dp)
                    )
                }
            }

            if (!hasAnyConnected) {
                item(key = "empty_api_state") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(palette.surfaceContainer)
                            .padding(18.dp)
                    ) {
                        Text(
                            text = "Henüz bağlı API yok",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.onBackground
                        )
                        Text(
                            text = "Sağ üstteki + düğmesiyle OpenRouter, Gemini, Anthropic, OpenAI veya yerel Ollama ekleyebilirsiniz.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        TitaniumTonalButton(
                            label = "API Ekle",
                            onClick = { showAddPicker = true },
                            leading = {
                                Icon(Icons.Rounded.Add, null, tint = palette.onBackground, modifier = Modifier.size(18.dp))
                            }
                        )
                    }
                }
            } else {
                if (connectedProviders.isNotEmpty()) {
                    item(key = "hdr_providers") {
                        Text(
                            text = "Bağlı Sağlayıcılar",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                        )
                    }
                    items(connectedProviders, key = { it.name }) { provider ->
                        val status = vault.readApiKeyStatus(provider)
                        val isErr = status is SecretReadStatus.DecryptFailed
                        val subtitle = when {
                            isErr -> "Çözülemedi — yeniden girin"
                            !provider.requiresApiKey -> vault.getBaseUrl(provider).ifBlank { "Yerel" }
                            vault.hasCustomBaseUrl(provider) -> "Kayıtlı · Özel URL"
                            else -> "Kayıtlı"
                        }
                        ConnectedApiRow(
                            brand = resolveProviderBrand(provider),
                            title = provider.displayName,
                            statusText = subtitle,
                            isError = isErr,
                            onClick = { activeEditor = ApiEditorTarget.Provider(provider) }
                        )
                    }
                }

                if (hasGitHub || hasWebSearch) {
                    item(key = "hdr_integrations") {
                        Text(
                            text = "Araç ve Arama Anahtarları",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                        )
                    }
                    if (hasWebSearch) {
                        item(key = "row_web_search") {
                            val braveErr = vault.readBraveKeyStatus() is SecretReadStatus.DecryptFailed
                            val tavilyErr = vault.readTavilyKeyStatus() is SecretReadStatus.DecryptFailed
                            val parts = buildList {
                                if (vault.hasTavilyApiKey()) add("Tavily")
                                if (vault.hasBraveApiKey()) add("Brave")
                            }
                            ConnectedApiRow(
                                brand = BrandKey.TAVILY,
                                title = "Web Arama API",
                                statusText = when {
                                    braveErr || tavilyErr -> "Çözülemedi — yeniden girin"
                                    parts.isNotEmpty() -> parts.joinToString(" · ")
                                    else -> "Kayıtlı"
                                },
                                isError = braveErr || tavilyErr,
                                onClick = { activeEditor = ApiEditorTarget.WebSearch }
                            )
                        }
                    }
                    if (hasGitHub) {
                        item(key = "row_github") {
                            val ghErr = vault.readGitHubTokenStatus() is SecretReadStatus.DecryptFailed
                            ConnectedApiRow(
                                brand = BrandKey.GITHUB,
                                title = "GitHub Repo Token",
                                statusText = if (ghErr) "Çözülemedi — yeniden girin" else "Kayıtlı",
                                isError = ghErr,
                                onClick = { activeEditor = ApiEditorTarget.GitHub }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddPicker) {
        AddApiPickerSheet(
            vault = vault,
            onDismiss = { showAddPicker = false },
            onSelect = { target ->
                showAddPicker = false
                activeEditor = target
            }
        )
    }

    when (val target = activeEditor) {
        is ApiEditorTarget.Provider -> ProviderConfigSheet(
            provider = target.provider,
            vault = vault,
            onDismiss = { activeEditor = null },
            onSaved = {
                refreshTick++
                activeEditor = null
            }
        )
        ApiEditorTarget.GitHub -> GitHubConfigSheet(
            vault = vault,
            onDismiss = { activeEditor = null },
            onSaved = {
                refreshTick++
                activeEditor = null
            }
        )
        ApiEditorTarget.WebSearch -> WebSearchConfigSheet(
            vault = vault,
            onDismiss = { activeEditor = null },
            onSaved = {
                refreshTick++
                activeEditor = null
            }
        )
        null -> Unit
    }
}
