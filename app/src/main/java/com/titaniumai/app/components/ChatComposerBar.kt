package com.titaniumai.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.titaniumai.app.ui.LocalTitaniumPalette

@Composable
internal fun InterruptedActionRow(
    reason: String,
    isErrorStyle: Boolean,
    onContinue: () -> Unit,
    onRetry: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = reason,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isErrorStyle) palette.errorText else palette.onSurfaceVariant
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onContinue,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = "Devam et",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.onBackground
                )
            }
            if (isErrorStyle) {
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "Yeniden dene",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.onSurfaceVariant
                    )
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
    val shape = RoundedCornerShape(28.dp)
    Row(
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .clip(shape)
            .background(palette.surfaceContainer)
            .then(
                if (!palette.isDark) Modifier.border(1.dp, palette.outlineVariant, shape)
                else Modifier
            )
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        IconButton(onClick = onOpenControls, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Rounded.Add, "Kontroller ve Ekle", tint = palette.onBackground, modifier = Modifier.size(22.dp))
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
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Mesaj yaz" },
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
