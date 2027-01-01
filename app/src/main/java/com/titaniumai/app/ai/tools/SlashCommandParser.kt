package com.titaniumai.app.ai.tools

import com.titaniumai.app.data.McpServerConfig
import com.titaniumai.app.data.SkillItem

data class SlashTokenMatch(
    val query: String,
    val startIndex: Int,
    val endIndex: Int
)

data class ParsedSlashCommands(
    val matchedMcpIds: List<String>,
    val matchedSkillIds: List<String>,
    val cleanedPrompt: String
)

object SlashCommandParser {
    const val SLASH_ONLY_FALLBACK_PROMPT =
        "Seçilen yeteneği kullanarak nasıl yardımcı olabileceğini sor veya beklenen işlemi açıkla."
    private val URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
    private val SLASH_TOKEN_REGEX = Regex("""(^|\s)/([a-zA-Z0-9çğıİöşüÇĞİÖŞÜ_-]{1,40})(?=\s|$)""")

    fun slugify(raw: String): String = raw
        .replace('Ç', 'c').replace('ç', 'c')
        .replace('Ğ', 'g').replace('ğ', 'g')
        .replace('İ', 'i').replace('I', 'i').replace('ı', 'i')
        .replace('Ö', 'o').replace('ö', 'o')
        .replace('Ş', 's').replace('ş', 's')
        .replace('Ü', 'u').replace('ü', 'u')
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), "-")
        .trim('-')

    fun stripUrls(text: String): String = URL_REGEX.replace(text, " ")

    /**
     * Detects an active trailing `/query` token for composer autocomplete.
     * Triggers only at index 0 or immediately after whitespace so URLs like
     * `https://github.com/owner/repo` never open the slash command bar.
     */
    fun findActiveSlashToken(text: String): SlashTokenMatch? {
        if (text.isEmpty()) return null
        val slashIdx = text.lastIndexOf('/')
        if (slashIdx < 0) return null
        if (slashIdx > 0 && !text[slashIdx - 1].isWhitespace()) return null
        val query = text.substring(slashIdx + 1)
        if (query.any { it.isWhitespace() }) return null
        if (query.length > 40) return null
        return SlashTokenMatch(
            query = query,
            startIndex = slashIdx,
            endIndex = text.length
        )
    }

    fun removeSlashToken(text: String, match: SlashTokenMatch): String {
        val safeStart = match.startIndex.coerceIn(0, text.length)
        val safeEnd = match.endIndex.coerceIn(safeStart, text.length)
        val before = text.substring(0, safeStart)
        val after = text.substring(safeEnd)
        return (before + after).replace(Regex(" {2,}"), " ").trimStart()
    }

    fun parseInlineCommands(
        prompt: String,
        enabledMcps: List<McpServerConfig>,
        enabledSkills: List<SkillItem>
    ): ParsedSlashCommands {
        if (!prompt.contains('/')) {
            return ParsedSlashCommands(emptyList(), emptyList(), prompt)
        }
        val urlRanges = URL_REGEX.findAll(prompt).map { it.range }.toList()
        val matchedMcps = linkedSetOf<String>()
        val matchedSkills = linkedSetOf<String>()
        val rangesToStrip = mutableListOf<IntRange>()

        SLASH_TOKEN_REGEX.findAll(prompt).forEach { match ->
            val tokenGroup = match.groups[2] ?: return@forEach
            val slashPos = tokenGroup.range.first - 1
            if (urlRanges.any { slashPos in it }) return@forEach
            val tokenSlug = slugify(tokenGroup.value)
            if (tokenSlug.isEmpty()) return@forEach

            val mcpHit = enabledMcps.firstOrNull { slugify(it.name) == tokenSlug || slugify(it.id.removePrefix("mcp_")) == tokenSlug }
                ?: enabledMcps.singleOrNull { slugify(it.name).startsWith(tokenSlug) && tokenSlug.length >= 3 }
            if (mcpHit != null) {
                matchedMcps.add(mcpHit.id)
                rangesToStrip.add(slashPos..tokenGroup.range.last)
                return@forEach
            }

            val skillHit = enabledSkills.firstOrNull { slugify(it.name) == tokenSlug || slugify(it.id.removePrefix("skill_")) == tokenSlug }
                ?: enabledSkills.singleOrNull { slugify(it.name).startsWith(tokenSlug) && tokenSlug.length >= 3 }
            if (skillHit != null) {
                matchedSkills.add(skillHit.id)
                rangesToStrip.add(slashPos..tokenGroup.range.last)
            }
        }

        if (rangesToStrip.isEmpty()) {
            return ParsedSlashCommands(emptyList(), emptyList(), prompt)
        }

        val cleaned = buildString {
            var cursor = 0
            rangesToStrip.sortedBy { it.first }.forEach { range ->
                if (range.first > cursor) append(prompt.substring(cursor, range.first))
                cursor = range.last + 1
            }
            if (cursor < prompt.length) append(prompt.substring(cursor))
        }.replace(Regex("\\s{2,}"), " ").trim()

        return ParsedSlashCommands(
            matchedMcpIds = matchedMcps.toList(),
            matchedSkillIds = matchedSkills.toList(),
            cleanedPrompt = cleaned.ifBlank { SLASH_ONLY_FALLBACK_PROMPT }
        )
    }
}
