package com.titaniumai.app.components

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.ui.LocalTitaniumPalette
import java.text.NumberFormat
import java.util.Locale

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

@Composable
fun AssistantFlowItem(
    msg: ChatMessage,
    isLast: Boolean,
    isGenerating: Boolean,
    onRegenerate: () -> Unit,
    onContinue: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val clipboard = LocalClipboardManager.current
    val streamingNow = isLast && isGenerating

    Column(modifier = Modifier.fillMaxWidth()) {
        if (msg.contextOptimized) {
            Text(
                text = "Bağlam optimize edildi",
                style = MaterialTheme.typography.labelMedium,
                color = palette.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.padding(bottom = 4.dp)
            )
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
            if (msg.isError) {
                Text(msg.content, style = MaterialTheme.typography.bodyLarge, color = palette.errorText)
            } else {
                MarkdownText(markdown = msg.content)
            }
        }

        if (msg.isInterrupted && !streamingNow) {
            Spacer(modifier = Modifier.height(8.dp))
            InterruptedActionRow(
                reason = msg.errorMessage.ifBlank { "Bağlantı kesildi" },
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
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(
                    onClick = { clipboard.setText(AnnotatedString(msg.content)) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "Kopyala",
                        tint = palette.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (isLast) {
                    IconButton(onClick = onRegenerate, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Yeniden üret",
                            tint = palette.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InterruptedActionRow(
    reason: String,
    onContinue: () -> Unit,
    onRetry: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "Yanıt kesildi ($reason)",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.errorText
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Devam et",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = palette.onBackground,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onContinue)
                    .padding(vertical = 8.dp, horizontal = 4.dp)
            )
            Text(
                text = "|",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
            Text(
                text = "Yeniden dene",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = palette.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onRetry)
                    .padding(vertical = 8.dp, horizontal = 4.dp)
            )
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
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Kontroller ve Ekle",
                tint = palette.onBackground,
                modifier = Modifier.size(22.dp)
            )
        }

        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp, vertical = 12.dp)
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
                        Text(
                            text = "Titanium ile konuş...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.onSurfaceVariant
                        )
                    }
                    inner()
                }
            )
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(enabled = isGenerating || canSend, onClick = onSendOrStop)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (isGenerating || canSend) palette.primaryAction else palette.surfaceContainerHigh)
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
