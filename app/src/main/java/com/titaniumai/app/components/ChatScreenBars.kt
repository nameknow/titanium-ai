package com.titaniumai.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.NoticeTone
import com.titaniumai.app.data.UiNotice
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder

@Composable
internal fun ChatTopHeaderBar(
    activeModel: ModelSpec,
    onOpenDrawer: () -> Unit,
    onOpenModelPicker: () -> Unit,
    onNewChat: () -> Unit,
    onOpenContextInspector: (() -> Unit)? = null,
    isContextNearLimit: Boolean = false
) {
    val palette = LocalTitaniumPalette.current
    val pillLabel = activeModel.displayName
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        IconButton(onClick = onOpenDrawer, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Rounded.Menu, contentDescription = "Menü", tint = palette.onBackground)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .widthIn(max = 204.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(palette.surfaceContainer)
                .border(1.dp, palette.outlineVariant, RoundedCornerShape(999.dp))
                .semantics {
                    role = Role.Button
                    contentDescription = "Aktif seçim: $pillLabel. Değiştirmek için dokunun"
                }
                .clickable(onClick = onOpenModelPicker)
                .padding(start = 10.dp, end = 10.dp, top = 7.dp, bottom = 7.dp)
        ) {
            BrandIcon(brand = resolveModelBrand(activeModel), size = 16.dp)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = pillLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(modifier = Modifier.width(2.dp))
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onOpenContextInspector != null) {
                IconButton(onClick = onOpenContextInspector, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Insights,
                        contentDescription = "Bağlam Müfettişi",
                        tint = if (isContextNearLimit) palette.errorText else palette.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            IconButton(onClick = onNewChat, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.Edit, contentDescription = "Yeni Sohbet", tint = palette.onBackground, modifier = Modifier.size(21.dp))
            }
        }
    }
}

@Composable
internal fun ChatNoticeBanner(
    notice: UiNotice,
    onDismiss: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val warningColor = if (palette.isDark) Color(0xFFE6A23C) else Color(0xFFB45309)
    val accentColor = when (notice.tone) {
        NoticeTone.INFO -> palette.onBackground
        NoticeTone.WARNING -> warningColor
        NoticeTone.ERROR -> palette.errorText
    }
    val icon = when (notice.tone) {
        NoticeTone.INFO -> Icons.Outlined.Info
        NoticeTone.WARNING -> Icons.Outlined.WarningAmber
        NoticeTone.ERROR -> Icons.Outlined.ErrorOutline
    }
    val shape = RoundedCornerShape(12.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(shape)
            .background(palette.surfaceContainerHigh)
            .titaniumCardBorder(palette, shape)
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = notice.message,
            style = MaterialTheme.typography.labelMedium,
            color = accentColor,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Rounded.Close, contentDescription = "Bildirimi kapat", tint = palette.onSurfaceVariant, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun DraftAttachmentsStrip(
    attachments: List<AttachmentItem>,
    onRemove: (AttachmentItem) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val shape = RoundedCornerShape(12.dp)
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
    ) {
        items(attachments) { item ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(shape)
                    .background(palette.surfaceContainerHigh)
                    .titaniumCardBorder(palette, shape)
                    .padding(start = 10.dp, end = 2.dp)
            ) {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    Text(item.name, style = MaterialTheme.typography.labelMedium, color = palette.onBackground, maxLines = 1)
                    if (item.wasTruncated) {
                        Text(
                            text = "İlk 40.000 karakter aktarıldı",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
                IconButton(onClick = { onRemove(item) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Close, "Kaldır", tint = palette.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}
