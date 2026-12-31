package com.titaniumai.app.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.ChatExporter
import com.titaniumai.app.data.HistoryImageLimit
import com.titaniumai.app.data.SettingsStore
import com.titaniumai.app.data.ThemeMode
import com.titaniumai.app.data.WebSearchProvider
import com.titaniumai.app.ui.LocalTitaniumPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    controller: ChatController,
    settingsStore: SettingsStore,
    onOpenDrawer: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by settingsStore.settings.collectAsState()
    var systemPromptDraft by remember(settings.systemPrompt) { mutableStateOf(settings.systemPrompt) }
    var confirmClear by remember { mutableStateOf(false) }
    var exportStatus by remember { mutableStateOf<String?>(null) }
    var pendingSaveContent by remember { mutableStateOf<String?>(null) }

    val saveMarkdownLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        val content = pendingSaveContent
        pendingSaveContent = null
        if (uri != null && content != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { ChatExporter.writeToUri(context, uri, content) }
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
                exportStatus = if (ok) "JSON dışa aktarımı kaydedildi." else "Dosya kaydedilemedi."
            }
        }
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
            Text("Ayarlar", style = MaterialTheme.typography.titleMedium, color = palette.onBackground, modifier = Modifier.padding(horizontal = 12.dp))
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            SegmentedChoiceSection(
                title = "Görünüm",
                options = ThemeMode.entries,
                selected = settings.themeMode,
                labelOf = { it.label },
                onSelect = { mode -> settingsStore.update { it.copy(themeMode = mode) } }
            )

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Açık temada editöryal başlıklar", style = MaterialTheme.typography.bodyLarge, color = palette.onBackground)
                    Text("Açık temada Markdown başlıklarını serif yazı tipiyle gösterir.", style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
                }
                Switch(
                    checked = settings.serifHeadingsInLight,
                    onCheckedChange = { enabled -> settingsStore.update { it.copy(serifHeadingsInLight = enabled) } }
                )
            }

            HorizontalDivider(color = palette.outlineVariant)

            SegmentedChoiceSection(
                title = "Web Arama Sağlayıcısı",
                subtitle = "API ekranında Brave veya Tavily anahtarı ekliyse seçili sağlayıcı kullanılır; anahtar yoksa DuckDuckGo yedek olarak çalışır.",
                options = WebSearchProvider.entries,
                selected = settings.webSearchProvider,
                labelOf = { it.label },
                onSelect = { prov -> settingsStore.update { it.copy(webSearchProvider = prov) } }
            )

            SegmentedChoiceSection(
                title = "Geçmişte Gönderilecek Görsel Sayısı",
                subtitle = "Çok turlu sohbetlerde modele yeniden iletilecek görsel sayısını sınırlar (varsayılan: Son 2).",
                options = HistoryImageLimit.entries,
                selected = settings.historyImageLimit,
                labelOf = { it.label },
                onSelect = { limit -> settingsStore.update { it.copy(historyImageLimit = limit) } }
            )

            HorizontalDivider(color = palette.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Sistem Talimatı", style = MaterialTheme.typography.titleMedium, color = palette.onBackground)
                OutlinedTextField(
                    value = systemPromptDraft,
                    onValueChange = { systemPromptDraft = it },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { settingsStore.update { it.copy(systemPrompt = systemPromptDraft.trim()) } },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primaryAction,
                        contentColor = palette.onPrimaryAction
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.align(Alignment.End)
                ) { Text("Talimatı Kaydet") }
            }

            HorizontalDivider(color = palette.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Sohbet Geçmişini Dışa Aktar", style = MaterialTheme.typography.titleMedium, color = palette.onBackground)
                Text(
                    text = "Tüm yerel sohbetlerinizi Markdown (.md) veya JSON (.json) biçiminde paylaşabilir ya da cihazınıza kaydedebilirsiniz.",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val data = controller.loadChatsForExport()
                                if (data.isEmpty()) exportStatus = "Dışa aktarılacak sohbet bulunamadı."
                                else {
                                    ChatExporter.shareText(context, "Titanium AI Sohbetleri (Markdown)", ChatExporter.toMarkdown(data), "text/markdown")
                                    exportStatus = "${data.size} sohbet Markdown olarak paylaşıma açıldı."
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Markdown Paylaş", color = palette.onBackground) }

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val data = controller.loadChatsForExport()
                                if (data.isEmpty()) exportStatus = "Dışa aktarılacak sohbet bulunamadı."
                                else {
                                    pendingSaveContent = ChatExporter.toMarkdown(data)
                                    saveMarkdownLauncher.launch("titanium-ai-sohbetler.md")
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text(".md Kaydet", color = palette.onBackground) }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val data = controller.loadChatsForExport()
                                if (data.isEmpty()) exportStatus = "Dışa aktarılacak sohbet bulunamadı."
                                else {
                                    ChatExporter.shareText(context, "Titanium AI Sohbetleri (JSON)", ChatExporter.toJson(data), "application/json")
                                    exportStatus = "${data.size} sohbet JSON olarak paylaşıma açıldı."
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("JSON Paylaş", color = palette.onBackground) }

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val data = controller.loadChatsForExport()
                                if (data.isEmpty()) exportStatus = "Dışa aktarılacak sohbet bulunamadı."
                                else {
                                    pendingSaveContent = ChatExporter.toJson(data)
                                    saveJsonLauncher.launch("titanium-ai-sohbetler.json")
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text(".json Kaydet", color = palette.onBackground) }
                }

                if (!exportStatus.isNullOrBlank()) {
                    Text(exportStatus.orEmpty(), style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
                }
            }

            HorizontalDivider(color = palette.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Veri Yönetimi", style = MaterialTheme.typography.titleMedium, color = palette.onBackground)
                OutlinedButton(onClick = { confirmClear = true }, shape = RoundedCornerShape(12.dp)) {
                    Text("Tüm Sohbet Geçmişini Temizle", color = palette.errorText)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Sohbet geçmişi silinsin mi?") },
            text = { Text("Tüm yerel sohbetler kalıcı olarak silinecek. API anahtarlarınız ve ayarlarınız korunur.") },
            confirmButton = {
                TextButton(onClick = {
                    controller.clearAllChats()
                    confirmClear = false
                }) { Text("Sil", color = palette.errorText) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("İptal") } }
        )
    }
}

@Composable
private fun <T> SegmentedChoiceSection(
    title: String,
    subtitle: String? = null,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = palette.onBackground)
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .border(1.dp, palette.outlineVariant, RoundedCornerShape(14.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { item ->
                val isSel = item == selected
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) palette.primaryAction else palette.background)
                        .clickable { onSelect(item) }
                        .padding(vertical = 10.dp, horizontal = 2.dp)
                ) {
                    Text(
                        text = labelOf(item),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSel) palette.onPrimaryAction else palette.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
