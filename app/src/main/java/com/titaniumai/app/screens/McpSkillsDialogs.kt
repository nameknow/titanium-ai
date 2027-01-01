package com.titaniumai.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.titaniumai.app.ai.McpUrlValidator
import com.titaniumai.app.components.SecureScreenEffect
import com.titaniumai.app.components.TitaniumSegmentedRow
import com.titaniumai.app.components.TitaniumSheetActions
import com.titaniumai.app.components.TitaniumSheetSurface
import com.titaniumai.app.components.TitaniumTextField
import com.titaniumai.app.data.McpTrustMode
import com.titaniumai.app.ui.LocalTitaniumPalette

@Composable
internal fun AddMcpDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, url: String, bearerToken: String, trustMode: McpTrustMode) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var trustMode by remember { mutableStateOf(McpTrustMode.ASK_ALWAYS) }

    SecureScreenEffect(enabled = true)

    val urlError = remember(url) {
        if (url.isBlank()) null else McpUrlValidator.validate(url)
    }
    val canSave = name.isNotBlank() && url.isNotBlank() && urlError == null

    TitaniumSheetSurface(
        title = "Özel MCP Sunucusu Ekle",
        subtitle = "Streamable HTTP JSON-RPC 2.0 uç noktasını bağlayın.",
        onDismiss = onDismiss
    ) {
        TitaniumTextField(
            value = name,
            onValueChange = { name = it },
            label = "Sunucu Adı",
            placeholder = "ör. Şirket Dokümanları"
        )
        TitaniumTextField(
            value = url,
            onValueChange = { url = it },
            label = "Endpoint URL",
            placeholder = "https://mcp.example.com/mcp",
            supportingText = urlError,
            isError = urlError != null
        )
        TitaniumTextField(
            value = token,
            onValueChange = { token = it },
            label = "Bearer Token (İsteğe bağlı)",
            placeholder = "Keystore ile şifrelenir",
            isSecret = true
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Güven Politikası",
                style = MaterialTheme.typography.labelMedium,
                color = palette.onSurfaceVariant
            )
            TitaniumSegmentedRow(
                options = McpTrustMode.entries,
                selected = trustMode,
                labelOf = { it.label },
                onSelect = { trustMode = it }
            )
        }
        TitaniumSheetActions(
            confirmLabel = "Ekle",
            confirmEnabled = canSave,
            onCancel = onDismiss,
            onConfirm = { onSave(name.trim(), url.trim(), token.trim(), trustMode) }
        )
    }
}

@Composable
internal fun AddSkillDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, instruction: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var instruction by remember { mutableStateOf("") }

    TitaniumSheetSurface(
        title = "Yeni Skill Ekle",
        subtitle = "Aktif olduğunda modelin sistem talimatına otomatik eklenir.",
        onDismiss = onDismiss
    ) {
        TitaniumTextField(
            value = name,
            onValueChange = { name = it },
            label = "Skill Adı",
            placeholder = "ör. Kısa Teknik Özet"
        )
        TitaniumTextField(
            value = instruction,
            onValueChange = { instruction = it },
            label = "Talimat",
            placeholder = "Modelin nasıl davranması gerektiğini yazın...",
            singleLine = false,
            minLines = 3,
            maxLines = 6
        )
        TitaniumSheetActions(
            confirmLabel = "Ekle",
            confirmEnabled = name.isNotBlank() && instruction.isNotBlank(),
            onCancel = onDismiss,
            onConfirm = { onSave(name.trim(), instruction.trim()) }
        )
    }
}
