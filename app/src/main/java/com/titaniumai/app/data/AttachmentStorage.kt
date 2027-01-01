package com.titaniumai.app.data

import android.content.Context
import android.util.Base64
import java.io.File
import java.util.UUID

internal object AttachmentStorage {
    private const val MAX_BASE64_CACHE_ENTRIES: Int = 12
    const val DRAFT_DIR_NAME: String = "draft_attachments"
    const val COMMITTED_DIR_NAME: String = "attachments"

    private val base64CacheLock = Any()
    private val base64LruCache = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > MAX_BASE64_CACHE_ENTRIES
    }

    fun saveCommittedFile(context: Context, name: String, mimeType: String, bytes: ByteArray): StoredAttachment {
        val dir = File(context.filesDir, COMMITTED_DIR_NAME).apply { mkdirs() }
        val safeName = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64)
        val file = File(dir, "${UUID.randomUUID()}_$safeName")
        file.writeBytes(bytes)
        return StoredAttachment(name = safeName, mimeType = mimeType, filePath = file.absolutePath)
    }

    fun persistDraftFile(context: Context, name: String, bytes: ByteArray): String {
        val dir = File(context.cacheDir, DRAFT_DIR_NAME).apply { mkdirs() }
        val safeName = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64)
        val file = File(dir, "${UUID.randomUUID()}_$safeName")
        file.writeBytes(bytes)
        return file.absolutePath
    }

    fun commitDraftAttachments(context: Context, items: List<AttachmentItem>): List<AttachmentItem> {
        if (items.isEmpty()) return emptyList()
        val draftDir = File(context.cacheDir, DRAFT_DIR_NAME)
        val targetDir = File(context.filesDir, COMMITTED_DIR_NAME).apply { mkdirs() }
        return items.map { item ->
            val srcPath = item.filePath ?: return@map item
            val src = File(srcPath)
            if (!src.exists() || src.parentFile?.absolutePath != draftDir.absolutePath) return@map item
            val dest = File(targetDir, src.name)
            val moved = src.renameTo(dest) || runCatching {
                src.copyTo(dest, overwrite = true)
                src.delete()
                true
            }.getOrDefault(false)
            if (moved) item.copy(filePath = dest.absolutePath) else item
        }
    }

    fun cleanupOrphanFiles(context: Context, referencedPaths: Set<String>): Int {
        var deleted = 0
        val committedDir = File(context.filesDir, COMMITTED_DIR_NAME)
        if (committedDir.exists()) {
            committedDir.listFiles().orEmpty().forEach { file ->
                if (file.isFile && file.absolutePath !in referencedPaths) {
                    if (file.delete()) deleted++
                }
            }
        }
        val draftDir = File(context.cacheDir, DRAFT_DIR_NAME)
        if (draftDir.exists()) {
            val staleThreshold = System.currentTimeMillis() - 60_000L
            draftDir.listFiles().orEmpty().forEach { file ->
                if (file.isFile && file.lastModified() < staleThreshold) {
                    if (file.delete()) deleted++
                }
            }
        }
        return deleted
    }

    fun hydrate(stored: StoredAttachment, maxTextChars: Int): AttachmentItem? = runCatching {
        val file = File(stored.filePath)
        if (!file.exists() || !file.isFile) return null
        if (stored.mimeType.startsWith("image/", ignoreCase = true)) {
            val cacheKey = "${file.absolutePath}:${file.lastModified()}:${file.length()}"
            val encoded = synchronized(base64CacheLock) { base64LruCache[cacheKey] }
                ?: Base64.encodeToString(file.readBytes(), Base64.NO_WRAP).also { b64 ->
                    synchronized(base64CacheLock) { base64LruCache[cacheKey] = b64 }
                }
            AttachmentItem(stored.name, stored.mimeType, base64Data = encoded, filePath = stored.filePath)
        } else {
            val text = String(file.readBytes(), Charsets.UTF_8)
            AttachmentItem(
                name = stored.name,
                mimeType = stored.mimeType,
                textContent = text.take(maxTextChars),
                filePath = stored.filePath,
                wasTruncated = text.length > maxTextChars
            )
        }
    }.getOrNull()

    fun hydrateHistoryAttachments(
        history: List<ChatMessage>,
        preloaded: Map<String, List<AttachmentItem>>,
        imageLimit: HistoryImageLimit,
        maxTextChars: Int
    ): Map<String, List<AttachmentItem>> {
        var remainingImages = imageLimit.maxImages ?: Int.MAX_VALUE
        val result = linkedMapOf<String, List<AttachmentItem>>()
        for (i in history.lastIndex downTo 0) {
            val msg = history[i]
            val ready = preloaded[msg.id]
            val items = if (!ready.isNullOrEmpty()) {
                ready.filter { att ->
                    if (!att.isImage) true
                    else if (remainingImages > 0) { remainingImages--; true }
                    else false
                }
            } else if (msg.attachments.isNotEmpty()) {
                msg.attachments.mapNotNull { stored ->
                    val isImg = stored.mimeType.startsWith("image/", ignoreCase = true)
                    if (isImg) {
                        if (remainingImages <= 0) return@mapNotNull null
                        remainingImages--
                    }
                    hydrate(stored, maxTextChars)
                }
            } else {
                emptyList()
            }
            if (items.isNotEmpty()) result[msg.id] = items
        }
        return result
    }

    fun deleteFiles(paths: List<String>) {
        paths.forEach { path ->
            try { File(path).delete() } catch (_: Throwable) {}
        }
    }
}
