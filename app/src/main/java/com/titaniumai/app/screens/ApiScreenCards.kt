package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.ai.ConnectionTestResult
import com.titaniumai.app.ai.ModelDiscoveryClient
import com.titaniumai.app.components.BrandIcon
import com.titaniumai.app.components.BrandKey
import com.titaniumai.app.components.TitaniumSheetActions
import com.titaniumai.app.components.TitaniumSheetSurface
import com.titaniumai.app.components.TitaniumTextField
import com.titaniumai.app.components.TitaniumTonalButton
import com.titaniumai.app.data.KeystoreVault
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.ui.LocalTitaniumPalette
import kotlinx.coroutines.launch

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
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surfaceContainer)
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
    val palette = LocalTitaniumPalette.current
    val scope = rememberCoroutineScope()
    var apiKey by remember(provider) { mutableStateOf(vault.getApiKey(provider)) }
    var baseUrl by remember(provider) { mutableStateOf(vault.getBaseUrl(provider)) }
    val showUrlDirectly = provider == ProviderId.OLLAMA || provider == ProviderId.CUSTOM
    var showAdvanced by remember(provider) {
        mutableStateOf(showUrlDirectly || vault.hasCustomBaseUrl(provider))
    }
    var testing by remember(provider) { mutableStateOf(false) }
    var testResult by remember(provider) { mutableStateOf<ConnectionTestResult?>(null) }

    val successColor = if (palette.isDark) Color(0xFF81C784) else Color(0xFF2E7D32)
    val showLanWarning = provider == ProviderId.OLLAMA && isRawLanIpv4HttpUrl(baseUrl)

    TitaniumSheetSurface(
        title = provider.displayName,
        subtitle = if (provider.requiresApiKey) {
            "Anahtarı boş bırakıp kaydederseniz sağlayıcı kaldırılır."
        } else {
            "Yerel sunucu adresini girin."
        },
        onDismiss = onDismiss
    ) {
        TitaniumTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = if (provider.requiresApiKey) "API Anahtarı" else "API Anahtarı (İsteğe bağlı)",
            placeholder = provider.keyHint,
            isSecret = true
        )

        if (!showUrlDirectly) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showAdvanced = !showAdvanced }
                    .padding(vertical = 4.dp, horizontal = 2.dp)
            ) {
                Text(
                    text = "Gelişmiş (Özel Base URL)",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onSurfaceVariant
                )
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
                    "Android cleartext politikası ham LAN IP (http://192.168.x.x) trafiğini engeller. http://bilgisayar.local:11434/v1 (mDNS) veya HTTPS reverse proxy kullanın."
                } else {
                    "Örnek: http://bilgisayar.local:11434/v1 (mDNS) veya HTTPS adresiniz."
                }
            } else {
                null
            }
            TitaniumTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = "Base URL",
                placeholder = if (provider == ProviderId.OLLAMA) "http://bilgisayar.local:11434/v1" else provider.defaultBaseUrl,
                supportingText = ollamaNote,
                isError = showLanWarning
            )
        }

        testResult?.let { res ->
            Text(
                text = res.message,
                style = MaterialTheme.typography.labelMedium,
                color = if (res.success) successColor else palette.errorText
            )
        }

        TitaniumTonalButton(
            label = if (testing) "Test ediliyor..." else "Bağlantıyı Test Et",
            enabled = !testing,
            onClick = {
                testing = true
                testResult = null
                scope.launch {
                    testResult = ModelDiscoveryClient.testConnection(
                        vault = vault,
                        provider = provider,
                        apiKeyOverride = apiKey,
                        baseUrlOverride = baseUrl
                    )
                    testing = false
                }
            },
            leading = if (testing) {
                { CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp) }
            } else {
                null
            },
            modifier = Modifier.fillMaxWidth()
        )

        TitaniumSheetActions(
            confirmLabel = "Kaydet",
            onCancel = onDismiss,
            onConfirm = {
                vault.saveApiKey(provider, apiKey)
                val normalizedUrl = baseUrl.trim().trimEnd('/')
                if (normalizedUrl.isBlank() || normalizedUrl == provider.defaultBaseUrl) {
                    vault.saveBaseUrl(provider, "")
                } else {
                    vault.saveBaseUrl(provider, normalizedUrl)
                }
                onSaved()
            }
        )
    }
}
