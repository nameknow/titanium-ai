package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.titaniumai.app.ai.ConnectionTestResult
import com.titaniumai.app.ai.ModelDiscoveryClient
import com.titaniumai.app.components.BrandIcon
import com.titaniumai.app.components.BrandKey
import com.titaniumai.app.components.resolveProviderBrand
import com.titaniumai.app.data.KeystoreVault
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.SecretReadStatus
import com.titaniumai.app.ui.LocalTitaniumPalette
import kotlinx.coroutines.launch

internal fun isRawLanIpv4HttpUrl(rawUrl: String): Boolean {
    val clean = rawUrl.trim().lowercase()
    if (!clean.startsWith("http://")) return false
    val hostPort = clean.removePrefix("http://").substringBefore("/")
    val host = hostPort.substringBefore(":")
    if (host == "127.0.0.1" || host == "10.0.2.2" || host == "10.0.3.2" || host == "192.168.0.1" || host == "192.168.1.1") {
        return false
    }
    val parts = host.split(".")
    if (parts.size != 4) return false
    val octets = parts.map { it.toIntOrNull() ?: return false }
    if (octets.any { it !in 0..255 }) return false
    return octets[0] == 10 ||
        (octets[0] == 192 && octets[1] == 168) ||
        (octets[0] == 172 && octets[1] in 16..31)
}

@Composable
internal fun WebSearchApiKeysCard(vault: KeystoreVault) {
    val palette = LocalTitaniumPalette.current
    val braveStatus = remember { vault.readBraveKeyStatus() }
    val tavilyStatus = remember { vault.readTavilyKeyStatus() }
    var braveKey by remember { mutableStateOf(vault.getBraveApiKey()) }
    var tavilyKey by remember { mutableStateOf(vault.getTavilyApiKey()) }
    var note by remember {
        mutableStateOf(
            when {
                braveStatus is SecretReadStatus.DecryptFailed || tavilyStatus is SecretReadStatus.DecryptFailed ->
                    "Anahtar çözülemedi — yeniden girin"
                vault.hasTavilyApiKey() || vault.hasBraveApiKey() -> "Kayıtlı"
                else -> "İsteğe bağlı (DuckDuckGo yedek)"
            }
        )
    }
    val isDecryptErr = note.contains("çözülemedi", ignoreCase = true)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceContainer)
            .padding(16.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Public, null, tint = palette.onBackground, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text("Web Arama API Anahtarları", style = MaterialTheme.typography.titleMedium, color = palette.onBackground)
            }
            Text(note, style = MaterialTheme.typography.labelMedium, color = if (isDecryptErr) palette.errorText else palette.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Resmi Brave Search veya Tavily API anahtarı eklerseniz web araması öncelikle bu API'leri kullanır; boş bırakılırsa DuckDuckGo yedek olarak çalışır.",
            style = MaterialTheme.typography.labelMedium,
            color = palette.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
            value = braveKey,
            onValueChange = { braveKey = it },
            label = { Text("Brave Search API Anahtarı (BSA...)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = tavilyKey,
            onValueChange = { tavilyKey = it },
            label = { Text("Tavily API Anahtarı (tvly-...)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = {
                vault.saveBraveApiKey(braveKey)
                vault.saveTavilyApiKey(tavilyKey)
                note = if (braveKey.isNotBlank() || tavilyKey.isNotBlank()) "Kaydedildi" else "Temizlendi"
            },
            colors = ButtonDefaults.buttonColors(containerColor = palette.primaryAction, contentColor = palette.onPrimaryAction),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.align(Alignment.End)
        ) { Text("Kaydet") }
    }
}

@Composable
internal fun GitHubTokenCard(vault: KeystoreVault) {
    val palette = LocalTitaniumPalette.current
    val readStatus = remember { vault.readGitHubTokenStatus() }
    var token by remember { mutableStateOf(vault.getGitHubToken()) }
    var status by remember {
        mutableStateOf(
            when (readStatus) {
                is SecretReadStatus.DecryptFailed -> "Çözülemedi — yeniden girin"
                is SecretReadStatus.Ok -> "Kayıtlı"
                SecretReadStatus.Missing -> "İsteğe bağlı"
            }
        )
    }
    val hasErr = status.contains("Çözülemedi")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceContainer)
            .padding(16.dp)
    ) {
        Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandIcon(brand = BrandKey.GITHUB, size = 20.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Text("GitHub Repo Token", style = MaterialTheme.typography.titleMedium, color = palette.onBackground)
            }
            Text(status, style = MaterialTheme.typography.labelMedium, color = if (hasErr) palette.errorText else palette.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Sohbette kendi özel (private) GitHub repolarınızı incelemek için PAT ekleyin. Açık repolar anahtarsız da okunur.",
            style = MaterialTheme.typography.labelMedium,
            color = palette.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
            value = token,
            onValueChange = { token = it },
            label = { Text("GitHub PAT (ghp_... / github_pat_...)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = {
                vault.saveGitHubToken(token)
                status = if (token.isNotBlank()) "Kaydedildi" else "Temizlendi"
            },
            colors = ButtonDefaults.buttonColors(containerColor = palette.primaryAction, contentColor = palette.onPrimaryAction),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.align(Alignment.End)
        ) { Text("Kaydet") }
    }
}

@Composable
internal fun ProviderKeyCard(provider: ProviderId, vault: KeystoreVault) {
    val palette = LocalTitaniumPalette.current
    val scope = rememberCoroutineScope()
    val readStatus = remember(provider) { vault.readApiKeyStatus(provider) }
    var apiKey by remember(provider) { mutableStateOf(vault.getApiKey(provider)) }
    var baseUrl by remember(provider) { mutableStateOf(vault.getBaseUrl(provider)) }
    var savedNote by remember(provider) {
        mutableStateOf(
            when {
                readStatus is SecretReadStatus.DecryptFailed -> "Çözülemedi — yeniden girin"
                !provider.requiresApiKey -> if (baseUrl.isNotBlank()) "Yerel" else "URL gerekli"
                readStatus is SecretReadStatus.Ok -> "Kayıtlı"
                else -> "Boş"
            }
        )
    }
    var testing by remember(provider) { mutableStateOf(false) }
    var testResult by remember(provider) { mutableStateOf<ConnectionTestResult?>(null) }

    val successColor = if (palette.isDark) Color(0xFF81C784) else Color(0xFF2E7D32)
    val showLanWarning = provider == ProviderId.OLLAMA && isRawLanIpv4HttpUrl(baseUrl)
    val isDecryptErr = savedNote.contains("Çözülemedi")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceContainer)
            .padding(16.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandIcon(brand = resolveProviderBrand(provider), size = 20.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Text(provider.displayName, style = MaterialTheme.typography.titleMedium, color = palette.onBackground)
            }
            Text(savedNote, style = MaterialTheme.typography.labelMedium, color = if (isDecryptErr) palette.errorText else palette.onSurfaceVariant)
        }

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("API Anahtarı (${provider.keyHint})") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it },
            label = { Text("Base URL") },
            placeholder = { if (provider == ProviderId.OLLAMA) Text("http://bilgisayar.local:11434/v1") },
            supportingText = if (provider == ProviderId.OLLAMA) {
                {
                    Text(
                        text = if (showLanWarning) {
                            "Android cleartext güvenlik politikası ham LAN IP (http://192.168.x.x) trafiğini engeller. http://bilgisayar.local:11434/v1 (mDNS) veya HTTPS ters vekil (reverse proxy) kullanın."
                        } else {
                            "Yerel ağda http://bilgisayar.local:11434/v1 (mDNS) veya HTTPS reverse proxy adresinizi girin."
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (showLanWarning) palette.errorText else palette.onSurfaceVariant
                    )
                }
            } else {
                null
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        testResult?.let { res ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = res.message,
                style = MaterialTheme.typography.labelMedium,
                color = if (res.success) successColor else palette.errorText
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(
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
                shape = RoundedCornerShape(12.dp)
            ) {
                if (testing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Bağlantıyı Test Et", color = palette.onBackground)
            }

            Button(
                onClick = {
                    vault.saveApiKey(provider, apiKey)
                    vault.saveBaseUrl(provider, baseUrl)
                    savedNote = when {
                        !provider.requiresApiKey -> if (baseUrl.isNotBlank()) "Kaydedildi" else "URL gerekli"
                        apiKey.isNotBlank() -> "Kaydedildi"
                        else -> "Temizlendi"
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primaryAction,
                    contentColor = palette.onPrimaryAction
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Kaydet")
            }
        }
    }
}
