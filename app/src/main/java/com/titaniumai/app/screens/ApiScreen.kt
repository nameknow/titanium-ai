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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.BrandKey
import com.titaniumai.app.components.EditorialTabItem
import com.titaniumai.app.components.SecureScreenEffect
import com.titaniumai.app.components.TitaniumEditorialTabs
import com.titaniumai.app.components.TitaniumTonalButton
import com.titaniumai.app.components.resolveModelBrand
import com.titaniumai.app.components.resolveProviderBrand
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.KeystoreVault
import com.titaniumai.app.data.ModelApiBinding
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class ApiTab(val label: String) {
    POOLS("Sağlayıcı Havuzları"),
    MODEL_BINDINGS("Modele Özel API")
}

@Composable
fun ApiScreen(
    vault: KeystoreVault,
    controller: ChatController,
    onOpenDrawer: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val customModels by controller.customModels.collectAsState()
    val allModels = remember(customModels) { controller.allModels() }
    var activeTab by remember { mutableStateOf(ApiTab.POOLS) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf(ApiScreenState()) }
    var showAddPicker by remember { mutableStateOf(false) }
    var activeEditor by remember { mutableStateOf<ApiEditorTarget?>(null) }
    var editingBinding by remember { mutableStateOf<ModelApiBinding?>(null) }
    var showNewBinding by remember { mutableStateOf(false) }

    SecureScreenEffect(enabled = true)

    LaunchedEffect(refreshTick) {
        state = withContext(Dispatchers.IO) { loadApiScreenState(vault) }
    }

    val tabs = remember(state.connectedProviders.size, state.bindings.size) {
        listOf(
            EditorialTabItem(ApiTab.POOLS, ApiTab.POOLS.label, state.connectedProviders.size),
            EditorialTabItem(ApiTab.MODEL_BINDINGS, ApiTab.MODEL_BINDINGS.label, state.bindings.size)
        )
    }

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
            IconButton(
                onClick = {
                    if (activeTab == ApiTab.POOLS) showAddPicker = true
                    else showNewBinding = true
                },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Ekle", tint = palette.onBackground)
            }
        }

        TitaniumEditorialTabs(items = tabs, selected = activeTab, onSelect = { activeTab = it }, scrollable = true)

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "vault_note") {
                Text(
                    text = "Anahtarlar cihazda Android Keystore (AES-256-GCM) ile şifrelenir. Ekran görüntüsü koruması etkindir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onSurfaceVariant
                )
            }

            if (!state.loaded) {
                item(key = "loading_state") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(vertical = 12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Anahtar durumu kontrol ediliyor...", style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
                    }
                }
            } else if (activeTab == ApiTab.MODEL_BINDINGS) {
                if (state.bindings.isEmpty()) {
                    item(key = "empty_bindings") {
                        val cardShape = RoundedCornerShape(18.dp)
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(cardShape)
                                .background(palette.surfaceContainer)
                                .titaniumCardBorder(palette, cardShape)
                                .padding(18.dp)
                        ) {
                            Text("Modele özel API yok", style = MaterialTheme.typography.titleMedium, color = palette.onBackground)
                            Text(
                                text = "Belirli bir model için farklı bir API anahtarı veya özel proxy Base URL tanımlayabilirsiniz.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.onSurfaceVariant
                            )
                            TitaniumTonalButton(
                                label = "Modele Özel API Ekle",
                                onClick = { showNewBinding = true },
                                leading = { Icon(Icons.Rounded.Add, null, tint = palette.onBackground, modifier = Modifier.size(18.dp)) }
                            )
                        }
                    }
                } else {
                    items(state.bindings, key = { it.modelUniqueKey }) { binding ->
                        val model = allModels.firstOrNull { it.uniqueKey == binding.modelUniqueKey }
                        val title = model?.displayName ?: binding.modelUniqueKey
                        val sub = buildList {
                            if (binding.label.isNotBlank()) add(binding.label)
                            if (binding.customApiKey.isNotBlank()) add("Özel Anahtar")
                            if (binding.customBaseUrl.isNotBlank()) add(binding.customBaseUrl)
                        }.joinToString(" · ").ifBlank { "Özel API" }
                        ConnectedApiRow(
                            brand = model?.let { resolveModelBrand(it) } ?: BrandKey.GENERIC,
                            title = title,
                            statusText = sub,
                            onClick = { editingBinding = binding }
                        )
                    }
                }
            } else {
                if (state.failedLabels.isNotEmpty()) {
                    item(key = "keystore_decrypt_warning") {
                        Text(
                            text = "Şifre çözme uyarısı: ${state.failedLabels.joinToString(", ")} çözülemedi. İlgili satıra dokunup anahtarı yeniden kaydedin.",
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
                if (!state.hasAnyConnected) {
                    item(key = "empty_api_state") {
                        val cardShape = RoundedCornerShape(18.dp)
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(cardShape)
                                .background(palette.surfaceContainer)
                                .titaniumCardBorder(palette, cardShape)
                                .padding(18.dp)
                        ) {
                            Text("Henüz bağlı API yok", style = MaterialTheme.typography.titleMedium, color = palette.onBackground)
                            Text(
                                text = "Sağ üstteki + düğmesiyle OpenRouter, Gemini, Hugging Face, Cloudflare, Anthropic, OpenAI veya Ollama ekleyebilirsiniz.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            TitaniumTonalButton(
                                label = "API Ekle",
                                onClick = { showAddPicker = true },
                                leading = { Icon(Icons.Rounded.Add, null, tint = palette.onBackground, modifier = Modifier.size(18.dp)) }
                            )
                        }
                    }
                } else {
                    if (state.connectedProviders.isNotEmpty()) {
                        item(key = "hdr_providers") {
                            Text("Sağlayıcı Havuzları", style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, start = 4.dp))
                        }
                        items(state.connectedProviders, key = { it.provider.name }) { item ->
                            ConnectedApiRow(
                                brand = resolveProviderBrand(item.provider),
                                title = item.provider.displayName,
                                statusText = item.statusText,
                                isError = item.isError,
                                onClick = { activeEditor = ApiEditorTarget.Provider(item.provider) }
                            )
                        }
                    }
                    if (state.hasGitHub || state.hasWebSearch) {
                        item(key = "hdr_integrations") {
                            Text("Araç ve Arama Anahtarları", style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
                        }
                        if (state.hasWebSearch) {
                            item(key = "row_web_search") {
                                ConnectedApiRow(
                                    brand = BrandKey.TAVILY,
                                    title = "Web Arama API",
                                    statusText = state.webSearchStatus,
                                    isError = state.webSearchError,
                                    onClick = { activeEditor = ApiEditorTarget.WebSearch }
                                )
                            }
                        }
                        if (state.hasGitHub) {
                            item(key = "row_github") {
                                ConnectedApiRow(
                                    brand = BrandKey.GITHUB,
                                    title = "GitHub Repo Token",
                                    statusText = if (state.gitHubError) "Çözülemedi — yeniden girin" else "Kayıtlı",
                                    isError = state.gitHubError,
                                    onClick = { activeEditor = ApiEditorTarget.GitHub }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddPicker) {
        AddApiPickerSheet(
            state = state,
            onDismiss = { showAddPicker = false },
            onSelect = { target -> showAddPicker = false; activeEditor = target }
        )
    }

    if (showNewBinding || editingBinding != null) {
        ModelApiBindingSheet(
            models = allModels,
            existing = editingBinding,
            vault = vault,
            onDismiss = { showNewBinding = false; editingBinding = null },
            onSaved = { refreshTick++; showNewBinding = false; editingBinding = null }
        )
    }

    when (val target = activeEditor) {
        is ApiEditorTarget.Provider -> ProviderConfigSheet(
            provider = target.provider,
            vault = vault,
            onDismiss = { activeEditor = null },
            onSaved = { refreshTick++; activeEditor = null }
        )
        ApiEditorTarget.GitHub -> GitHubConfigSheet(
            vault = vault,
            onDismiss = { activeEditor = null },
            onSaved = { refreshTick++; activeEditor = null }
        )
        ApiEditorTarget.WebSearch -> WebSearchConfigSheet(
            vault = vault,
            onDismiss = { activeEditor = null },
            onSaved = { refreshTick++; activeEditor = null }
        )
        null -> Unit
    }
}
