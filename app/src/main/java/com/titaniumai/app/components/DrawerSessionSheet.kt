package com.titaniumai.app.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.ChatSession
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DrawerSessionRow(
    session: ChatSession,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onTogglePin: () -> Unit,
    onRequestRename: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    var showMenu by remember(session.id) { mutableStateOf(false) }
    val rowShape = RoundedCornerShape(12.dp)
    val rowBg = if (isSelected) {
        palette.surfaceContainerHigh
    } else {
        palette.background.copy(alpha = if (palette.isDark) 0.42f else 0.72f)
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(rowShape)
                .background(rowBg)
                .titaniumCardBorder(palette, rowShape)
                .semantics { selected = isSelected }
                .combinedClickable(
                    onClick = onSelect,
                    onLongClickLabel = "Sohbet seçenekleri",
                    onLongClick = { showMenu = true }
                )
                .padding(start = 10.dp, end = 2.dp)
        ) {
            Icon(
                imageVector = if (session.isPinned) Icons.Outlined.PushPin else Icons.Outlined.ChatBubbleOutline,
                contentDescription = if (session.isPinned) "Sabitlenmiş sohbet" else null,
                tint = if (session.isPinned) palette.onBackground else palette.onSurfaceVariant,
                modifier = Modifier.size(if (session.isPinned) 15.dp else 16.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = session.title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (isSelected || session.isPinned) FontWeight.Medium else FontWeight.Normal
                ),
                color = palette.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box {
                IconButton(
                    onClick = { showMenu = true },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Sohbet seçenekleri",
                        tint = palette.onSurfaceVariant.copy(alpha = if (palette.isDark) 0.8f else 1f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(if (session.isPinned) "Sabitlemeyi Kaldır" else "Sabitle") },
                        leadingIcon = { Icon(Icons.Outlined.PushPin, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            showMenu = false
                            onTogglePin()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Yeniden Adlandır") },
                        leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            showMenu = false
                            onRequestRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Sil", color = palette.errorText) },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                tint = palette.errorText,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            showMenu = false
                            onRequestDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun RenameSessionSheet(
    session: ChatSession,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var titleDraft by remember(session.id) { mutableStateOf(session.title) }
    var touched by remember(session.id) { mutableStateOf(false) }
    val trimmed = titleDraft.trim()
    val showEmptyError = touched && trimmed.isEmpty()

    TitaniumSheetSurface(
        title = "Sohbeti Yeniden Adlandır",
        subtitle = "En fazla 60 karakter kullanabilirsiniz.",
        onDismiss = onDismiss
    ) {
        TitaniumTextField(
            value = titleDraft,
            onValueChange = {
                touched = true
                if (it.length <= 60) titleDraft = it
            },
            label = "Sohbet Başlığı",
            placeholder = "Yeni başlık girin",
            isError = showEmptyError,
            supportingText = if (showEmptyError) "Sohbet başlığı boş veya yalnızca boşluk olamaz." else null
        )
        TitaniumSheetActions(
            confirmLabel = "Kaydet",
            confirmEnabled = trimmed.isNotEmpty(),
            onCancel = onDismiss,
            onConfirm = { onConfirm(trimmed) }
        )
    }
}
