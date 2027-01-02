package com.titaniumai.app.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.ChatExporter
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.MemoryCategory
import com.titaniumai.app.ui.LocalTitaniumPalette
import kotlinx.coroutines.delay

@Composable
internal fun AssistantMessageActions(
    msg: ChatMessage,
    isLast: Boolean,
    hasActiveProject: Boolean,
    onRegenerate: () -> Unit,
    onRequestDelete: () -> Unit,
    onSaveToProjectNote: ((title: String, content: String) -> Unit)? = null,
    onSaveToMemory: ((category: MemoryCategory, content: String) -> Unit)? = null,
    onForkFromHere: (() -> Unit)? = null
) {
    val palette = LocalTitaniumPalette.current
    val clipboard = LocalClipboardManager.current
    val feedback = LocalTitaniumFeedback.current
    val context = LocalContext.current
    var showOverflow by remember(msg.id) { mutableStateOf(false) }
    var showSaveNoteDialog by remember(msg.id) { mutableStateOf(false) }
    var showSaveMemoryDialog by remember(msg.id) { mutableStateOf(false) }
    var copied by remember(msg.id) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500L)
            copied = false
        }
    }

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
            Box {
                IconButton(onClick = { showOverflow = true }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.MoreHoriz, "Diğer işlemler", tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
                AssistantOverflowMenu(
                    expanded = showOverflow,
                    includeCommon = false,
                    hasActiveProject = hasActiveProject,
                    hasSaveNote = onSaveToProjectNote != null,
                    hasSaveMemory = onSaveToMemory != null,
                    hasFork = onForkFromHere != null,
                    onDismiss = { showOverflow = false },
                    onCopy = {},
                    onShare = {},
                    onSaveProjectNote = {
                        showOverflow = false
                        showSaveNoteDialog = true
                    },
                    onSaveMemory = {
                        showOverflow = false
                        showSaveMemoryDialog = true
                    },
                    onFork = {
                        showOverflow = false
                        onForkFromHere?.invoke()
                    },
                    onDelete = {
                        showOverflow = false
                        onRequestDelete()
                    }
                )
            }
        }
    } else {
        Box {
            IconButton(onClick = { showOverflow = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.MoreHoriz, "Mesaj işlemleri", tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
            AssistantOverflowMenu(
                expanded = showOverflow,
                includeCommon = true,
                hasActiveProject = hasActiveProject,
                hasSaveNote = onSaveToProjectNote != null,
                hasSaveMemory = onSaveToMemory != null,
                hasFork = onForkFromHere != null,
                onDismiss = { showOverflow = false },
                onCopy = {
                    clipboard.setText(AnnotatedString(msg.content))
                    feedback.showInfo("Panoya kopyalandı", haptic = true)
                    showOverflow = false
                },
                onShare = {
                    ChatExporter.shareText(context, "Titanium AI Yanıtı", msg.content, "text/plain")
                    showOverflow = false
                },
                onSaveProjectNote = {
                    showOverflow = false
                    showSaveNoteDialog = true
                },
                onSaveMemory = {
                    showOverflow = false
                    showSaveMemoryDialog = true
                },
                onFork = {
                    showOverflow = false
                    onForkFromHere?.invoke()
                },
                onDelete = {
                    showOverflow = false
                    onRequestDelete()
                }
            )
        }
    }

    if (showSaveNoteDialog && onSaveToProjectNote != null) {
        SaveToProjectNoteDialog(
            initialContent = msg.content,
            onDismiss = { showSaveNoteDialog = false },
            onConfirm = { title, content ->
                showSaveNoteDialog = false
                onSaveToProjectNote(title, content)
                feedback.showInfo("Proje notuna kaydedildi", haptic = true)
            }
        )
    }

    if (showSaveMemoryDialog && onSaveToMemory != null) {
        SaveToMemoryDialog(
            initialContent = msg.content,
            onDismiss = { showSaveMemoryDialog = false },
            onConfirm = { category, content ->
                showSaveMemoryDialog = false
                onSaveToMemory(category, content)
                feedback.showInfo("Yerel hafızaya eklendi", haptic = true)
            }
        )
    }
}

@Composable
private fun AssistantOverflowMenu(
    expanded: Boolean,
    includeCommon: Boolean,
    hasActiveProject: Boolean,
    hasSaveNote: Boolean,
    hasSaveMemory: Boolean,
    hasFork: Boolean,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onSaveProjectNote: () -> Unit,
    onSaveMemory: () -> Unit,
    onFork: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (includeCommon) {
            DropdownMenuItem(text = { Text("Kopyala") }, onClick = onCopy)
            DropdownMenuItem(text = { Text("Paylaş") }, onClick = onShare)
        }
        if (hasSaveNote && hasActiveProject) {
            DropdownMenuItem(text = { Text("Proje Notuna Kaydet") }, onClick = onSaveProjectNote)
        }
        if (hasSaveMemory) {
            DropdownMenuItem(text = { Text("Hafızaya Ekle") }, onClick = onSaveMemory)
        }
        if (hasFork) {
            DropdownMenuItem(text = { Text("Buradan Dallandır") }, onClick = onFork)
        }
        DropdownMenuItem(
            text = { Text("Sil", color = palette.errorText) },
            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = palette.errorText) },
            onClick = onDelete
        )
    }
}
