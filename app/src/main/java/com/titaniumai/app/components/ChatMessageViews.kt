package com.titaniumai.app.components

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.ui.LocalTitaniumPalette

@Composable
fun UserMessageBubble(msg: ChatMessage) {
    val palette = LocalTitaniumPalette.current
    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .widthIn(max = 292.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(palette.surfaceContainerHigh)
                .padding(horizontal = 15.dp, vertical = 11.dp)
        ) {
            if (msg.attachmentNames.isNotEmpty()) {
                Text(msg.attachmentNames.joinToString(", "), style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
                Spacer(modifier = Modifier.height(4.dp))
            }
            Text(msg.content, style = MaterialTheme.typography.bodyLarge, color = palette.onBackground)
        }
    }
}

@Composable
fun AssistantFlowItem(
    msg: ChatMessage,
    isLast: Boolean,
    isGenerating: Boolean,
    onRegenerate: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val clipboard = LocalClipboardManager.current

    Column(modifier = Modifier.fillMaxWidth()) {
        ThinkingInlineRow(
            activePhase = msg.activePhase,
            thinking = msg.thinking,
            searchTrace = msg.searchTrace,
            thinkingSeconds = msg.thinkingSeconds,
            searchSourceCount = msg.searchSourceCount
        )

        if (msg.content.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            if (msg.isError) {
                Text(msg.content, style = MaterialTheme.typography.bodyLarge, color = palette.errorText)
            } else {
                MarkdownText(markdown = msg.content)
            }

            if (!(isLast && isGenerating)) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { clipboard.setText(AnnotatedString(msg.content)) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Kopyala", tint = palette.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    }
                    if (isLast) {
                        IconButton(onClick = onRegenerate, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Yeniden üret", tint = palette.onSurfaceVariant, modifier = Modifier.size(17.dp))
                        }
                    }
                }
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
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        IconButton(onClick = onOpenControls, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Rounded.Add, contentDescription = "Kontroller ve Ekle", tint = palette.onBackground, modifier = Modifier.size(22.dp))
        }

        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp, vertical = 10.dp)
        ) {
            BasicTextField(
                value = inputText,
                onValueChange = onInputChange,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.onBackground),
                cursorBrush = SolidColor(palette.onBackground),
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    if (inputText.isEmpty()) {
                        Text("Titanium ile konuş...", style = MaterialTheme.typography.bodyLarge, color = palette.onSurfaceVariant)
                    }
                    inner()
                }
            )
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (isGenerating || canSend) palette.primaryAction else palette.surfaceContainerHigh)
                .clickable(enabled = isGenerating || canSend, onClick = onSendOrStop)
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

fun readUriAsAttachment(context: Context, uri: Uri, isImage: Boolean): AttachmentItem? {
    return runCatching {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: if (isImage) "image/jpeg" else "text/plain"
        val name = resolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (c.moveToFirst() && idx >= 0) c.getString(idx) else null
        } ?: if (isImage) "gorsel.jpg" else "dosya.txt"

        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        if (mime.startsWith("image/")) {
            AttachmentItem(name = name, mimeType = mime, base64Data = Base64.encodeToString(bytes, Base64.NO_WRAP))
        } else {
            AttachmentItem(name = name, mimeType = mime, textContent = String(bytes, Charsets.UTF_8).take(12_000))
        }
    }.getOrNull()
}
