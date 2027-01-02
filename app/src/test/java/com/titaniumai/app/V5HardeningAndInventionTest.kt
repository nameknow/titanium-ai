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
import com.titaniumai.app.data.DefaultCatalog
import com.titaniumai.app.data.ModelCategory
import com.titaniumai.app.data.ProviderId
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
    fun staticPromptStaysCacheHotAndDynamicContextCarriesOnlyTurnSignals() {
        val staticFirst = StaticPromptBuilder.build(
            baseSystemPrompt = "",
            todayProvider = { "2027-01-02" }
        )
        val staticSecond = StaticPromptBuilder.build(
            baseSystemPrompt = "",
            todayProvider = { "2027-01-02" }
        )
        assertEquals(staticFirst, staticSecond)

        val emptyDyn = DynamicTurnContextBuilder.build(
            detectedRepo = null,
            resolvedSkills = ResolvedSkills(emptyList(), "")
        )
        assertEquals("", emptyDyn)

        val repoDyn = DynamicTurnContextBuilder.build(
            detectedRepo = "nameknow" to "titanium-ai",
            resolvedSkills = ResolvedSkills(emptyList(), ""),
            preloadedMcpNames = listOf("GitHub")
        )
        assertTrue(repoDyn.contains("nameknow/titanium-ai"))
        assertTrue(repoDyn.contains("GitHub"))
    }

    @Test
    fun expandedCatalogHasUniqueKeysAndCoversNewProviders() {
        val models = DefaultCatalog.models
        assertTrue("Expected at least 50 built-in models, got ${models.size}", models.size >= 50)
        assertEquals("Duplicate uniqueKey found in DefaultCatalog", models.size, models.map { it.uniqueKey }.toSet().size)
        val requiredProviders = listOf(
            ProviderId.KIMI,
            ProviderId.DEEPSEEK,
            ProviderId.XAI,
            ProviderId.GROQ,
            ProviderId.MISTRAL,
            ProviderId.NVIDIA,
            ProviderId.QWEN,
            ProviderId.ZAI,
            ProviderId.MINIMAX
        )
        requiredProviders.forEach { prov ->
            assertTrue("Missing catalog models for $prov", models.any { it.provider == prov })
        }
        assertTrue(models.count { it.category == ModelCategory.IMAGE_GEN } >= 8)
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
