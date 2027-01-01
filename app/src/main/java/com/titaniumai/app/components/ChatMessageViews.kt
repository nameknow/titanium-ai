package com.titaniumai.app.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreHoriz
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.ChatExporter
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.ui.LocalTitaniumPalette
import kotlinx.coroutines.delay
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UserMessageBubble(
    msg: ChatMessage,
    isGenerating: Boolean,
    onEditAndResend: (String) -> Unit,
    onDelete: () -> Boolean
) {
    val palette = LocalTitaniumPalette.current
    val clipboard = LocalClipboardManager.current
    val feedback = LocalTitaniumFeedback.current
    var showMenu by remember(msg.id) { mutableStateOf(false) }
    var showEditDialog by remember(msg.id) { mutableStateOf(false) }
    var confirmDelete by remember(msg.id) { mutableStateOf(false) }

    Column(horizontalAlignment = Alignment.End, modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (!isGenerating) {
                Box {
                    IconButton(onClick = { showMenu = true }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.MoreHoriz,
                            contentDescription = "Mesaj seçenekleri",
                            tint = palette.onSurfaceVariant.copy(alpha = if (palette.isDark) 0.85f else 0.92f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(text = { Text("Kopyala") }, onClick = {
                            clipboard.setText(AnnotatedString(msg.content))
                            feedback.showInfo("Panoya kopyalandı", haptic = true)
                            showMenu = false
                        })
                        DropdownMenuItem(text = { Text("Düzenle ve Yeniden Gönder") }, onClick = {
                            showMenu = false
                            showEditDialog = true
                        })
                        DropdownMenuItem(text = { Text("Sil", color = palette.errorText) }, onClick = {
                            showMenu = false
                            confirmDelete = true
                        })
                    }
                }
            }
            Column(
                modifier = Modifier
                    .widthIn(max = 280.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(palette.surfaceContainerHigh)
                    .combinedClickable(
                        enabled = !isGenerating,
                        onClickLabel = "Mesaj seçenekleri",
                        onClick = { showMenu = true },
                        onLongClickLabel = "Mesaj seçenekleri",
                        onLongClick = { showMenu = true }
                    )
                    .padding(horizontal = 15.dp, vertical = 11.dp)
            ) {
                if (msg.attachmentNames.isNotEmpty()) {
                    Text(
                        text = msg.attachmentNames.joinToString(", "),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
                Text(msg.content, style = MaterialTheme.typography.bodyLarge, color = palette.onBackground)
            }
        }
    }

    if (showEditDialog) {
        var draft by remember(msg.id) { mutableStateOf(msg.content) }
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            containerColor = palette.surfaceContainer,
            titleContentColor = palette.onBackground,
            textContentColor = palette.onBackground,
            title = { Text("Mesajı Düzenle ve Yeniden Gönder") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    minLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Mesajı düzenle" }
                )
            },
            confirmButton = {
                TextButton(
                    enabled = draft.isNotBlank(),
                    onClick = {
                        showEditDialog = false
                        onEditAndResend(draft.trim())
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Yeniden Gönder") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showEditDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("İptal", color = palette.onSurfaceVariant) }
            }
        )
    }

    if (confirmDelete) {
        ConfirmDestructiveDialog(
            title = "Mesaj silinsin mi?",
            message = "Bu mesaj kalıcı olarak silinecek.",
            confirmLabel = "Sil",
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                if (onDelete()) feedback.showInfo("Mesaj silindi", haptic = true)
            }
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
    onDelete: () -> Boolean
) {
    val palette = LocalTitaniumPalette.current
    val clipboard = LocalClipboardManager.current
    val feedback = LocalTitaniumFeedback.current
    val context = LocalContext.current
    val streamingNow = isLast && isGenerating
    var showOverflow by remember(msg.id) { mutableStateOf(false) }
    var confirmDelete by remember(msg.id) { mutableStateOf(false) }
    var copied by remember(msg.id) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500L)
            copied = false
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (msg.contextOptimized || msg.contextDroppedCount > 0) {
            val ctxLabel = if (msg.contextDroppedCount > 0) "Önceki ${msg.contextDroppedCount} mesaj özetlendi"
            else "Mesaj bağlam sınırı için kısaltıldı"
            Text(
                text = ctxLabel,
                style = MaterialTheme.typography.labelMedium,
                color = palette.onSurfaceVariant.copy(alpha = if (palette.isDark) 0.85f else 0.92f),
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }

        ThinkingInlineRow(
            activePhase = msg.activePhase,
            thinking = msg.thinking,
            searchTrace = msg.searchTrace,
            thinkingSeconds = msg.thinkingSeconds,
            searchSourceCount = msg.searchSourceCount,
            thinkingForcedByModel = msg.thinkingForcedByModel,
            traceSteps = msg.traceSteps
        )

        val imageAttachments = remember(msg.attachments) {
            msg.attachments.filter { it.mimeType.startsWith("image/", ignoreCase = true) }
        }
        if (imageAttachments.isNotEmpty()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
            ) {
                imageAttachments.forEach { img -> GeneratedImageCard(attachment = img) }
            }
        }

        if (msg.content.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            if (msg.isError) Text(msg.content, style = MaterialTheme.typography.bodyLarge, color = palette.errorText)
            else {
                val citations = remember(msg.traceSteps, msg.searchTrace) {
                    msg.traceSteps.ifEmpty { com.titaniumai.app.ai.trace.TraceStepCodec.fromLegacyMarkdown(msg.searchTrace) }
                        .flatMap { it.sources }
                        .distinctBy { it.url }
                }
                MarkdownText(markdown = msg.content, citations = citations)
            }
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
            val tokenLine = if (msg.cachedInputTokens > 0) {
                "${fmt.format(msg.inputTokens)} giriş (${fmt.format(msg.cachedInputTokens)} önbellek) · ${fmt.format(msg.outputTokens)} çıkış token"
            } else {
                "${fmt.format(msg.inputTokens)} giriş · ${fmt.format(msg.outputTokens)} çıkış token"
            }
            Text(
                text = tokenLine,
                style = MaterialTheme.typography.labelMedium,
                color = palette.onSurfaceVariant.copy(alpha = if (palette.isDark) 0.85f else 0.92f),
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        if (!streamingNow && msg.content.isNotBlank()) {
            if (isLast) {
                Row {
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(msg.content))
                            copied = true
                            feedback.showInfo("Panoya kopyalandı", haptic = true)
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Rounded.Check else Icons.Outlined.ContentCopy,
                            contentDescription = if (copied) "Kopyalandı" else "Kopyala",
                            tint = if (copied) palette.accent else palette.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onRegenerate, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Outlined.Refresh, "Yeniden üret", tint = palette.onSurfaceVariant, modifier = Modifier.size(19.dp))
                    }
                    IconButton(
                        onClick = { ChatExporter.shareText(context, "Titanium AI Yanıtı", msg.content, "text/plain") },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Outlined.Share, "Paylaş", tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { confirmDelete = true }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Outlined.DeleteOutline, "Sil", tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            } else {
                Box {
                    IconButton(onClick = { showOverflow = true }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.MoreHoriz, "Mesaj işlemleri", tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                        DropdownMenuItem(text = { Text("Kopyala") }, onClick = {
                            clipboard.setText(AnnotatedString(msg.content))
                            feedback.showInfo("Panoya kopyalandı", haptic = true)
                            showOverflow = false
                        })
                        DropdownMenuItem(text = { Text("Paylaş") }, onClick = {
                            ChatExporter.shareText(context, "Titanium AI Yanıtı", msg.content, "text/plain")
                            showOverflow = false
                        })
                        DropdownMenuItem(text = { Text("Sil", color = palette.errorText) }, onClick = {
                            showOverflow = false
                            confirmDelete = true
                        })
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        ConfirmDestructiveDialog(
            title = "Mesaj silinsin mi?",
            message = "Bu asistan yanıtı kalıcı olarak silinecek.",
            confirmLabel = "Sil",
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                if (onDelete()) feedback.showInfo("Mesaj silindi", haptic = true)
            }
        )
    }
}
