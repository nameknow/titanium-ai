package com.titaniumai.app.ai.tools

import com.titaniumai.app.data.SkillItem

data class ResolvedSkills(
    val selectedSkills: List<SkillItem>,
    val dynamicContextBlock: String
)

/**
 * Single-call skill resolver: injects only the matching skill instructions
 * into the current turn's dynamic context so zero extra LLM tool calls are needed
 * and full skill bodies never pollute the static system prompt.
 */
object SkillResolver {
    private const val MAX_AUTO_SKILLS = 2
    const val MAX_SKILL_INSTRUCTION_CHARS = 800

    fun clipInstruction(raw: String): String {
        val clean = raw.trim()
        return if (clean.length > MAX_SKILL_INSTRUCTION_CHARS) {
            clean.take(MAX_SKILL_INSTRUCTION_CHARS - 3).trimEnd() + "..."
        } else {
            clean
        }
    }

    fun resolveForTurn(
        prompt: String,
        enabledSkills: List<SkillItem>,
        explicitSkillIds: List<String> = emptyList()
    ): ResolvedSkills {
        if (enabledSkills.isEmpty()) return ResolvedSkills(emptyList(), "")

        val explicitSet = explicitSkillIds.toSet()
        val explicitHits = enabledSkills.filter { it.id in explicitSet }
        val normalizedPrompt = SlashCommandParser.slugify(SlashCommandParser.stripUrls(prompt))
        val promptWords = normalizedPrompt.split('-').filter { it.length >= 3 }.toSet()

        val autoHits = if (normalizedPrompt.isBlank()) {
            emptyList()
        } else {
            enabledSkills
                .filterNot { it.id in explicitSet }
                .filter { skill -> matchesIntent(normalizedPrompt, promptWords, skill) }
                .take(MAX_AUTO_SKILLS)
        }

        val combined = (explicitHits + autoHits).distinctBy { it.id }
        if (combined.isEmpty()) return ResolvedSkills(emptyList(), "")

        val block = buildString {
            append("[Bu Tur İçin Etkin Beceri Talimatı]")
            combined.forEach { skill ->
                append("\n- ").append(skill.name).append(": ").append(clipInstruction(skill.instruction))
            }
        }
        return ResolvedSkills(selectedSkills = combined, dynamicContextBlock = block)
    }

    private fun matchesIntent(
        normalizedPrompt: String,
        promptWords: Set<String>,
        skill: SkillItem
    ): Boolean {
        val skillSlug = SlashCommandParser.slugify(skill.name)
        if (skillSlug.isEmpty()) return false
        if (skillSlug.length >= 4 && normalizedPrompt.contains(skillSlug)) return true

        val keywords = skillSlug.split('-')
            .filter { it.length >= 4 && it !in STOP_KEYWORDS }
            .distinct()
        if (keywords.isEmpty()) return false

        val hits = keywords.count { kw ->
            promptWords.any { pw -> pw == kw || (kw.length >= 5 && pw.startsWith(kw.take(5))) }
        }
        return if (keywords.size >= 2) hits >= 2 else hits >= 1 && normalizedPrompt.contains(keywords.first())
    }

    private val STOP_KEYWORDS = setOf("icin", "ile", "veya", "nasil", "nedir", "analiz", "detay", "hizli")
}
