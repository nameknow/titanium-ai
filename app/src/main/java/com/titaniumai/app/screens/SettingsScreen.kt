package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.LocalTitaniumFeedback
import com.titaniumai.app.components.TitaniumSegmentedRow
import com.titaniumai.app.components.TitaniumTextField
import com.titaniumai.app.data.AppSettings
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.HistoryImageLimit
import com.titaniumai.app.data.SettingsStore
import com.titaniumai.app.data.ThemeMode
import com.titaniumai.app.data.WebSearchProvider
import com.titaniumai.app.ui.LocalTitaniumPalette

@Composable
fun SettingsScreen(
    controller: ChatController,
    settingsStore: SettingsStore,
    onOpenDrawer: () -> Unit,
    onReplayOnboarding: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val feedback = LocalTitaniumFeedback.current
    val settings by settingsStore.settings.collectAsState()
    val defaultSystemPrompt = remember { AppSettings().systemPrompt }
    var systemPromptDraft by remember(settings.systemPrompt) { mutableStateOf(settings.systemPrompt) }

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

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(
                        value = settings.serifHeadingsInLight,
                        role = Role.Switch,
                        onValueChange = { enabled -> settingsStore.update { it.copy(serifHeadingsInLight = enabled) } }
                    )
                    .padding(vertical = 4.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Açık temada editöryal başlıklar", style = MaterialTheme.typography.bodyLarge, color = palette.onBackground)
                    Text("Açık temada Markdown başlıklarını serif yazı tipiyle gösterir.", style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
                }
                Switch(checked = settings.serifHeadingsInLight, onCheckedChange = null)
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
                TitaniumTextField(
                    value = systemPromptDraft,
                    onValueChange = { systemPromptDraft = it },
                    label = "Varsayılan sistem talimatı",
                    placeholder = "Asistanın genel davranışını yazın...",
                    singleLine = false,
                    minLines = 4,
                    maxLines = 8
                )
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = { systemPromptDraft = defaultSystemPrompt },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Varsayılana Dön", color = palette.onSurfaceVariant)
                    }
                    Button(
                        onClick = {
                            settingsStore.update { it.copy(systemPrompt = systemPromptDraft.trim()) }
                            feedback.showInfo("Sistem talimatı kaydedildi")
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primaryAction,
                            contentColor = palette.onPrimaryAction
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("Talimatı Kaydet") }
                }
            }

            HorizontalDivider(color = palette.outlineVariant)

            ExportChatsSection(controller = controller)

            HorizontalDivider(color = palette.outlineVariant)

            DataAndAboutSection(
                controller = controller,
                settingsStore = settingsStore,
                onReplayOnboarding = onReplayOnboarding
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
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
        TitaniumSegmentedRow(
            options = options,
            selected = selected,
            labelOf = labelOf,
            onSelect = onSelect
        )
    }
}
