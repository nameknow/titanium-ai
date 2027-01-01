package com.titaniumai.app

import com.titaniumai.app.components.InlineToken
import com.titaniumai.app.components.MarkdownParser
import com.titaniumai.app.components.MdBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownCitationsAndTableTest {

    @Test
    fun parsesNestedItalicBoldLinksAndCitations() {
        val tokens = MarkdownParser.parseInlineTokens(
            "*Not: [DonanımHaber](https://example.com) ve **kalın [1]***"
        )
        assertEquals(1, tokens.size)
        val italic = tokens.single() as InlineToken.Italic
        val link = italic.children.filterIsInstance<InlineToken.Link>().single()
        assertEquals("DonanımHaber", link.label)
        assertEquals("https://example.com", link.url)

        val bold = italic.children.filterIsInstance<InlineToken.Bold>().single()
        assertTrue(bold.children.any { it is InlineToken.Plain && it.text == "kalın " })
        assertEquals(InlineToken.Citation(1), bold.children.filterIsInstance<InlineToken.Citation>().single())
    }

    @Test
    fun distinguishesCitationsFromLinksAndInvalidBrackets() {
        val adjacent = MarkdownParser.parseInlineTokens("Fiyat 29.999 TL [1][2] ve [1](https://example.com/a).")
        assertEquals(listOf(InlineToken.Citation(1), InlineToken.Citation(2)), adjacent.filterIsInstance<InlineToken.Citation>())
        val link = adjacent.filterIsInstance<InlineToken.Link>().single()
        assertEquals("1", link.label)
        assertEquals("https://example.com/a", link.url)

        val linkNamed = MarkdownParser.parseInlineTokens("[Başlık](https://example.com/b)")
        assertEquals(InlineToken.Link("Başlık", "https://example.com/b"), linkNamed.single())

        val invalid = MarkdownParser.parseInlineTokens("Geçersiz [0] ve [abc] düz kalmalı.")
        assertTrue(invalid.none { it is InlineToken.Citation })
        assertEquals(listOf(InlineToken.Plain("Geçersiz [0] ve [abc] düz kalmalı.")), invalid)
    }

    @Test
    fun parsesThreeAndFiveColumnTablesWithInlineCitationsAndLinks() {
        val md = """
            | Model | En Düşük | Kaynak |
            | --- | --- | --- |
            | RTX 5070 | 28.499 TL | [1] |
            | RTX 5080 | 54.999 TL | [Akakçe](https://akakce.com) |

            | A | B | C | D | E |
            | --- | --- | --- | --- | --- |
            | 1 | 2 | 3 | 4 | 5 |
        """.trimIndent()
        val tables = MarkdownParser.parseBlocks(md).filterIsInstance<MdBlock.Table>()
        assertEquals(2, tables.size)
        assertEquals(3, tables[0].headers.size)
        assertEquals(2, tables[0].rows.size)
        assertEquals(listOf(InlineToken.Citation(1)), MarkdownParser.parseInlineTokens(tables[0].rows[0][2]))
        assertEquals(InlineToken.Link("Akakçe", "https://akakce.com"), MarkdownParser.parseInlineTokens(tables[0].rows[1][2]).single())
        assertEquals(5, tables[1].headers.size)
        assertEquals(listOf("1", "2", "3", "4", "5"), tables[1].rows.single())
    }
}
