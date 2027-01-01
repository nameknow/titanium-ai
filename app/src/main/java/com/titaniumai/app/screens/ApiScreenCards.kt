package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.titaniumai.app.ai.ConnectionTestResult
import com.titaniumai.app.ai.ModelDiscoveryClient
import com.titaniumai.app.components.BrandIcon
import com.titaniumai.app.components.BrandKey
import com.titaniumai.app.components.ConfirmDestructiveDialog
import com.titaniumai.app.components.LocalTitaniumFeedback
import com.titaniumai.app.components.SecureScreenEffect
import com.titaniumai.app.components.TitaniumSheetActions
import com.titaniumai.app.components.TitaniumSheetSurface
import com.titaniumai.app.components.TitaniumTextField
import com.titaniumai.app.components.TitaniumTonalButton
import com.titaniumai.app.data.ApiKeyEntry
import com.titaniumai.app.data.KeystoreVault
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ipv4HostRegex = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")

internal fun isRawLanIpv4HttpUrl(rawUrl: String): Boolean {
    val clean = rawUrl.trim().lowercase()
    if (!clean.startsWith("http://")) return false
    val host = clean.removePrefix("http://").substringBefore('/').substringBefore('?').substringBefore(':')
    if (host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2" || host.endsWith(".local")) return false
    val match = ipv4HostRegex.matchEntire(host) ?: return false
    val octets = match.groupValues.drop(1).map { it.toIntOrNull() ?: return false }
    if (octets.any { it !in 0..255 } || octets[0] == 127) return false
    return octets[0] == 10 ||
        (octets[0] == 192 && octets[1] == 168) ||
        (octets[0] == 172 && octets[1] in 16..31)
}

@Composable
internal fun ConnectedApiRow(
    brand: BrandKey,
    title: String,
    statusText: String,
    isError: Boolean = false,
    onClick: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(palette.surfaceContainer)
            .titaniumCardBorder(palette, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        BrandIcon(brand = brand, size = 20.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = palette.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelMedium,
                color = if (isError) palette.errorText else palette.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = "Düzenle",
            tint = palette.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
internal fun ProviderConfigSheet(
    provider: ProviderId,
    vault: KeystoreVault,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    SecureScreenEffect(enabled = true)
    val palette = LocalTitaniumPalette.current
    val feedback = LocalTitaniumFeedback.current
    val scope = rememberCoroutineScope()
    var apiKey by remember(provider) { mutableStateOf("") }
    var baseUrl by remember(provider) { mutableStateOf(provider.defaultBaseUrl) }
    var cfAccountId by remember(provider) { mutableStateOf("") }
    var pool by remember(provider) { mutableStateOf<List<ApiKeyEntry>>(emptyList()) }
    var hasExisting by remember(provider) { mutableStateOf(false) }
    val showUrlDirectly = provider == ProviderId.OLLAMA || provider == ProviderId.CUSTOM
    var showAdvanced by remember(provider) { mutableStateOf(showUrlDirectly) }
    var testing by remember(provider) { mutableStateOf(false) }
    var testResult by remember(provider) { mutableStateOf<ConnectionTestResult?>(null) }
    var confirmRemove by remember(provider) { mutableStateOf(false) }
    var poolDirty by remember(provider) { mutableStateOf(false) }

    LaunchedEffect(provider) {
        val loaded = withContext(Dispatchers.IO) {
            val loadedPool = vault.getApiKeyPool(provider)
            val key = if (loadedPool.isEmpty()) vault.getApiKey(provider) else ""
            val url = vault.getBaseUrl(provider)
            val customUrl = vault.hasCustomBaseUrl(provider)
            val cfId = if (provider == ProviderId.CLOUDFLARE) vault.getCloudflareAccountId() else ""
            listOf(loadedPool, key, url, customUrl, cfId)
        }
        @Suppress("UNCHECKED_CAST")
        pool = loaded[0] as List<ApiKeyEntry>
        apiKey = loaded[1] as String
        baseUrl = loaded[2] as String
        val customUrl = loaded[3] as Boolean
        cfAccountId = loaded[4] as String
        hasExisting = pool.isNotEmpty() || apiKey.isNotBlank() || customUrl
        if (customUrl) showAdvanced = true
    }

    val guide = OnboardingGuide.forProvider(provider)
    val successColor = if (palette.isDark) Color(0xFF81C784) else Color(0xFF2E7D32)
    val showLanWarning = provider == ProviderId.OLLAMA && isRawLanIpv4HttpUrl(baseUrl)
    val canSave = if (provider.requiresApiKey) apiKey.isNotBlank() || pool.isNotEmpty() else baseUrl.isNotBlank()
    val closeSheet: () -> Unit = { if (poolDirty) onSaved() else onDismiss() }

    TitaniumSheetSurface(
        title = provider.displayName,
        subtitle = if (provider.requiresApiKey) {
            "API anahtarları Android Keystore (AES-256-GCM) ile şifrelenir."
        } else {
            "Yerel sunucu adresini girin."
        },
        onDismiss = closeSheet
    ) {
        if (guide != null) KeyLinkRow(label = guide.linkLabel, url = guide.keyUrl)

        if (!provider.requiresApiKey || pool.isEmpty()) {
            TitaniumTextField(
                value = apiKey,
                onValueChange = { apiKey = it; testResult = null },
                label = if (provider.requiresApiKey) "Birincil API Anahtarı" else "API Anahtarı (İsteğe bağlı)",
                placeholder = provider.keyHint,
                isSecret = true
            )
        }

        if (provider == ProviderId.CLOUDFLARE) {
            TitaniumTextField(
                value = cfAccountId,
                onValueChange = { cfAccountId = it },
                label = "Cloudflare Account ID",
                placeholder = "32 karakterlik hesap kimliği"
            )
        }

        if (provider.requiresApiKey) {
            HorizontalDivider(color = palette.outlineVariant)
            ProviderKeyPoolSection(
                provider = provider,
                pool = pool,
                onAddKey = { label, key ->
                    scope.launch {
                        pool = withContext(Dispatchers.IO) {
                            vault.addApiKeyToPool(provider, label, key)
                            vault.getApiKeyPool(provider)
                        }
                        poolDirty = true
                        hasExisting = true
                        feedback.showInfo("Anahtar havuza eklendi")
                    }
                },
                onToggleKey = { keyId, enabled ->
                    scope.launch {
                        pool = withContext(Dispatchers.IO) {
                            vault.toggleApiKeyInPool(provider, keyId, enabled)
                            vault.getApiKeyPool(provider)
                        }
                        poolDirty = true
                    }
                },
                onRemoveKey = { keyId ->
                    scope.launch {
                        pool = withContext(Dispatchers.IO) {
                            vault.removeApiKeyFromPool(provider, keyId)
                            vault.getApiKeyPool(provider)
                        }
                        poolDirty = true
                        feedback.showInfo("Anahtar havuzdan kaldırıldı", haptic = true)
                    }
                }
            )
            HorizontalDivider(color = palette.outlineVariant)
        }

        if (!showUrlDirectly) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showAdvanced = !showAdvanced }
                    .padding(horizontal = 4.dp, vertical = 8.dp)
            ) {
                Text("Gelişmiş (Özel Base URL)", style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = palette.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        if (showAdvanced) {
            val ollamaNote = if (provider == ProviderId.OLLAMA) {
                if (showLanWarning) {
                    "Android cleartext politikası ham LAN IP (http://192.168.x.x) trafiğini engeller. http://bilgisayar.local:11434/v1 (mDNS) veya HTTPS kullanın."
                } else {
                    "Örnek: http://bilgisayar.local:11434/v1 (mDNS) veya HTTPS adresiniz."
                }
            } else null
            TitaniumTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it; testResult = null },
                label = "Base URL",
                placeholder = if (provider == ProviderId.OLLAMA) "http://bilgisayar.local:11434/v1" else provider.defaultBaseUrl,
                supportingText = ollamaNote,
                isError = showLanWarning
            )
        }

        testResult?.let { res ->
            Text(res.message, style = MaterialTheme.typography.labelMedium, color = if (res.success) successColor else palette.errorText)
        }

        TitaniumTonalButton(
            label = if (testing) "Test ediliyor..." else "Bağlantıyı Test Et",
            enabled = !testing && canSave,
            onClick = {
                testing = true
                testResult = null
                scope.launch {
                    testResult = ModelDiscoveryClient.testConnection(
                        vault = vault,
                        provider = provider,
                        apiKeyOverride = apiKey.ifBlank { pool.firstOrNull { it.enabled }?.apiKey.orEmpty() },
                        baseUrlOverride = baseUrl
                    )
                    testing = false
                }
            },
            leading = if (testing) { { CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp) } } else null,
            modifier = Modifier.fillMaxWidth()
        )

        if (hasExisting) {
            TextButton(onClick = { confirmRemove = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Sağlayıcıyı Kaldır", color = palette.errorText)
            }
        }

        TitaniumSheetActions(
            confirmLabel = "Kaydet",
            confirmEnabled = canSave,
            onCancel = closeSheet,
            onConfirm = {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        if (apiKey.isNotBlank() && pool.isEmpty()) vault.saveApiKey(provider, apiKey)
                        if (provider == ProviderId.CLOUDFLARE) vault.saveCloudflareAccountId(cfAccountId)
                        val normalizedUrl = baseUrl.trim().trimEnd('/')
                        if (normalizedUrl.isBlank() || normalizedUrl == provider.defaultBaseUrl) {
                            vault.saveBaseUrl(provider, "")
                        } else {
                            vault.saveBaseUrl(provider, normalizedUrl)
                        }
                    }
                    feedback.showInfo("${provider.displayName} kaydedildi")
                    onSaved()
                }
            }
        )
    }

    if (confirmRemove) {
        ConfirmDestructiveDialog(
            title = "${provider.displayName} kaldırılsın mı?",
            message = "Kayıtlı tüm API anahtarları ve özel Base URL cihazdan silinecek.",
            confirmLabel = "Kaldır",
            onDismiss = { confirmRemove = false },
            onConfirm = {
                confirmRemove = false
                scope.launch {
                    withContext(Dispatchers.IO) {
                        vault.saveApiKeyPool(provider, emptyList())
                        vault.saveBaseUrl(provider, "")
                        if (provider == ProviderId.CLOUDFLARE) vault.saveCloudflareAccountId("")
                    }
                    feedback.showInfo("${provider.displayName} kaldırıldı", haptic = true)
                    onSaved()
                }
            }
        )
    }
}
