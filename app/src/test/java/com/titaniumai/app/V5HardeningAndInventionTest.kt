package com.titaniumai.app

import com.titaniumai.app.ai.WebPageReader
import com.titaniumai.app.ai.prompt.DynamicTurnContextBuilder
import com.titaniumai.app.ai.prompt.StaticPromptBuilder
import com.titaniumai.app.ai.search.EvidencePacker
import com.titaniumai.app.ai.search.QueryIntent
import com.titaniumai.app.ai.tools.ResolvedSkills
import com.titaniumai.app.components.InlineToken
import com.titaniumai.app.components.MarkdownParser
import com.titaniumai.app.components.MdBlock
import com.titaniumai.app.data.ThinkingStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class V5HardeningAndInventionTest {

    @Test
    fun multiCitationBracketsParseIntoSeparateClickableBadges() {
        val tokens = MarkdownParser.parseInlineTokens("Veriler doğrulandı [1, 2, 3] ve [4].")
        val indices = tokens.filterIsInstance<InlineToken.Citation>().map { it.index }
        assertEquals(listOf(1, 2, 3, 4), indices)
    }

    @Test
    fun markdownTablePreservesPipesInsideInlineCodeAndEscapedPipes() {
        val md = """
            | Özellik | İfade |
            | --- | --- |
            | Union | `Int | String` |
            | Kaçış | A \| B |
        """.trimIndent()
        val blocks = MarkdownParser.parseBlocks(md)
        val table = blocks.filterIsInstance<MdBlock.Table>().single()
        assertEquals(2, table.headers.size)
        assertEquals("`Int | String`", table.rows[0][1])
        assertEquals("A | B", table.rows[1][1])
    }

    @Test
    fun evidencePackerDoesNotMisclassifyDurationQuestionAsPrice() {
        assertEquals(QueryIntent.GENERAL, EvidencePacker.classifyIntent("Bu uçuş ne kadar sürer?"))
        assertEquals(QueryIntent.GENERAL, EvidencePacker.classifyIntent("Bu program ne kadar hızlı?"))
        assertEquals(QueryIntent.GENERAL, EvidencePacker.classifyIntent("Bu tatil kaç gün sürer?"))
        assertEquals(QueryIntent.PRICE_SHOPPING, EvidencePacker.classifyIntent("RTX 5070 ne kadar"))
        assertEquals(QueryIntent.PRICE_SHOPPING, EvidencePacker.classifyIntent("RTX 5070 güncel ne kadar"))
        assertEquals(QueryIntent.PRICE_SHOPPING, EvidencePacker.classifyIntent("RTX 5070 ne kadara satılıyor?"))
    }

    @Test
    fun citationRangeBracketsExpandIntoSeparateBadges() {
        val tokens = MarkdownParser.parseInlineTokens("Kaynaklar [1-3] ve [5–6].")
        val indices = tokens.filterIsInstance<InlineToken.Citation>().map { it.index }
        assertEquals(listOf(1, 2, 3, 5, 6), indices)
    }

    @Test
    fun searchFirstRunnerInjectsNoEvidenceContextOnFailure() = kotlinx.coroutines.test.runTest {
        val failingSearcher = com.titaniumai.app.ai.WebSearcher(
            httpRequester = { _, _, _, _ -> com.titaniumai.app.ai.WebHttpResponse(503, """{"error":"down"}""") }
        )
        val result = com.titaniumai.app.ai.search.SearchFirstRunner.run(
            prompt = "bugün haberler",
            webSearcher = failingSearcher,
            provider = com.titaniumai.app.data.WebSearchProvider.DUCKDUCKGO
        )
        assertTrue(result.evidence.formattedContext.contains("WEB_KANIT_YOK"))
    }

    @Test
    fun mcpSchemaTrimmerPrunesObjectsPastMaxDepth() {
        val deepJson = """{"type":"object","properties":{"a":{"type":"object","properties":{"b":{"type":"object","properties":{"secret":{"type":"string","description":"deep"}}}}}}}"""
        val parsed = com.titaniumai.app.ai.JsonSafe.parse(deepJson) as kotlinx.serialization.json.JsonObject
        val trimmed = com.titaniumai.app.ai.McpSchemaTrimmer.trimSchema(parsed)
        assertFalse(trimmed.contains("secret"))
        assertTrue(trimmed.contains("\"type\":\"object\""))
    }

    @Test
    fun inventionModeInjectsOnlyInDynamicContextKeepingStaticPromptCacheHot() {
        val staticBalanced = StaticPromptBuilder.build(
            baseSystemPrompt = "",
            todayProvider = { "2027-01-01" }
        )
        val staticAgain = StaticPromptBuilder.build(
            baseSystemPrompt = "",
            todayProvider = { "2027-01-01" }
        )
        assertEquals(staticBalanced, staticAgain)
        assertFalse(staticBalanced.contains("Keşif Modu"))

        val dynBalanced = DynamicTurnContextBuilder.build(
            detectedRepo = null,
            resolvedSkills = ResolvedSkills(emptyList(), ""),
            thinkingStyle = ThinkingStyle.BALANCED
        )
        val dynInvention = DynamicTurnContextBuilder.build(
            detectedRepo = null,
            resolvedSkills = ResolvedSkills(emptyList(), ""),
            thinkingStyle = ThinkingStyle.INVENTION
        )
        assertFalse(dynBalanced.contains("Keşif Modu"))
        assertTrue(dynInvention.contains(DynamicTurnContextBuilder.INVENTION_DISCIPLINE_BLOCK))
        assertTrue(dynInvention.contains("Tersine Çevirme"))
    }

    @Test
    fun webPageReaderBlocksPrivateLoopbackIpv6MappedAndDnsFailure() {
        assertTrue(WebPageReader.isBlockedAddress(InetAddress.getByName("127.0.0.1")))
        assertTrue(WebPageReader.isBlockedAddress(InetAddress.getByName("10.0.0.5")))
        assertTrue(WebPageReader.isBlockedAddress(InetAddress.getByName("192.168.1.10")))
        assertTrue(WebPageReader.isBlockedAddress(InetAddress.getByName("169.254.169.254")))
        assertTrue(WebPageReader.isBlockedAddress(InetAddress.getByName("100.64.0.1")))
        assertTrue(WebPageReader.isBlockedAddress(InetAddress.getByName("::ffff:127.0.0.1")))
        assertFalse(WebPageReader.isBlockedAddress(InetAddress.getByName("93.184.216.34")))
        val dnsErr = WebPageReader.validatePublicHttpUrl("https://example.invalid") {
            throw java.net.UnknownHostException("nxdomain")
        }
        assertTrue(dnsErr != null && dnsErr.isNotBlank())
    }
}
