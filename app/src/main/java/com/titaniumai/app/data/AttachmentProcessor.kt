package com.titaniumai.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

sealed interface AttachmentProcessResult {
    data class Success(val item: AttachmentItem) : AttachmentProcessResult
    data class Rejected(val reason: String) : AttachmentProcessResult
}

object AttachmentProcessor {
    const val MAX_FILE_BYTES: Long = 5L * 1024L * 1024L
    const val MAX_IMAGE_EDGE: Int = 1536
    const val JPEG_QUALITY: Int = 85
    const val MAX_TEXT_CHARS: Int = 40_000

    val SUPPORTED_TEXT_EXTENSIONS: Set<String> = setOf(
        "txt", "md", "kt", "java", "py", "js", "ts", "json", "xml",
        "yaml", "yml", "csv", "html", "css", "sql", "sh", "rs", "go", "c", "cpp"
    )

    private val BLOCKED_BINARY_EXTENSIONS: Set<String> = setOf(
        "pdf", "zip", "rar", "7z", "tar", "gz", "apk", "exe", "bin",
        "doc", "docx", "xls", "xlsx", "ppt", "pptx", "mp3", "mp4", "mov", "avi", "wav", "so", "jar"
    )

    fun validateSize(sizeBytes: Long): String? {
        if (sizeBytes > MAX_FILE_BYTES) {
            val mb = String.format("%.1f", sizeBytes / (1024.0 * 1024.0))
            return "Dosya 5 MB sınırını aşıyor ($mb MB). Daha küçük bir dosya seçin."
        }
        return null
    }

    fun extensionOf(fileName: String): String {
        val dot = fileName.lastIndexOf('.')
        return if (dot in 0 until fileName.lastIndex) fileName.substring(dot + 1).lowercase() else ""
    }

    fun isSupportedTextFile(fileName: String, mimeType: String?): Boolean {
        val ext = extensionOf(fileName)
        if (ext in BLOCKED_BINARY_EXTENSIONS) return false
        if (ext in SUPPORTED_TEXT_EXTENSIONS) return true
        val mime = mimeType?.lowercase().orEmpty()
        if (mime.contains("pdf") || mime.contains("zip") || mime.contains("octet-stream")) return false
        return mime.startsWith("text/") || mime == "application/json" || mime == "application/xml"
    }

    fun looksBinary(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return false
        // Check common binary signatures: PDF, ZIP/DOCX/APK, PNG, ELF, GZIP
        if (bytes.size >= 4) {
            if (bytes[0] == 0x25.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x44.toByte() && bytes[3] == 0x46.toByte()) return true
            if (bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() && bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()) return true
            if (bytes[0] == 0x7F.toByte() && bytes[1] == 0x45.toByte() && bytes[2] == 0x4C.toByte() && bytes[3] == 0x46.toByte()) return true
        }
        val sampleLen = minOf(bytes.size, 4096)
        var nonTextCount = 0
        for (i in 0 until sampleLen) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) return true
            if (b < 0x09 || (b in 0x0E..0x1F)) nonTextCount++
        }
        return nonTextCount.toDouble() / sampleLen > 0.15
    }

    fun computeTargetDimensions(width: Int, height: Int, maxEdge: Int = MAX_IMAGE_EDGE): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return width to height
        val longest = max(width, height)
        if (longest <= maxEdge) return width to height
        val scale = maxEdge.toDouble() / longest.toDouble()
        val targetW = (width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (height * scale).roundToInt().coerceAtLeast(1)
        return targetW to targetH
    }

    fun calculateInSampleSize(width: Int, height: Int, maxEdge: Int = MAX_IMAGE_EDGE): Int {
        var inSample = 1
        var halfW = width / 2
        var halfH = height / 2
        while (max(halfW, halfH) / inSample >= maxEdge) {
            inSample *= 2
        }
        return inSample.coerceAtLeast(1)
    }

    fun validateVisionSupport(attachments: List<AttachmentItem>, supportsVision: Boolean, modelName: String): String? {
        if (!supportsVision && attachments.any { it.isImage }) {
            return "$modelName görsel desteklemiyor. Görsel göndermek için Vision destekli bir model seçin."
        }
        return null
    }

    fun processUri(
        context: Context,
        uri: Uri,
        isImageRequest: Boolean,
        supportsVision: Boolean,
        modelName: String
    ): AttachmentProcessResult {
        val resolver = context.contentResolver
        val detectedMime = resolver.getType(uri)
        var displayName = if (isImageRequest) "gorsel.jpg" else "dosya.txt"
        var declaredSize = -1L

        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !c.isNull(nameIdx)) displayName = c.getString(nameIdx)
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) declaredSize = c.getLong(sizeIdx)
                }
            }
        }

        val effectiveMime = detectedMime ?: if (isImageRequest) "image/jpeg" else "application/octet-stream"
        val isImage = isImageRequest || effectiveMime.startsWith("image/", ignoreCase = true)

        if (isImage) {
            if (!supportsVision) {
                return AttachmentProcessResult.Rejected(
                    "$modelName görsel desteklemiyor. Görsel eklemek için Vision destekli bir model seçin."
                )
            }
            if (declaredSize > MAX_FILE_BYTES * 4L) {
                return AttachmentProcessResult.Rejected("Görsel dosyası çok büyük (20 MB üzeri). Daha küçük bir görsel seçin.")
            }
            return processImageUri(context, uri, displayName)
        }

        validateSize(declaredSize)?.let { return AttachmentProcessResult.Rejected(it) }

        if (!isSupportedTextFile(displayName, effectiveMime)) {
            val ext = extensionOf(displayName).ifBlank { effectiveMime }
            return AttachmentProcessResult.Rejected(
                "Bu dosya türü desteklenmiyor ($ext). PDF/ZIP/ikili dosyalar yerine metin/kod dosyaları (.txt, .md, .kt, .py, .json vb.) ekleyin."
            )
        }

        val rawBytes = readBoundedBytes(resolver, uri) ?: return AttachmentProcessResult.Rejected(
            "Dosya 5 MB sınırını aşıyor veya okunamadı."
        )
        validateSize(rawBytes.size.toLong())?.let { return AttachmentProcessResult.Rejected(it) }

        if (looksBinary(rawBytes)) {
            return AttachmentProcessResult.Rejected(
                "$displayName ikili (binary) içerik barındırıyor ve düz metin olarak desteklenmiyor."
            )
        }

        val text = String(rawBytes, Charsets.UTF_8).take(MAX_TEXT_CHARS)
        val savedPath = persistFile(context, displayName, text.toByteArray(Charsets.UTF_8))
        return AttachmentProcessResult.Success(
            AttachmentItem(
                name = displayName,
                mimeType = "text/plain",
                textContent = text,
                filePath = savedPath
            )
        )
    }

    fun processCameraBitmap(
        context: Context,
        bitmap: Bitmap,
        supportsVision: Boolean,
        modelName: String
    ): AttachmentProcessResult {
        if (!supportsVision) {
            return AttachmentProcessResult.Rejected(
                "$modelName görsel desteklemiyor. Kamera görüntüsü için Vision destekli bir model seçin."
            )
        }
        val scaled = scaleBitmap(bitmap)
        val bytes = compressJpeg(scaled)
        if (scaled !== bitmap) scaled.recycle()
        validateSize(bytes.size.toLong())?.let { return AttachmentProcessResult.Rejected(it) }

        val savedPath = persistFile(context, "kamera.jpg", bytes)
        return AttachmentProcessResult.Success(
            AttachmentItem(
                name = "kamera.jpg",
                mimeType = "image/jpeg",
                base64Data = Base64.encodeToString(bytes, Base64.NO_WRAP),
                filePath = savedPath
            )
        )
    }

    fun hydrate(stored: StoredAttachment): AttachmentItem? = runCatching {
        val file = File(stored.filePath)
        if (!file.exists() || !file.isFile) return null
        val bytes = file.readBytes()
        if (stored.mimeType.startsWith("image/", ignoreCase = true)) {
            AttachmentItem(
                name = stored.name,
                mimeType = stored.mimeType,
                base64Data = Base64.encodeToString(bytes, Base64.NO_WRAP),
                filePath = stored.filePath
            )
        } else {
            AttachmentItem(
                name = stored.name,
                mimeType = stored.mimeType,
                textContent = String(bytes, Charsets.UTF_8).take(MAX_TEXT_CHARS),
                filePath = stored.filePath
            )
        }
    }.getOrNull()

    fun deleteFiles(paths: List<String>) {
        paths.forEach { path -> runCatching { File(path).delete() } }
    }

    private fun processImageUri(context: Context, uri: Uri, displayName: String): AttachmentProcessResult {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return AttachmentProcessResult.Rejected("Görsel çözümlenemedi. Geçerli bir görsel dosyası seçin.")
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_IMAGE_EDGE)
        }
        val decoded = runCatching {
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        }.getOrNull() ?: return AttachmentProcessResult.Rejected("Görsel belleğe yüklenemedi.")

        val scaled = scaleBitmap(decoded)
        val jpegBytes = compressJpeg(scaled)
        if (scaled !== decoded) scaled.recycle()
        decoded.recycle()

        validateSize(jpegBytes.size.toLong())?.let { return AttachmentProcessResult.Rejected(it) }

        val jpegName = displayName.substringBeforeLast('.') + ".jpg"
        val savedPath = persistFile(context, jpegName, jpegBytes)
        return AttachmentProcessResult.Success(
            AttachmentItem(
                name = jpegName,
                mimeType = "image/jpeg",
                base64Data = Base64.encodeToString(jpegBytes, Base64.NO_WRAP),
                filePath = savedPath
            )
        )
    }

    private fun scaleBitmap(source: Bitmap): Bitmap {
        val (targetW, targetH) = computeTargetDimensions(source.width, source.height, MAX_IMAGE_EDGE)
        if (targetW == source.width && targetH == source.height) return source
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }

    private fun compressJpeg(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        return out.toByteArray()
    }

    private fun readBoundedBytes(resolver: android.content.ContentResolver, uri: Uri): ByteArray? = runCatching {
        resolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0L
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > MAX_FILE_BYTES) return null
                out.write(buf, 0, read)
            }
            out.toByteArray()
        }
    }.getOrNull()

    private fun persistFile(context: Context, name: String, bytes: ByteArray): String {
        val dir = File(context.filesDir, "attachments").apply { mkdirs() }
        val safeName = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64)
        val file = File(dir, "${UUID.randomUUID()}_$safeName")
        file.writeBytes(bytes)
        return file.absolutePath
    }
}
