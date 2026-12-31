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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.titaniumai.app.ui.LocalTitaniumPalette
import kotlinx.coroutines.launch

@Composable
fun ApiScreen(
    vault: KeystoreVault,
    onOpenDrawer: () -> Unit
) {
    val palette = LocalTitaniumPalette.current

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
                text = "API",
                style = MaterialTheme.typography.titleMedium,
                color = palette.onBackground,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Text(
                    text = "Tüm anahtarlar cihazınızda Android Keystore (AES-256-GCM) ile şifrelenerek saklanır.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant
                )
            }

            item(key = "github_pat_card") {
                GitHubTokenCard(vault = vault)
            }

            items(ProviderId.entries, key = { it.name }) { provider ->
                ProviderKeyCard(provider = provider, vault = vault)
            }
        }
    }
}

@Composable
private fun GitHubTokenCard(vault: KeystoreVault) {
    val palette = LocalTitaniumPalette.current
    var token by remember { mutableStateOf(vault.getGitHubToken()) }
    var status by remember { mutableStateOf(if (vault.hasGitHubToken()) "Kayıtlı" else "İsteğe bağlı") }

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
                BrandIcon(brand = BrandKey.GITHUB, size = 20.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Text("GitHub Repo Token", style = MaterialTheme.typography.titleMedium, color = palette.onBackground)
            }
            Text(status, style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Sohbette kendi özel (private) GitHub repolarınızı eleştirtmek için PAT ekleyin. Açık repolar anahtarsız da okunur.",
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
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.primaryAction,
                contentColor = palette.onPrimaryAction
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.align(Alignment.End)
        ) {
            Text("Kaydet")
        }
    }
}

@Composable
private fun ProviderKeyCard(provider: ProviderId, vault: KeystoreVault) {
    val palette = LocalTitaniumPalette.current
    val scope = rememberCoroutineScope()
    var apiKey by remember(provider) { mutableStateOf(vault.getApiKey(provider)) }
    var baseUrl by remember(provider) { mutableStateOf(vault.getBaseUrl(provider)) }
    var savedNote by remember(provider) {
        mutableStateOf(
            when {
                !provider.requiresApiKey -> if (baseUrl.isNotBlank()) "Yerel" else "URL gerekli"
                vault.hasApiKey(provider) -> "Kayıtlı"
                else -> "Boş"
            }
        )
    }
    var testing by remember(provider) { mutableStateOf(false) }
    var testResult by remember(provider) { mutableStateOf<ConnectionTestResult?>(null) }

    val successColor = if (palette.isDark) Color(0xFF81C784) else Color(0xFF2E7D32)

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
                Text(
                    text = provider.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.onBackground
                )
            }
            Text(
                text = savedNote,
                style = MaterialTheme.typography.labelMedium,
                color = palette.onSurfaceVariant
            )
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
            placeholder = {
                if (provider == ProviderId.OLLAMA) {
                    Text("http://192.168.1.x:11434/v1")
                }
            },
            supportingText = if (provider == ProviderId.OLLAMA) {
                {
                    Text(
                        text = "Yerel ağda http://bilgisayar.local:11434/v1 veya LAN adresinizi girin.",
                        style = MaterialTheme.typography.labelMedium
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
