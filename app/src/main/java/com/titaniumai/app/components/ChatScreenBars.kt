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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.ui.LocalTitaniumPalette

@Composable
internal fun ChatTopHeaderBar(
    activeModel: ModelSpec,
    onOpenDrawer: () -> Unit,
    onOpenModelPicker: () -> Unit,
    onNewChat: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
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
                .widthIn(max = 228.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(palette.surfaceContainer)
                .border(1.dp, palette.outlineVariant, RoundedCornerShape(999.dp))
                .clickable(onClick = onOpenModelPicker)
                .padding(start = 8.dp, end = 10.dp, top = 7.dp, bottom = 7.dp)
        ) {
            BrandIcon(brand = resolveModelBrand(activeModel), size = 16.dp)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = activeModel.displayName,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(modifier = Modifier.width(2.dp))
            Icon(Icons.Rounded.KeyboardArrowDown, "Model seç", tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onNewChat, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Outlined.Edit, contentDescription = "Yeni Sohbet", tint = palette.onBackground, modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
internal fun ChatNoticeBanner(
    notice: String,
    onDismiss: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.surfaceContainerHigh)
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
    ) {
        Text(text = notice, style = MaterialTheme.typography.labelMedium, color = palette.errorText, modifier = Modifier.weight(1f))
        IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Rounded.Close, contentDescription = "Uyarıyı kapat", tint = palette.onSurfaceVariant, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun DraftAttachmentsStrip(
    attachments: List<AttachmentItem>,
    onRemove: (AttachmentItem) -> Unit
) {
    val palette = LocalTitaniumPalette.current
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
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surfaceContainerHigh)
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
