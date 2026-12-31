package com.titaniumai.app.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.ChatExporter
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.ui.LocalTitaniumPalette
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UserMessageBubble(
    msg: ChatMessage,
    isGenerating: Boolean,
    onEditAndResend: (String) -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val clipboard = LocalClipboardManager.current
    var showMenu by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }

    Column(horizontalAlignment = Alignment.End, modifier = Modifier.fillMaxWidth()) {
        Box {
            Column(
                modifier = Modifier
                    .widthIn(max = 292.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(palette.surfaceContainerHigh)
                    .combinedClickable(
                        enabled = !isGenerating,
                        onClick = {},
                        onLongClick = { showMenu = true }
                    )
                    .padding(horizontal = 15.dp, vertical = 11.dp)
            ) {
                if (msg.attachmentNames.isNotEmpty()) {
                    Text(msg.attachmentNames.joinToString(", "), style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(4.dp))
                }
                Text(msg.content, style = MaterialTheme.typography.bodyLarge, color = palette.onBackground)
            }
            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                DropdownMenuItem(text = { Text("Kopyala") }, onClick = {
                    clipboard.setText(AnnotatedString(msg.content))
                    showMenu = false
                })
                DropdownMenuItem(text = { Text("Düzenle ve Yeniden Gönder") }, onClick = {
                    showMenu = false
                    showEditDialog = true
                })
                DropdownMenuItem(text = { Text("Sil", color = palette.errorText) }, onClick = {
                    showMenu = false
                    onDelete()
                })
            }
        }
    }

    if (showEditDialog) {
        var draft by remember(msg.id) { mutableStateOf(msg.content) }
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Mesajı Düzenle ve Yeniden Gönder") },
            text = {
                OutlinedTextField(value = draft, onValueChange = { draft = it }, minLines = 3, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                TextButton(enabled = draft.isNotBlank(), onClick = {
                    showEditDialog = false
                    onEditAndResend(draft.trim())
                }) { Text("Yeniden Gönder") }
            },
            dismissButton = { TextButton(onClick = { showEditDialog = false }) { Text("İptal") } }
        )
    }
}

@Composable
fun AssistantFlowItem(
    msg: ChatMessage,
    isLast: Boolean,
    isGenerating: Boolean,
    onRegenerate: () -> Unit,
    onContinue: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val streamingNow = isLast && isGenerating
    var showOverflow by remember(msg.id) { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (msg.contextOptimized || msg.contextDroppedCount > 0) {
            val ctxLabel = if (msg.contextDroppedCount > 0) "Önceki ${msg.contextDroppedCount} mesaj özetlendi"
            else "Mesaj bağlam sınırı için kısaltıldı"
            Text(ctxLabel, style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant.copy(alpha = 0.8f), modifier = Modifier.padding(bottom = 4.dp))
        }

        ThinkingInlineRow(
            activePhase = msg.activePhase,
            thinking = msg.thinking,
            searchTrace = msg.searchTrace,
            thinkingSeconds = msg.thinkingSeconds,
            searchSourceCount = msg.searchSourceCount
        )

        if (msg.content.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            if (msg.isError) Text(msg.content, style = MaterialTheme.typography.bodyLarge, color = palette.errorText)
            else MarkdownText(markdown = msg.content)
        }

        if ((msg.isInterrupted || msg.isTruncated) && !msg.isError && !streamingNow) {
            Spacer(modifier = Modifier.height(8.dp))
            InterruptedActionRow(
                reason = if (msg.isTruncated && !msg.isInterrupted) "Yanıt uzunluk sınırına ulaştı"
                else msg.errorMessage.ifBlank { "Yanıt yarıda kesildi" },
                isErrorStyle = msg.isInterrupted,
                onContinue = onContinue,
                onRetry = onRegenerate
            )
        }

        if (!streamingNow && (msg.inputTokens > 0 || msg.outputTokens > 0)) {
            val fmt = NumberFormat.getIntegerInstance(Locale.forLanguageTag("tr-TR"))
            Text(
                text = "${fmt.format(msg.inputTokens)} giriş · ${fmt.format(msg.outputTokens)} çıkış token",
                style = MaterialTheme.typography.labelMedium,
                color = palette.onSurfaceVariant.copy(alpha = 0.78f),
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        if (!streamingNow && msg.content.isNotBlank()) {
            if (isLast) {
                Row {
                    IconButton(onClick = { clipboard.setText(AnnotatedString(msg.content)) }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Outlined.ContentCopy, "Kopyala", tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onRegenerate, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Outlined.Refresh, "Yeniden üret", tint = palette.onSurfaceVariant, modifier = Modifier.size(19.dp))
                    }
                    IconButton(onClick = { ChatExporter.shareText(context, "Titanium AI Yanıtı", msg.content, "text/plain") }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Outlined.Share, "Paylaş", tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Outlined.DeleteOutline, "Sil", tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            } else {
                Box {
                    IconButton(onClick = { showOverflow = true }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.MoreHoriz, "Mesaj işlemleri", tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                        DropdownMenuItem(text = { Text("Kopyala") }, onClick = { clipboard.setText(AnnotatedString(msg.content)); showOverflow = false })
                        DropdownMenuItem(text = { Text("Paylaş") }, onClick = { ChatExporter.shareText(context, "Titanium AI Yanıtı", msg.content, "text/plain"); showOverflow = false })
                        DropdownMenuItem(text = { Text("Sil", color = palette.errorText) }, onClick = { showOverflow = false; onDelete() })
                    }
                }
            }
        }
    }
}

@Composable
private fun InterruptedActionRow(
    reason: String,
    isErrorStyle: Boolean,
    onContinue: () -> Unit,
    onRetry: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = reason,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isErrorStyle) palette.errorText else palette.onSurfaceVariant
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Devam et",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = palette.onBackground,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onContinue)
                    .padding(vertical = 10.dp, horizontal = 6.dp)
            )
            if (isErrorStyle) {
                Text(text = "|", style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
                Text(
                    text = "Yeniden dene",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onRetry)
                        .padding(vertical = 10.dp, horizontal = 6.dp)
                )
            }
        }
    }
}

@Composable
fun ChatComposerBar(
    inputText: String,
    onInputChange: (String) -> Unit,
    canSend: Boolean,
    isGenerating: Boolean,
    onOpenControls: () -> Unit,
    onSendOrStop: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    Row(
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(palette.surfaceContainer)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        IconButton(onClick = onOpenControls, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Rounded.Add, "Kontroller ve Ekle", tint = palette.onBackground, modifier = Modifier.size(22.dp))
        }
        Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.weight(1f).padding(horizontal = 6.dp, vertical = 12.dp)) {
            BasicTextField(
                value = inputText,
                onValueChange = onInputChange,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.onBackground),
                cursorBrush = SolidColor(palette.onBackground),
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    if (inputText.isEmpty()) Text("Titanium ile konuş...", style = MaterialTheme.typography.bodyLarge, color = palette.onSurfaceVariant)
                    inner()
                }
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(48.dp).clip(CircleShape).clickable(enabled = isGenerating || canSend, onClick = onSendOrStop)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(40.dp).clip(CircleShape).background(if (isGenerating || canSend) palette.primaryAction else palette.surfaceContainerHigh)
            ) {
                Icon(
                    imageVector = if (isGenerating) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                    contentDescription = if (isGenerating) "Durdur" else "Gönder",
                    tint = if (isGenerating || canSend) palette.onPrimaryAction else palette.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
