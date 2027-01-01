package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.BrandIcon
import com.titaniumai.app.components.LocalTitaniumFeedback
import com.titaniumai.app.components.SecureScreenEffect
import com.titaniumai.app.components.TitaniumSegmentedRow
import com.titaniumai.app.components.TitaniumSheetActions
import com.titaniumai.app.components.TitaniumSheetSurface
import com.titaniumai.app.components.TitaniumTextField
import com.titaniumai.app.components.resolveModelBrand
import com.titaniumai.app.data.ApiFormat
import com.titaniumai.app.data.KeystoreVault
import com.titaniumai.app.data.ModelApiBinding
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.ui.LocalTitaniumPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ModelApiBindingSheet(
    models: List<ModelSpec>,
    existing: ModelApiBinding?,
    vault: KeystoreVault,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    SecureScreenEffect(enabled = true)
    val palette = LocalTitaniumPalette.current
    val feedback = LocalTitaniumFeedback.current
    val scope = rememberCoroutineScope()

    var selectedModelKey by remember(existing) { mutableStateOf(existing?.modelUniqueKey.orEmpty()) }
    var searchQuery by remember { mutableStateOf("") }
    var label by remember(existing) { mutableStateOf(existing?.label.orEmpty()) }
    var customBaseUrl by remember(existing) { mutableStateOf(existing?.customBaseUrl.orEmpty()) }
    var customApiKey by remember(existing) { mutableStateOf(existing?.customApiKey.orEmpty()) }
    var formatChoice by remember(existing) { mutableStateOf(existing?.customFormat) }

    val selectedModel = remember(models, selectedModelKey) {
        models.firstOrNull { it.uniqueKey == selectedModelKey }
    }

    if (selectedModelKey.isBlank()) {
        val filtered = remember(models, searchQuery) {
            val q = searchQuery.trim().lowercase()
            if (q.isEmpty()) models
            else models.filter {
                it.displayName.lowercase().contains(q) ||
                    it.id.lowercase().contains(q) ||
                    it.provider.displayName.lowercase().contains(q)
            }
        }
        TitaniumSheetSurface(
            title = "Model Seç",
            subtitle = "Özel API anahtarı veya URL bağlamak istediğiniz modeli seçin.",
            onDismiss = onDismiss,
            scrollable = false
        ) {
            TitaniumTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = "Model ara",
                placeholder = "Model adı veya sağlayıcı..."
            )
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
            ) {
                items(filtered, key = { it.uniqueKey }) { model ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selectedModelKey = model.uniqueKey }
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        BrandIcon(brand = resolveModelBrand(model), size = 18.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(model.displayName, style = MaterialTheme.typography.bodyMedium, color = palette.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(model.provider.displayName, style = MaterialTheme.typography.labelSmall, color = palette.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        return
    }

    val formatOptions = listOf<ApiFormat?>(null, ApiFormat.OPENAI_COMPAT, ApiFormat.ANTHROPIC, ApiFormat.GEMINI)
    val canSave = customBaseUrl.isNotBlank() || customApiKey.isNotBlank()

    if (existing == null && selectedModelKey.isNotBlank()) {
        androidx.activity.compose.BackHandler { selectedModelKey = "" }
    }

    TitaniumSheetSurface(
        title = selectedModel?.displayName ?: selectedModelKey,
        subtitle = "Bu model çağrıldığında sağlayıcı havuzu yerine aşağıdaki özel API kullanılır.",
        onDismiss = onDismiss
    ) {
        TitaniumTextField(
            value = label,
            onValueChange = { label = it },
            label = "Bağlantı Etiketi (İsteğe bağlı)",
            placeholder = "ör. Şirket Proxy veya Özel Anahtar"
        )
        TitaniumTextField(
            value = customApiKey,
            onValueChange = { customApiKey = it },
            label = "Modele Özel API Anahtarı",
            placeholder = "Boşsa sağlayıcı anahtar havuzu kullanılır",
            supportingText = if (customApiKey.isNotBlank()) {
                "Sabit özel anahtar tanımlandığında bu modelde sağlayıcı havuzu devri devre dışı kalır."
            } else null,
            isSecret = true
        )
        TitaniumTextField(
            value = customBaseUrl,
            onValueChange = { customBaseUrl = it },
            label = "Modele Özel Base URL",
            placeholder = selectedModel?.provider?.defaultBaseUrl ?: "https://..."
        )
        Text("Protokol Biçimi", style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
        TitaniumSegmentedRow(
            options = formatOptions,
            selected = formatChoice,
            labelOf = { fmt ->
                when (fmt) {
                    null -> "Otomatik"
                    ApiFormat.OPENAI_COMPAT -> "OpenAI"
                    ApiFormat.ANTHROPIC -> "Anthropic"
                    ApiFormat.GEMINI -> "Gemini"
                    else -> fmt.name
                }
            },
            onSelect = { formatChoice = it }
        )

        if (existing != null) {
            TextButton(
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { vault.deleteModelApiBinding(existing.modelUniqueKey) }
                        feedback.showInfo("Modele özel API kaldırıldı", haptic = true)
                        onSaved()
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Özel API Bağlantısını Kaldır", color = palette.errorText)
            }
        }

        TitaniumSheetActions(
            confirmLabel = "Kaydet",
            confirmEnabled = canSave,
            onCancel = onDismiss,
            onConfirm = {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        vault.saveModelApiBinding(
                            ModelApiBinding(
                                modelUniqueKey = selectedModelKey,
                                customBaseUrl = customBaseUrl.trim().trimEnd('/'),
                                customApiKey = customApiKey.trim(),
                                customFormat = formatChoice,
                                label = label.trim()
                            )
                        )
                    }
                    feedback.showInfo("Modele özel API kaydedildi")
                    onSaved()
                }
            }
        )
    }
}
