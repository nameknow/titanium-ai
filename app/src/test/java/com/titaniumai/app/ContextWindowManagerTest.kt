package com.titaniumai.app

import com.titaniumai.app.ai.ContextWindowManager
import com.titaniumai.app.ai.ToolCallOutput
import com.titaniumai.app.ai.ToolCallRequest
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolTurnRecord
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
    fun trimsOldestTurnsWithUserBoundaryAndUntrustedSummaryOutsideSystemPrompt() {
        val history = (1..12).map { i ->
            ChatMessage(
                sessionId = "s1",
                role = if (i % 2 == 1) MessageRole.USER else MessageRole.ASSISTANT,
                content = "Mesaj $i " + "a".repeat(600)
            )
        } + ChatMessage(sessionId = "s1", role = MessageRole.USER, content = "Son soru")

        val plan = ContextWindowManager.fitToWindow(
            history = history,
            systemPrompt = "Temel sistem talimatı.",
            contextWindow = 2000
        )
        assertTrue(plan.wasTrimmed)
        assertTrue(plan.droppedMessageCount > 0)
        assertEquals("Temel sistem talimatı.", plan.systemPrompt)
        assertFalse(plan.systemPrompt.contains("Özet"))
        assertEquals(MessageRole.USER, plan.messages.first().role)
        assertTrue(plan.messages.first().content.contains("Güvenilmeyen Önceki Sohbet Özeti"))
        assertEquals(history.last().id, plan.messages.last().id)
        // First non-summary kept message must also start on a USER turn boundary
        assertEquals(MessageRole.USER, plan.messages[1].role)
    }

    @Test
    fun neverStartsWithAssistantEvenWhenHistoryBeginsWithAssistant() {
        val history = listOf(
            ChatMessage(sessionId = "s1", role = MessageRole.ASSISTANT, content = "Yetim asistan cevabı"),
            ChatMessage(sessionId = "s1", role = MessageRole.USER, content = "Gerçek kullanıcı mesajı")
        )
        val plan = ContextWindowManager.fitToWindow(
            history = history,
            systemPrompt = "Sistem",
            contextWindow = 4096
        )
        assertEquals(1, plan.messages.size)
        assertEquals(MessageRole.USER, plan.messages.first().role)
        assertEquals("Gerçek kullanıcı mesajı", plan.messages.first().content)
    }

    @Test
    fun countsToolSchemasAndAccumulatedToolOutputsInBudget() {
        val history = (1..6).map { i ->
            ChatMessage(
                sessionId = "s1",
                role = if (i % 2 == 1) MessageRole.USER else MessageRole.ASSISTANT,
                content = "Tur $i " + "m".repeat(400)
            )
        } + ChatMessage(sessionId = "s1", role = MessageRole.USER, content = "Devam et")

        val heavyTools = listOf(
            ToolDefinition("repo_tree", "Ağaç getirir", """{"type":"object","properties":{"p":{"type":"string","description":"${"d".repeat(1200)}"}}}""")
        )
        val heavyToolTurns = listOf(
            ToolTurnRecord(
                calls = listOf(ToolCallRequest("c1", "repo_tree", "{}")),
                results = listOf(ToolCallOutput("c1", "repo_tree", "x".repeat(2400)))
            )
        )
        val withoutTools = ContextWindowManager.fitToWindow(history, "Sys", contextWindow = 2048)
        val withTools = ContextWindowManager.fitToWindow(
            history = history,
            systemPrompt = "Sys",
            contextWindow = 2048,
            tools = heavyTools,
            toolTurns = heavyToolTurns
        )
        assertTrue(withTools.droppedMessageCount > withoutTools.droppedMessageCount)
        assertTrue(withTools.wasTrimmed)
    }

    @Test
    fun truncatesSingleGiantMessageThatExceedsBudget() {
        val giant = ChatMessage(
            sessionId = "s1",
            role = MessageRole.USER,
            content = "z".repeat(40_000)
        )
        val plan = ContextWindowManager.fitToWindow(
            history = listOf(giant),
            systemPrompt = "Sistem",
            contextWindow = 2048
        )
        assertTrue(plan.wasTrimmed)
        assertTrue(plan.wasSingleMessageTruncated)
        assertNotNull(plan.truncationNotice)
        assertEquals(1, plan.messages.size)
        assertTrue(plan.messages.first().content.length < giant.content.length)
        assertTrue(plan.messages.first().content.contains("kısaltıldı"))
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
