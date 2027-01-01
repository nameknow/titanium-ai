package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import com.titaniumai.app.ai.IntegrationTester
import com.titaniumai.app.components.BrandIcon
import com.titaniumai.app.components.BrandKey
import com.titaniumai.app.components.ConfirmDestructiveDialog
import com.titaniumai.app.components.LocalTitaniumFeedback
import com.titaniumai.app.components.SecureScreenEffect
import com.titaniumai.app.components.TitaniumSheetActions
import com.titaniumai.app.components.TitaniumSheetSurface
import com.titaniumai.app.components.TitaniumTextField
import com.titaniumai.app.components.TitaniumTonalButton
import com.titaniumai.app.components.resolveProviderBrand
import com.titaniumai.app.data.KeystoreVault
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.ui.LocalTitaniumPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AddApiPickerSheet(
    state: ApiScreenState,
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
                PickerOptionRow(
                    brand = resolveProviderBrand(provider),
                    title = provider.displayName,
                    badge = if (provider in state.connectedProviderIds) "Bağlı" else null,
                    onClick = { onSelect(ApiEditorTarget.Provider(provider)) }
                )
            }
            item(key = "pick_web_search") {
                PickerOptionRow(
                    brand = BrandKey.TAVILY,
                    title = "Web Arama API (Brave / Tavily)",
                    badge = if (state.hasWebSearch) "Bağlı" else null,
                    onClick = { onSelect(ApiEditorTarget.WebSearch) }
                )
            }
            item(key = "pick_github") {
                PickerOptionRow(
                    brand = BrandKey.GITHUB,
                    title = "GitHub Repo Token (PAT)",
                    badge = if (state.hasGitHub) "Bağlı" else null,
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
            .heightIn(min = 48.dp)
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
    SecureScreenEffect(enabled = true)
    val palette = LocalTitaniumPalette.current
    val feedback = LocalTitaniumFeedback.current
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("") }
    var hasExisting by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<ConnectionTestResult?>(null) }
    var confirmRemove by remember { mutableStateOf(false) }
    val successColor = if (palette.isDark) Color(0xFF81C784) else Color(0xFF2E7D32)

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) { vault.getGitHubToken() }
        token = loaded
        hasExisting = loaded.isNotBlank()
    }

    TitaniumSheetSurface(
        title = "GitHub Repo Token",
        subtitle = "Özel (private) GitHub repolarını sohbette incelemek için PAT ekleyin. Açık repolar anahtarsız çalışır.",
        onDismiss = onDismiss
    ) {
        KeyLinkRow(label = "GitHub Token Oluştur", url = OnboardingGuide.GITHUB_PAT_URL)
        TitaniumTextField(
            value = token,
            onValueChange = { token = it; testResult = null },
            label = "GitHub PAT",
            placeholder = "ghp_... / github_pat_...",
            isSecret = true
        )
        testResult?.let { res ->
            Text(res.message, style = MaterialTheme.typography.labelMedium, color = if (res.success) successColor else palette.errorText)
        }
        TitaniumTonalButton(
            label = if (testing) "Test ediliyor..." else "Bağlantıyı Test Et",
            enabled = !testing && token.isNotBlank(),
            onClick = {
                testing = true
                testResult = null
                scope.launch {
                    testResult = IntegrationTester.testGitHubToken(token)
                    testing = false
                }
            },
            leading = if (testing) { { CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp) } } else null,
            modifier = Modifier.fillMaxWidth()
        )
        if (hasExisting) {
            TextButton(onClick = { confirmRemove = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Anahtarı Sil", color = palette.errorText)
            }
        }
        TitaniumSheetActions(
            confirmLabel = "Kaydet",
            confirmEnabled = token.isNotBlank(),
            onCancel = onDismiss,
            onConfirm = {
                scope.launch {
                    withContext(Dispatchers.IO) { vault.saveGitHubToken(token) }
                    feedback.showInfo("GitHub token kaydedildi")
                    onSaved()
                }
            }
        )
    }

    if (confirmRemove) {
        ConfirmDestructiveDialog(
            title = "GitHub token silinsin mi?",
            message = "Kayıtlı GitHub PAT cihazdan kalıcı olarak kaldırılacak.",
            confirmLabel = "Sil",
            onDismiss = { confirmRemove = false },
            onConfirm = {
                confirmRemove = false
                scope.launch {
                    withContext(Dispatchers.IO) { vault.saveGitHubToken("") }
                    feedback.showInfo("GitHub token silindi", haptic = true)
                    onSaved()
                }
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
    SecureScreenEffect(enabled = true)
    val palette = LocalTitaniumPalette.current
    val feedback = LocalTitaniumFeedback.current
    val scope = rememberCoroutineScope()
    var braveKey by remember { mutableStateOf("") }
    var tavilyKey by remember { mutableStateOf("") }
    var hasExisting by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<ConnectionTestResult?>(null) }
    var confirmRemove by remember { mutableStateOf(false) }
    val successColor = if (palette.isDark) Color(0xFF81C784) else Color(0xFF2E7D32)

    LaunchedEffect(Unit) {
        val (loadedBrave, loadedTavily) = withContext(Dispatchers.IO) {
            vault.getBraveApiKey() to vault.getTavilyApiKey()
        }
        braveKey = loadedBrave
        tavilyKey = loadedTavily
        hasExisting = loadedBrave.isNotBlank() || loadedTavily.isNotBlank()
    }

    val hasAnyInput = tavilyKey.isNotBlank() || braveKey.isNotBlank()

    TitaniumSheetSurface(
        title = "Web Arama API",
        subtitle = "Brave veya Tavily anahtarı ekliyse web araması öncelikle bu API'leri kullanır; boşsa DuckDuckGo yedek çalışır.",
        onDismiss = onDismiss
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KeyLinkRow(label = "Tavily Anahtar Al", url = OnboardingGuide.TAVILY_KEY_URL)
            KeyLinkRow(label = "Brave Anahtar Al", url = OnboardingGuide.BRAVE_KEY_URL)
        }
        TitaniumTextField(
            value = tavilyKey,
            onValueChange = { tavilyKey = it; testResult = null },
            label = "Tavily API Anahtarı",
            placeholder = "tvly-...",
            isSecret = true
        )
        TitaniumTextField(
            value = braveKey,
            onValueChange = { braveKey = it; testResult = null },
            label = "Brave Search API Anahtarı",
            placeholder = "BSA...",
            isSecret = true
        )
        testResult?.let { res ->
            Text(res.message, style = MaterialTheme.typography.labelMedium, color = if (res.success) successColor else palette.errorText)
        }
        TitaniumTonalButton(
            label = if (testing) "Test ediliyor..." else "Bağlantıyı Test Et",
            enabled = !testing && hasAnyInput,
            onClick = {
                testing = true
                testResult = null
                scope.launch {
                    testResult = IntegrationTester.testWebSearchKeys(tavilyKey, braveKey)
                    testing = false
                }
            },
            leading = if (testing) { { CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp) } } else null,
            modifier = Modifier.fillMaxWidth()
        )
        if (hasExisting) {
            TextButton(onClick = { confirmRemove = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Anahtarları Sil", color = palette.errorText)
            }
        }
        TitaniumSheetActions(
            confirmLabel = "Kaydet",
            confirmEnabled = hasAnyInput,
            onCancel = onDismiss,
            onConfirm = {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        vault.saveTavilyApiKey(tavilyKey)
                        vault.saveBraveApiKey(braveKey)
                    }
                    feedback.showInfo("Web arama anahtarları kaydedildi")
                    onSaved()
                }
            }
        )
    }

    if (confirmRemove) {
        ConfirmDestructiveDialog(
            title = "Web arama anahtarları silinsin mi?",
            message = "Kayıtlı Tavily ve Brave anahtarları kaldırılacak; web araması DuckDuckGo ile çalışmaya devam eder.",
            confirmLabel = "Sil",
            onDismiss = { confirmRemove = false },
            onConfirm = {
                confirmRemove = false
                scope.launch {
                    withContext(Dispatchers.IO) {
                        vault.saveTavilyApiKey("")
                        vault.saveBraveApiKey("")
                    }
                    feedback.showInfo("Web arama anahtarları silindi", haptic = true)
                    onSaved()
                }
            }
        )
    }
}
