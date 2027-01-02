package com.titaniumai.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.titaniumai.app.ai.ContextBreakdown
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContextInspectorSheet(
    breakdown: ContextBreakdown,
    canCompact: Boolean,
    isCompacting: Boolean,
    onDismiss: () -> Unit,
    onCompact: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surfaceContainer,
        contentColor = palette.onBackground,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        ContextInspectorContent(
            breakdown = breakdown,
            canCompact = canCompact,
            isCompacting = isCompacting,
            onDismiss = onDismiss,
            onCompact = onCompact
        )
    }
}

@Composable
internal fun ContextInspectorContent(
    breakdown: ContextBreakdown,
    canCompact: Boolean,
    isCompacting: Boolean,
    onDismiss: () -> Unit,
    onCompact: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val fmt = NumberFormat.getIntegerInstance(Locale.forLanguageTag("tr-TR"))
    val cardShape = RoundedCornerShape(14.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 22.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Outlined.Insights, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "Bağlam Müfettişi",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = palette.onBackground,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Close, "Kapat", tint = palette.onSurfaceVariant)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(palette.surfaceContainerHigh)
                .titaniumCardBorder(palette, cardShape)
                .padding(14.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Bağlam Doluluğu",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.onBackground
                )
                Text(
                    text = "%${breakdown.fillPercent} · ${fmt.format(breakdown.totalTokens)} / ${fmt.format(breakdown.contextWindow)} token",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (breakdown.isNearLimit) palette.errorText else palette.accent
                )
            }
            LinearProgressIndicator(
                progress = { breakdown.fillRatio },
                color = if (breakdown.isNearLimit) palette.errorText else palette.accent,
                trackColor = palette.outlineVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(999.dp))
            )
            if (breakdown.isNearLimit) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.WarningAmber, null, tint = palette.errorText, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Bağlam penceresi %80 eşiğine yaklaştı. Sıkıştırma önerilir.",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.errorText
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(palette.surfaceContainerHigh)
                .titaniumCardBorder(palette, cardShape)
                .padding(14.dp)
        ) {
            ContextLayerRow("Sistem", breakdown.systemTokens, fmt)
            ContextLayerRow("Proje", breakdown.projectTokens, fmt)
            ContextLayerRow("Hafıza", breakdown.memoryTokens, fmt)
            ContextLayerRow("Özet", breakdown.summaryTokens, fmt)
            ContextLayerRow("Mesajlar", breakdown.messagesTokens, fmt)
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = onCompact,
            enabled = canCompact && !isCompacting,
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.primaryAction,
                contentColor = palette.onPrimaryAction
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            if (isCompacting) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = palette.onPrimaryAction,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text("Oturum sıkıştırılıyor...")
            } else {
                Icon(Icons.Outlined.Compress, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Bağlamı Sıkıştır")
            }
        }
    }
}

@Composable
private fun ContextLayerRow(
    label: String,
    tokens: Int,
    fmt: NumberFormat
) {
    val palette = LocalTitaniumPalette.current
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = palette.onBackground)
        Text(
            text = "${fmt.format(tokens)} token",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = palette.onSurfaceVariant
        )
    }
}
