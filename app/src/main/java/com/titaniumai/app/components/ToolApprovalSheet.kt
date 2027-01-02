package com.titaniumai.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.titaniumai.app.ai.ToolApprovalDecision
import com.titaniumai.app.ai.ToolApprovalRequest
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolApprovalSheet(
    request: ToolApprovalRequest,
    onDecision: (ToolApprovalDecision) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val feedback = LocalTitaniumFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirmTrust by remember(request) { mutableStateOf(false) }
    val summaryShape = RoundedCornerShape(12.dp)

    ModalBottomSheet(
        onDismissRequest = {
            onDecision(ToolApprovalDecision.DENY)
            feedback.showInfo("Araç çağrısı reddedildi")
        },
        sheetState = sheetState,
        containerColor = palette.surfaceContainer,
        contentColor = palette.onBackground,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Shield,
                    contentDescription = null,
                    tint = palette.onBackground,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = if (request.allowTrustServer) "MCP Araç Çalıştırma Onayı" else "Veri Güvenliği Onayı",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.onBackground
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(summaryShape)
                    .background(palette.surfaceContainerHigh)
                    .titaniumCardBorder(palette, summaryShape)
                    .padding(12.dp)
            ) {
                Text(
                    text = if (request.allowTrustServer) {
                        "${request.serverName} sunucusunda \"${request.remoteToolName}\" aracı çalıştırılmak isteniyor."
                    } else {
                        "${request.serverName}: \"${request.remoteToolName}\" aracı çalıştırılmak isteniyor."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onBackground
                )
                Text(
                    text = request.reason.ifBlank {
                        "Bu işlem harici serviste veri okuyabilir veya değiştirebilir. Parametreleri onaylamadan önce inceleyin."
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Parametreler",
                style = MaterialTheme.typography.labelMedium,
                color = palette.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 180.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.codeSurface)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                Text(
                    text = request.argumentsPreview,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    ),
                    color = palette.onBackground
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = {
                        onDecision(ToolApprovalDecision.DENY)
                        feedback.showInfo("Araç çağrısı reddedildi")
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "Reddet",
                        color = palette.errorText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = { onDecision(ToolApprovalDecision.ALLOW_ONCE) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primaryAction,
                        contentColor = palette.onPrimaryAction
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "İzin ver",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (request.allowTrustServer) {
                Spacer(modifier = Modifier.height(4.dp))

                TextButton(
                    onClick = { confirmTrust = true },
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "Bu sunucuya güven",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (confirmTrust) {
        ConfirmDestructiveDialog(
            title = "${request.serverName} güvenilsin mi?",
            message = "Bu sunucudaki tüm araçlar bundan sonra onay sorulmadan otomatik çalıştırılacak. Bunu MCP ekranından istediğin zaman değiştirebilirsin.",
            confirmLabel = "Evet, Güven",
            onDismiss = { confirmTrust = false },
            onConfirm = {
                confirmTrust = false
                onDecision(ToolApprovalDecision.TRUST_SERVER)
                feedback.showInfo("${request.serverName} güvenilen olarak ayarlandı", haptic = true)
            }
        )
    }
}
