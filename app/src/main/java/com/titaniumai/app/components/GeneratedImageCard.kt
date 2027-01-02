package com.titaniumai.app.components

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.titaniumai.app.data.StoredAttachment
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun GeneratedImageCard(
    attachment: StoredAttachment,
    modifier: Modifier = Modifier
) {
    val palette = LocalTitaniumPalette.current
    val feedback = LocalTitaniumFeedback.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var bitmap by remember(attachment.filePath) { mutableStateOf<Bitmap?>(null) }
    var missing by remember(attachment.filePath) { mutableStateOf(false) }
    var showFullscreen by remember(attachment.filePath) { mutableStateOf(false) }

    val triggerSave: () -> Unit = {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { saveImageToGallery(context, attachment) }
            if (ok) feedback.showInfo("Görsel galeriye kaydedildi", haptic = true)
            else feedback.showError("Görsel kaydedilemedi")
        }
    }
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) triggerSave()
        else feedback.showError("Depolama izni verilmedi; Paylaş ile kaydedebilirsiniz.")
    }

    LaunchedEffect(attachment.filePath) {
        val loaded = withContext(Dispatchers.IO) { decodeSampledBitmap(attachment.filePath, maxDim = 1280) }
        bitmap = loaded
        missing = loaded == null
    }

    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.surfaceContainer)
            .titaniumCardBorder(palette, shape)
    ) {
        when {
            bitmap != null -> {
                val bmp = bitmap!!
                val ratio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()).coerceIn(0.6f, 2.0f)
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = attachment.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(ratio)
                        .clickable { showFullscreen = true }
                )
            }
            missing -> {
                Text(
                    text = "Görsel dosyası cihazda bulunamadı (${attachment.name}).",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp)
                )
            }
            else -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp)
                        .background(palette.surfaceContainerHigh)
                ) {
                    Text("Görsel yükleniyor...", style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
                }
            }
        }

        if (!missing) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                TextButton(
                    onClick = {
                        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                            androidx.core.content.ContextCompat.checkSelfPermission(
                                context, android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                        ) {
                            permissionLauncher.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        } else {
                            triggerSave()
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.Download, null, tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Kaydet", style = MaterialTheme.typography.labelMedium, color = palette.onBackground)
                }
                TextButton(
                    onClick = {
                        val shared = shareImageFile(context, attachment)
                        if (!shared) feedback.showError("Görsel paylaşılamadı")
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.Share, null, tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Paylaş", style = MaterialTheme.typography.labelMedium, color = palette.onBackground)
                }
            }
        }
    }

    if (showFullscreen && bitmap != null) {
        Dialog(
            onDismissRequest = { showFullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.94f))
                    .clickable { showFullscreen = false }
            ) {
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = attachment.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                )
                IconButton(
                    onClick = { showFullscreen = false },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .size(48.dp)
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Kapat", tint = Color.White)
                }
            }
        }
    }
}

private fun decodeSampledBitmap(path: String, maxDim: Int): Bitmap? {
    val file = File(path)
    if (!file.exists() || !file.isFile) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while ((bounds.outWidth / sample) > maxDim || (bounds.outHeight / sample) > maxDim) {
        sample *= 2
    }
    return runCatching {
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()
}

private fun saveImageToGallery(context: Context, attachment: StoredAttachment): Boolean {
    val file = File(attachment.filePath)
    if (!file.exists()) return false
    return runCatching {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, attachment.name.ifBlank { "titanium_image.png" })
            put(MediaStore.Images.Media.MIME_TYPE, attachment.mimeType.ifBlank { "image/png" })
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/TitaniumAI")
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        context.contentResolver.openOutputStream(uri)?.use { out ->
            file.inputStream().use { it.copyTo(out) }
        } ?: return false
        true
    }.getOrDefault(false)
}

private fun shareImageFile(context: Context, attachment: StoredAttachment): Boolean {
    val file = File(attachment.filePath)
    if (!file.exists()) return false
    return runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = attachment.mimeType.ifBlank { "image/png" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Görseli Paylaş"))
        true
    }.getOrDefault(false)
}
