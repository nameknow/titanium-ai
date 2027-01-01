package com.titaniumai.app

import com.titaniumai.app.components.CodeHighlighter
import com.titaniumai.app.components.InlineToken
import com.titaniumai.app.components.MarkdownParser
import com.titaniumai.app.components.MdBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun parsesHeadingsCodeBlockTableAndNestedLists() {
        val sample = """
            # Başlık 1
            > Kısa bir alıntı

            - Kök madde
              - Alt madde 1
                - Alt madde 2
            1. Birinci adım

            ```kotlin
            fun greet() = "hi"
            ```

            | Dosya | Durum |
            | --- | --- |
            | AiClient.kt | Hazır |
            | AgentLoop.kt | Test edildi |
        """.trimIndent()

        val blocks = MarkdownParser.parseBlocks(sample)
        assertTrue(blocks[0] is MdBlock.Heading)
        assertEquals(1, (blocks[0] as MdBlock.Heading).level)
        assertTrue(blocks[1] is MdBlock.Quote)

        val bullets = blocks.filterIsInstance<MdBlock.BulletItem>()
        assertEquals(4, bullets.size)
        assertEquals(0, bullets[0].indentLevel)
        assertEquals(1, bullets[1].indentLevel)
        assertEquals(2, bullets[2].indentLevel)
        assertEquals("1.", bullets[3].marker)

        val code = blocks.filterIsInstance<MdBlock.CodeBlock>().single()
        assertEquals("kotlin", code.language)
        assertEquals("""fun greet() = "hi"""", code.code)

        val table = blocks.filterIsInstance<MdBlock.Table>().single()
        assertEquals(listOf("Dosya", "Durum"), table.headers)
        assertEquals(2, table.rows.size)
        assertEquals("AgentLoop.kt", table.rows[1][0])
    }

    @Test
    fun parsesInlineLinksBoldItalicStrikeAndCode() {
        val tokens = MarkdownParser.parseInlineTokens(
            "Bkz. [Titanium AI](https://github.com/nameknow/titanium-ai), **kalın**, *italik*, ~~eski~~ ve `val x = 1`."
        )
        val link = tokens.filterIsInstance<InlineToken.Link>().single()
        assertEquals("Titanium AI", link.label)
        assertEquals("https://github.com/nameknow/titanium-ai", link.url)
        assertEquals("kalın", tokens.filterIsInstance<InlineToken.Bold>().single().text)
        assertEquals("italik", tokens.filterIsInstance<InlineToken.Italic>().single().text)
        assertEquals("eski", tokens.filterIsInstance<InlineToken.Strike>().single().text)
        assertEquals("val x = 1", tokens.filterIsInstance<InlineToken.Code>().single().text)
    }

    @Test
    fun unescapesMarkdownBackslashEscapesWithoutCorruptingInlineCode() {
        val escapedNote = MarkdownParser.parseInlineTokens("""\*Not: fiyatlar değişebilir*""")
        assertEquals(listOf(InlineToken.Plain("*Not: fiyatlar değişebilir*")), escapedNote)

        val mixed = MarkdownParser.parseInlineTokens("""A \_b\_ ve \`kod\` ile `ham\*kod` ve **kalın \* metin**""")
        assertEquals(InlineToken.Plain("A _b_ ve `kod` ile "), mixed[0])
        assertEquals(InlineToken.Code("""ham\*kod"""), mixed[1])
        assertEquals(InlineToken.Plain(" ve "), mixed[2])
        assertEquals(InlineToken.Bold("kalın * metin"), mixed[3])
    }

    @Test
    fun splitStablePrefixPreservesFenceIntegrityAndBlockEquivalence() {
        val streaming = """
            İlk paragraf tamamlandı.

            ```sql
            SELECT id
            FROM messages

            WHERE is_truncated = 1
            ```

            Henüz bitmeyen son satır
        """.trimIndent()
        val (stable, tail) = MarkdownParser.splitStablePrefix(streaming)
        assertTrue(stable.contains("SELECT id"))
        assertEquals("Henüz bitmeyen son satır", tail)
        assertEquals(
            MarkdownParser.parseBlocks(streaming),
            MarkdownParser.parseBlocks(stable) + MarkdownParser.parseBlocks(tail)
        )

        val openFence = "Giriş\n\n```json\n{\"a\": 1}\n\n{\"b\": 2}"
        val (stableOpen, tailOpen) = MarkdownParser.splitStablePrefix(openFence)
        assertEquals("Giriş\n\n", stableOpen)
        assertTrue(tailOpen.startsWith("```json"))
    }

    @Test
    fun codeHighlighterAppliesSpansForJsonSqlYamlAndHtmlXml() {
        val jsonOut = CodeHighlighter.highlight("""{"name": "titanium", "ok": true, "v": 3}""", "json", isDark = true)
        assertTrue(jsonOut.spanStyles.size >= 4)

        val sqlOut = CodeHighlighter.highlight("-- sorgu\nSELECT id FROM sessions WHERE id = 1", "sql", isDark = false)
        assertTrue(sqlOut.spanStyles.size >= 5)

        val yamlOut = CodeHighlighter.highlight("# ayar\nversion: 3.1\nenabled: true\nname: \"app\"", "yaml", isDark = true)
        assertTrue(yamlOut.spanStyles.size >= 5)

        val htmlOut = CodeHighlighter.highlight("<!-- yorum --><div class=\"card\">Merhaba</div>", "html", isDark = false)
        assertTrue(htmlOut.spanStyles.size >= 4)
    }
}
