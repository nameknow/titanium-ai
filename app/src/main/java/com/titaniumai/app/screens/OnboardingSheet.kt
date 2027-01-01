package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.titaniumai.app.ai.ConnectionTestResult
import com.titaniumai.app.ai.ModelDiscoveryClient
import com.titaniumai.app.components.BrandIcon
import com.titaniumai.app.components.LocalTitaniumFeedback
import com.titaniumai.app.components.SecureScreenEffect
import com.titaniumai.app.components.TitaniumMark
import com.titaniumai.app.components.TitaniumTextField
import com.titaniumai.app.components.resolveProviderBrand
import com.titaniumai.app.data.DefaultCatalog
import com.titaniumai.app.data.KeystoreVault
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.SettingsStore
import com.titaniumai.app.ui.LocalTitaniumPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val OnboardingProviders = listOf(
    ProviderId.OPENROUTER,
    ProviderId.GEMINI,
    ProviderId.ANTHROPIC,
    ProviderId.OPENAI,
    ProviderId.OLLAMA
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingSheet(
    vault: KeystoreVault,
    settingsStore: SettingsStore,
    onDismiss: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val feedback = LocalTitaniumFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    SecureScreenEffect(enabled = true)

    var selected by remember { mutableStateOf(ProviderId.OPENROUTER) }
    var apiKey by remember(selected) { mutableStateOf("") }
    var ollamaUrl by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember(selected) { mutableStateOf<ConnectionTestResult?>(null) }
    var warnUnverified by remember(selected) { mutableStateOf(false) }

    LaunchedEffect(selected) {
        if (selected == ProviderId.OLLAMA) {
            ollamaUrl = withContext(Dispatchers.IO) { vault.getBaseUrl(ProviderId.OLLAMA) }
        } else {
            apiKey = withContext(Dispatchers.IO) { vault.getApiKey(selected) }
        }
    }

    val guide = OnboardingGuide.forProvider(selected)
    val successColor = if (palette.isDark) Color(0xFF81C784) else Color(0xFF2E7D32)
    val warningColor = if (palette.isDark) Color(0xFFE6A23C) else Color(0xFFB45309)
    val canStart = if (selected == ProviderId.OLLAMA) ollamaUrl.isNotBlank() else apiKey.isNotBlank()
    val showLanWarning = selected == ProviderId.OLLAMA && isRawLanIpv4HttpUrl(ollamaUrl)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surfaceContainer,
        contentColor = palette.onBackground,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TitaniumMark(size = 24.dp, tint = palette.onBackground)
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Titanium AI Kurulumu",
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.onBackground
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Başlamak için bir sağlayıcı seçin ve anahtarınızı yapıştırın. Anahtarlar cihazınızda AES-256-GCM ile şifrelenir.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                OnboardingProviders.forEach { provider ->
                    val isSelected = selected == provider
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) palette.surfaceContainerHigh else palette.background)
                            .border(
                                width = 1.dp,
                                color = if (isSelected) palette.primaryAction else palette.outlineVariant,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .selectable(selected = isSelected, role = Role.Tab) {
                                selected = provider
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        BrandIcon(brand = resolveProviderBrand(provider), size = 16.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = provider.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.onBackground
                        )
                    }
                }
            }

            if (guide != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = guide.description,
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onSurfaceVariant
                )
                KeyLinkRow(label = guide.linkLabel, url = guide.keyUrl)
            } else {
                Spacer(modifier = Modifier.height(14.dp))
            }

            if (selected == ProviderId.OLLAMA) {
                TitaniumTextField(
                    value = ollamaUrl,
                    onValueChange = { ollamaUrl = it; testResult = null; warnUnverified = false },
                    label = "Ollama Base URL",
                    placeholder = "http://bilgisayar.local:11434/v1",
                    supportingText = if (showLanWarning) {
                        "Ham LAN IP yerine mDNS (.local) veya HTTPS adresi önerilir."
                    } else null,
                    isError = showLanWarning
                )
            } else {
                TitaniumTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it; testResult = null; warnUnverified = false },
                    label = "${selected.displayName} API Anahtarı",
                    placeholder = selected.keyHint,
                    isSecret = true
                )
            }

            testResult?.let { res ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = res.message,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (res.success) successColor else palette.errorText
                )
            }

            if (warnUnverified && testResult?.success != true) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (testResult == null) {
                        "Bağlantı henüz test edilmedi. Doğrulamadan devam etmek için \"Yine de Başla\" düğmesine dokunun."
                    } else {
                        "Bağlantı testi başarısız oldu. Anahtarı kontrol edin veya doğrulamadan devam etmek için \"Yine de Başla\" düğmesine dokunun."
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = warningColor
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    enabled = !testing && canStart,
                    onClick = {
                        testing = true
                        testResult = null
                        warnUnverified = false
                        scope.launch {
                            testResult = ModelDiscoveryClient.testConnection(
                                vault = vault,
                                provider = selected,
                                apiKeyOverride = if (selected == ProviderId.OLLAMA) "" else apiKey,
                                baseUrlOverride = if (selected == ProviderId.OLLAMA) ollamaUrl else selected.defaultBaseUrl
                            )
                            testing = false
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    if (testing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text("Test Et", color = palette.onBackground)
                }

                Button(
                    enabled = canStart,
                    onClick = {
                        if (testResult?.success != true && !warnUnverified) {
                            warnUnverified = true
                            return@Button
                        }
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                if (selected == ProviderId.OLLAMA) vault.saveBaseUrl(ProviderId.OLLAMA, ollamaUrl)
                                else vault.saveApiKey(selected, apiKey)
                            }
                            val defaultModel = DefaultCatalog.defaultModelForProvider(selected)
                            settingsStore.update {
                                it.copy(activeModelId = defaultModel.uniqueKey, onboardingDismissed = true)
                            }
                            feedback.showInfo("${selected.displayName} kaydedildi")
                            onDismiss()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primaryAction,
                        contentColor = palette.onPrimaryAction
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Text(if (warnUnverified && testResult?.success != true) "Yine de Başla" else "Başla")
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            TextButton(
                onClick = {
                    settingsStore.update { it.copy(onboardingDismissed = true) }
                    feedback.showInfo("İstediğin zaman Sol Menü → API veya Ayarlar'dan kurulumu açabilirsin")
                    onDismiss()
                },
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .heightIn(min = 48.dp)
            ) {
                Text("Şimdilik geç", color = palette.onSurfaceVariant)
            }
        }
    }
}
