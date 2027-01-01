package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import com.titaniumai.app.components.BrandIcon
import com.titaniumai.app.components.BrandKey
import com.titaniumai.app.components.TitaniumSheetActions
import com.titaniumai.app.components.TitaniumSheetSurface
import com.titaniumai.app.components.TitaniumTextField
import com.titaniumai.app.components.resolveProviderBrand
import com.titaniumai.app.data.KeystoreVault
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.ui.LocalTitaniumPalette

@Composable
internal fun AddApiPickerSheet(
    vault: KeystoreVault,
    onDismiss: () -> Unit,
    onSelect: (ApiEditorTarget) -> Unit
) {
    TitaniumSheetSurface(
        title = "API Ekle",
        subtitle = "Yapılandırmak istediğiniz sağlayıcı veya aracı seçin.",
        onDismiss = onDismiss,
        scrollable = false
    ) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
        ) {
            items(ProviderId.entries, key = { it.name }) { provider ->
                val connected = if (provider.requiresApiKey) {
                    vault.hasApiKey(provider)
                } else {
                    vault.hasCustomBaseUrl(provider)
                }
                PickerOptionRow(
                    brand = resolveProviderBrand(provider),
                    title = provider.displayName,
                    badge = if (connected) "Bağlı" else null,
                    onClick = { onSelect(ApiEditorTarget.Provider(provider)) }
                )
            }
            item(key = "pick_web_search") {
                val connected = vault.hasBraveApiKey() || vault.hasTavilyApiKey()
                PickerOptionRow(
                    brand = BrandKey.TAVILY,
                    title = "Web Arama API (Brave / Tavily)",
                    badge = if (connected) "Bağlı" else null,
                    onClick = { onSelect(ApiEditorTarget.WebSearch) }
                )
            }
            item(key = "pick_github") {
                PickerOptionRow(
                    brand = BrandKey.GITHUB,
                    title = "GitHub Repo Token (PAT)",
                    badge = if (vault.hasGitHubToken()) "Bağlı" else null,
                    onClick = { onSelect(ApiEditorTarget.GitHub) }
                )
            }
        }
    }
}

@Composable
private fun PickerOptionRow(
    brand: BrandKey,
    title: String,
    badge: String?,
    onClick: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 11.dp)
    ) {
        BrandIcon(brand = brand, size = 19.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!badge.isNullOrBlank()) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelMedium,
                color = palette.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.surfaceContainerHigh)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
internal fun GitHubConfigSheet(
    vault: KeystoreVault,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    var token by remember { mutableStateOf(vault.getGitHubToken()) }

    TitaniumSheetSurface(
        title = "GitHub Repo Token",
        subtitle = "Özel (private) GitHub repolarını sohbette incelemek için PAT ekleyin. Açık repolar anahtarsız çalışır.",
        onDismiss = onDismiss
    ) {
        TitaniumTextField(
            value = token,
            onValueChange = { token = it },
            label = "GitHub PAT",
            placeholder = "ghp_... / github_pat_...",
            isSecret = true
        )
        TitaniumSheetActions(
            confirmLabel = "Kaydet",
            onCancel = onDismiss,
            onConfirm = {
                vault.saveGitHubToken(token)
                onSaved()
            }
        )
    }
}

@Composable
internal fun WebSearchConfigSheet(
    vault: KeystoreVault,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    var braveKey by remember { mutableStateOf(vault.getBraveApiKey()) }
    var tavilyKey by remember { mutableStateOf(vault.getTavilyApiKey()) }

    TitaniumSheetSurface(
        title = "Web Arama API",
        subtitle = "Brave veya Tavily anahtarı ekliyse web araması öncelikle bu API'leri kullanır; boşsa DuckDuckGo yedek çalışır.",
        onDismiss = onDismiss
    ) {
        TitaniumTextField(
            value = tavilyKey,
            onValueChange = { tavilyKey = it },
            label = "Tavily API Anahtarı",
            placeholder = "tvly-...",
            isSecret = true
        )
        TitaniumTextField(
            value = braveKey,
            onValueChange = { braveKey = it },
            label = "Brave Search API Anahtarı",
            placeholder = "BSA...",
            isSecret = true
        )
        TitaniumSheetActions(
            confirmLabel = "Kaydet",
            onCancel = onDismiss,
            onConfirm = {
                vault.saveTavilyApiKey(tavilyKey)
                vault.saveBraveApiKey(braveKey)
                onSaved()
            }
        )
    }
}
