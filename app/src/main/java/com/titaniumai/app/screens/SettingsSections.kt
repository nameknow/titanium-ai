package com.titaniumai.app.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.BuildConfig
import com.titaniumai.app.components.ConfirmDestructiveDialog
import com.titaniumai.app.components.LocalTitaniumFeedback
import com.titaniumai.app.data.AppSettings
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.ChatExporter
import com.titaniumai.app.data.SettingsStore
import com.titaniumai.app.ui.LocalTitaniumPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ExportChatsSection(
    controller: ChatController
) {
    val palette = LocalTitaniumPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exportStatus by remember { mutableStateOf<String?>(null) }
    var isExportError by remember { mutableStateOf(false) }
    var pendingSaveContent by remember { mutableStateOf<String?>(null) }

    val saveMarkdownLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        val content = pendingSaveContent
        pendingSaveContent = null
        if (uri != null && content != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { ChatExporter.writeToUri(context, uri, content) }
                isExportError = !ok
                exportStatus = if (ok) "Markdown dışa aktarımı kaydedildi." else "Dosya kaydedilemedi."
            }
        }
    }

    val saveJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val content = pendingSaveContent
        pendingSaveContent = null
        if (uri != null && content != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { ChatExporter.writeToUri(context, uri, content) }
                isExportError = !ok
                exportStatus = if (ok) "JSON dışa aktarımı kaydedildi." else "Dosya kaydedilemedi."
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Sohbet Geçmişini Dışa Aktar", style = MaterialTheme.typography.titleMedium, color = palette.onBackground)
        Text(
            text = "Ekli dosyaların kendisi değil, yalnızca dosya adları ve metin sohbetleri dışa aktarılır.",
            style = MaterialTheme.typography.labelMedium,
            color = palette.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            ExportButton(
                label = "Markdown Paylaş",
                modifier = Modifier.weight(1f),
                onClick = {
                    scope.launch {
                        val data = controller.loadChatsForExport()
                        if (data.isEmpty()) {
                            isExportError = true
                            exportStatus = "Dışa aktarılacak sohbet bulunamadı."
                        } else {
                            ChatExporter.shareText(context, "Titanium AI Sohbetleri (Markdown)", ChatExporter.toMarkdown(data), "text/markdown")
                            isExportError = false
                            exportStatus = "${data.size} sohbet Markdown olarak paylaşıma açıldı."
                        }
                    }
                }
            )
            ExportButton(
                label = "Markdown Kaydet",
                modifier = Modifier.weight(1f),
                onClick = {
                    scope.launch {
                        val data = controller.loadChatsForExport()
                        if (data.isEmpty()) {
                            isExportError = true
                            exportStatus = "Dışa aktarılacak sohbet bulunamadı."
                        } else {
                            pendingSaveContent = ChatExporter.toMarkdown(data)
                            saveMarkdownLauncher.launch("titanium-ai-sohbetler.md")
                        }
                    }
                }
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            ExportButton(
                label = "JSON Paylaş",
                modifier = Modifier.weight(1f),
                onClick = {
                    scope.launch {
                        val data = controller.loadChatsForExport()
                        if (data.isEmpty()) {
                            isExportError = true
                            exportStatus = "Dışa aktarılacak sohbet bulunamadı."
                        } else {
                            ChatExporter.shareText(context, "Titanium AI Sohbetleri (JSON)", ChatExporter.toJson(data), "application/json")
                            isExportError = false
                            exportStatus = "${data.size} sohbet JSON olarak paylaşıma açıldı."
                        }
                    }
                }
            )
            ExportButton(
                label = "JSON Kaydet",
                modifier = Modifier.weight(1f),
                onClick = {
                    scope.launch {
                        val data = controller.loadChatsForExport()
                        if (data.isEmpty()) {
                            isExportError = true
                            exportStatus = "Dışa aktarılacak sohbet bulunamadı."
                        } else {
                            pendingSaveContent = ChatExporter.toJson(data)
                            saveJsonLauncher.launch("titanium-ai-sohbetler.json")
                        }
                    }
                }
            )
        }

        if (!exportStatus.isNullOrBlank()) {
            Text(
                text = exportStatus.orEmpty(),
                style = MaterialTheme.typography.labelMedium,
                color = if (isExportError) palette.errorText else palette.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ExportButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = LocalTitaniumPalette.current
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Text(
            text = label,
            color = palette.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun DataAndAboutSection(
    controller: ChatController,
    settingsStore: SettingsStore,
    onReplayOnboarding: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val feedback = LocalTitaniumFeedback.current
    var confirmClear by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Veri Yönetimi ve Kurulum", style = MaterialTheme.typography.titleMedium, color = palette.onBackground)
        OutlinedButton(
            onClick = onReplayOnboarding,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Text("Kurulum Rehberini Tekrar Göster", color = palette.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        OutlinedButton(
            onClick = { confirmReset = true },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Text("Ayarları Sıfırla", color = palette.errorText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        OutlinedButton(
            onClick = { confirmClear = true },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Text("Tüm Sohbet Geçmişini Temizle", color = palette.errorText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

    HorizontalDivider(color = palette.outlineVariant)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Hakkında", style = MaterialTheme.typography.titleMedium, color = palette.onBackground)
        Text(
            text = "Titanium AI v${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onBackground
        )
        Text(
            text = "MIT Lisansı altında açık kaynak.",
            style = MaterialTheme.typography.labelMedium,
            color = palette.onSurfaceVariant
        )
        KeyLinkRow(label = "GitHub Deposu", url = "https://github.com/nameknow/titanium-ai")
    }

    if (confirmReset) {
        ConfirmDestructiveDialog(
            title = "Ayarlar sıfırlansın mı?",
            message = "Tema, efor, sistem talimatı ve arama tercihleri varsayılana döner. API anahtarlarınıza ve sohbetlerinize dokunulmaz.",
            confirmLabel = "Sıfırla",
            onDismiss = { confirmReset = false },
            onConfirm = {
                confirmReset = false
                val defaults = AppSettings()
                settingsStore.update { current ->
                    defaults.copy(activeModelId = current.activeModelId, onboardingDismissed = true)
                }
                feedback.showInfo("Ayarlar varsayılana döndürüldü", haptic = true)
            }
        )
    }

    if (confirmClear) {
        ConfirmDestructiveDialog(
            title = "Sohbet geçmişi silinsin mi?",
            message = "Tüm yerel sohbetler ve ekleri kalıcı olarak silinecek. API anahtarlarınız ve ayarlarınız korunur.",
            confirmLabel = "Sil",
            onDismiss = { confirmClear = false },
            onConfirm = {
                confirmClear = false
                controller.clearAllChats()
                feedback.showInfo("Tüm sohbetler temizlendi", haptic = true)
            }
        )
    }
}
