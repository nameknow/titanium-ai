package com.titaniumai.app

import com.titaniumai.app.ai.JsonSafe
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.McpUrlValidator
import com.titaniumai.app.components.BrandColorMode
import com.titaniumai.app.components.BrandKey
import com.titaniumai.app.components.MarkdownParser
import com.titaniumai.app.components.MdBlock
import com.titaniumai.app.components.brandAssetOf
import com.titaniumai.app.components.resolveMcpBrand
import com.titaniumai.app.components.resolveProviderBrand
import com.titaniumai.app.data.ChatExporter
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.ChatSession
import com.titaniumai.app.data.McpCatalog
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.ProviderId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiContractsAndValidationTest {

    @Test
    fun mcpUrlValidatorEnforcesHttpsExceptPermittedLocalHosts() {
        assertNull(McpUrlValidator.validate("https://mcp.example.com/mcp"))
        assertNull(McpUrlValidator.validate("http://localhost:3000/mcp"))
        assertNull(McpUrlValidator.validate("http://127.0.0.1:8080/mcp"))
        assertNull(McpUrlValidator.validate("http://macbook.local:3000/mcp"))
        assertNull(McpUrlValidator.validate("http://server.lan/mcp"))

        assertNotNull(McpUrlValidator.validate(""))
        assertNotNull(McpUrlValidator.validate("asd"))
        assertNotNull(McpUrlValidator.validate("ftp://mcp.example.com/mcp"))
        assertNotNull(McpUrlValidator.validate("http://example.com/mcp"))
        assertNotNull(McpUrlValidator.validate("http://192.168.1.5:3000/mcp"))
    }

    @Test
    fun brandIconRegistryHandlesTogetherContrastAndCoversAllProvidersAndCatalog() {
        assertEquals(BrandColorMode.MONOCHROME_ADAPTIVE, brandAssetOf(BrandKey.TOGETHER).colorMode)

        ProviderId.entries.forEach { provider ->
            val brand = resolveProviderBrand(provider)
            assertTrue("Missing drawable for $provider -> $brand", brandAssetOf(brand).resId != 0)
        }

        McpCatalog.entries.forEach { entry ->
            val brand = resolveMcpBrand(entry.name, entry.endpointUrl)
            assertNotEquals("Catalog entry ${entry.name} fell back to GENERIC", BrandKey.GENERIC, brand)
            assertTrue("Missing drawable for ${entry.name} -> $brand", brandAssetOf(brand).resId != 0)
        }
    }

    @Test
    fun markdownParserMergesConsecutiveQuoteLinesIntoSingleBlock() {
        val sample = """
            > Birinci satır
            > İkinci satır
            >
            > Üçüncü satır

            Normal paragraf.
        """.trimIndent()

        val blocks = MarkdownParser.parseBlocks(sample)
        assertEquals(2, blocks.size)
        val quote = blocks[0] as MdBlock.Quote
        assertEquals("Birinci satır\nİkinci satır\n\nÜçüncü satır", quote.text)
        assertTrue(blocks[1] is MdBlock.Paragraph)
    }

    @Test
    fun chatExporterJsonVersionMatchesBuildConfigVersionName() {
        val session = ChatSession(id = "s1", title = "Test", updatedAt = 1000L)
        val message = ChatMessage(id = "m1", sessionId = "s1", role = MessageRole.USER, content = "Merhaba", createdAt = 1001L)
        val json = ChatExporter.toJson(listOf(session to listOf(message)))
        val version = JsonSafe.parse(json).asObj().str("version")
        assertEquals(BuildConfig.VERSION_NAME, version)
        assertEquals("5.0.1", version)
    }
}
