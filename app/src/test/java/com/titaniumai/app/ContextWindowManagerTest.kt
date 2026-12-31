package com.titaniumai.app

import com.titaniumai.app.ai.ContextWindowManager
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextWindowManagerTest {

    @Test
    fun estimateTokensUsesCharsOverFour() {
        assertEquals(0, ContextWindowManager.estimateTokens(""))
        assertEquals(1, ContextWindowManager.estimateTokens("a"))
        assertEquals(1, ContextWindowManager.estimateTokens("abcd"))
        assertEquals(2, ContextWindowManager.estimateTokens("abcde"))
        assertEquals(25, ContextWindowManager.estimateTokens("x".repeat(100)))
    }

    @Test
    fun fitsUnderEightyPercentWithoutTrimming() {
        val history = listOf(
            ChatMessage(sessionId = "s1", role = MessageRole.USER, content = "Merhaba"),
            ChatMessage(sessionId = "s1", role = MessageRole.ASSISTANT, content = "Nasıl yardımcı olabilirim?")
        )
        val plan = ContextWindowManager.fitToWindow(
            history = history,
            systemPrompt = "Kısa sistem promptu.",
            contextWindow = 4096
        )
        assertFalse(plan.wasTrimmed)
        assertEquals(0, plan.droppedMessageCount)
        assertEquals(2, plan.messages.size)
        assertEquals("Kısa sistem promptu.", plan.systemPrompt)
    }

    @Test
    fun trimsOldestTurnsWhenOverEightyPercentBudgetAndAddsSummary() {
        val history = (1..12).map { i ->
            ChatMessage(
                sessionId = "s1",
                role = if (i % 2 == 1) MessageRole.USER else MessageRole.ASSISTANT,
                content = "Mesaj $i " + "a".repeat(600)
            )
        }
        val plan = ContextWindowManager.fitToWindow(
            history = history,
            systemPrompt = "Temel sistem talimatı.",
            contextWindow = 2000
        )
        assertTrue(plan.wasTrimmed)
        assertTrue(plan.droppedMessageCount > 0)
        assertTrue(plan.messages.size < history.size)
        assertEquals(history.last().id, plan.messages.last().id)
        assertTrue(plan.systemPrompt.contains("Temel sistem talimatı."))
        assertTrue(plan.systemPrompt.contains("Bağlam Özeti"))
    }

    @Test
    fun imageAttachmentsCountTowardTokenEstimate() {
        val msg = ChatMessage(sessionId = "s1", role = MessageRole.USER, content = "Bak")
        val noImg = ContextWindowManager.estimateMessageTokens(msg, emptyList())
        val withImg = ContextWindowManager.estimateMessageTokens(
            msg,
            listOf(AttachmentItem(name = "foto.jpg", mimeType = "image/jpeg", base64Data = "abc"))
        )
        assertTrue(withImg - noImg >= 800)
    }
}
