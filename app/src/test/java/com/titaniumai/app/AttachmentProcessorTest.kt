package com.titaniumai.app

import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.AttachmentProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentProcessorTest {

    @Test
    fun enforcesFiveMegabyteLimit() {
        assertNull(AttachmentProcessor.validateSize(1024L))
        assertNull(AttachmentProcessor.validateSize(AttachmentProcessor.MAX_FILE_BYTES))
        assertNotNull(AttachmentProcessor.validateSize(AttachmentProcessor.MAX_FILE_BYTES + 1L))
    }

    @Test
    fun acceptsSupportedTextExtensionsAndRejectsPdfOrZip() {
        assertTrue(AttachmentProcessor.isSupportedTextFile("MainActivity.kt", "text/plain"))
        assertTrue(AttachmentProcessor.isSupportedTextFile("schema.json", "application/json"))
        assertTrue(AttachmentProcessor.isSupportedTextFile("notes.md", null))
        assertFalse(AttachmentProcessor.isSupportedTextFile("report.pdf", "application/pdf"))
        assertFalse(AttachmentProcessor.isSupportedTextFile("archive.zip", "application/zip"))
        assertFalse(AttachmentProcessor.isSupportedTextFile("app.apk", "application/octet-stream"))
    }

    @Test
    fun detectsBinaryPayloadsSafely() {
        val pdfHeader = "%PDF-1.7\n...".toByteArray()
        val zipHeader = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
        val plainKotlin = "package com.titaniumai.app\nfun main() = println(\"ok\")".toByteArray()

        assertTrue(AttachmentProcessor.looksBinary(pdfHeader))
        assertTrue(AttachmentProcessor.looksBinary(zipHeader))
        assertFalse(AttachmentProcessor.looksBinary(plainKotlin))
    }

    @Test
    fun computesTargetDimensionsWithin1536MaxEdge() {
        assertEquals(800 to 600, AttachmentProcessor.computeTargetDimensions(800, 600))
        val (w, h) = AttachmentProcessor.computeTargetDimensions(4000, 2000)
        assertEquals(1536, w)
        assertEquals(768, h)
    }

    @Test
    fun blocksImageAttachmentsWhenModelDoesNotSupportVision() {
        val img = AttachmentItem(name = "foto.jpg", mimeType = "image/jpeg", base64Data = "abc")
        val txt = AttachmentItem(name = "kod.kt", mimeType = "text/plain", textContent = "val a = 1")

        assertNotNull(AttachmentProcessor.validateVisionSupport(listOf(img), supportsVision = false, modelName = "GPT-OSS"))
        assertNull(AttachmentProcessor.validateVisionSupport(listOf(img), supportsVision = true, modelName = "Claude"))
        assertNull(AttachmentProcessor.validateVisionSupport(listOf(txt), supportsVision = false, modelName = "GPT-OSS"))
    }
}
