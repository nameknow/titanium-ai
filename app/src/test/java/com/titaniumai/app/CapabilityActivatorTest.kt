package com.titaniumai.app

import com.titaniumai.app.ai.AppTool
import com.titaniumai.app.ai.JsonSafe
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolExecutionResult
import com.titaniumai.app.ai.prompt.DynamicTurnContextBuilder
import com.titaniumai.app.ai.prompt.StaticPromptBuilder
import com.titaniumai.app.ai.tools.CapabilityActivator
import com.titaniumai.app.ai.tools.ResolvedSkills
import com.titaniumai.app.ai.tools.SkillResolver
import com.titaniumai.app.ai.tools.SlashCommandParser
import com.titaniumai.app.ai.trace.TraceStepType
import com.titaniumai.app.data.McpServerConfig
import com.titaniumai.app.data.SkillItem
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CapabilityActivatorTest {

    @Test
    fun activatesMcpAndSkillThroughUnifiedToolAndIsIdempotentOnRepeatCalls() = runTest {
        val emptyTool = CapabilityActivator.createToolOrNull(
            unloadedServers = emptyList(),
            unloadedSkills = emptyList(),
            usedToolNames = mutableSetOf(),
            loadServerTools = { _, _ -> emptyList<AppTool>() to null }
        )
        assertNull(emptyTool)

        val servers = listOf(McpServerConfig("mcp_github", "GitHub", "https://api.githubcopilot.com/mcp/", enabled = true))
        val longInstruction = "KURAL ".repeat(200) // 1200 chars -> clipped to <= 800
        val skills = listOf(SkillItem("skill_audit", "Kod Denetimi", longInstruction, enabled = true))
        var mcpLoadCount = 0
        val stubRemote = object : AppTool {
            override val isReadOnly: Boolean = true
            override val definition = ToolDefinition("mcp_github_status", "Status", """{"type":"object"}""")
            override suspend fun execute(args: JsonObject) = ToolExecutionResult("ok", "ok")
        }

        val tool = CapabilityActivator.createToolOrNull(
            unloadedServers = servers,
            unloadedSkills = skills,
            usedToolNames = mutableSetOf(),
            loadServerTools = { _, _ ->
                mcpLoadCount++
                listOf(stubRemote) to null
            }
        )
        assertNotNull(tool)
        assertEquals("activate_capability", tool!!.definition.name)
        assertTrue(tool.isReadOnly)
        assertEquals(TraceStepType.CAPABILITY, tool.traceType)
        assertTrue(tool.definition.description.contains("mcp: mcp_github"))
        assertTrue(tool.definition.description.contains("skill: skill_audit"))

        // Activate MCP
        val mcpRes1 = tool.execute(JsonSafe.parse("""{"type":"mcp","id":"mcp_github"}""").asObj()!!)
        assertFalse(mcpRes1.isError)
        assertEquals(1, mcpRes1.discoveredTools.size)
        assertEquals(TraceStepType.CAPABILITY, mcpRes1.traceType)
        assertTrue(mcpRes1.summary.contains("etkinleştirildi (1 araç)"))

        // Repeat MCP is idempotent
        val mcpRes2 = tool.execute(JsonSafe.parse("""{"type":"mcp","id":"mcp_github"}""").asObj()!!)
        assertFalse(mcpRes2.isError)
        assertEquals(1, mcpLoadCount)
        assertTrue(mcpRes2.discoveredTools.isEmpty())

        // Activate Skill -> clipped <= 800 chars
        val skillRes1 = tool.execute(JsonSafe.parse("""{"type":"skill","id":"skill_audit"}""").asObj()!!)
        assertFalse(skillRes1.isError)
        assertEquals(TraceStepType.CAPABILITY, skillRes1.traceType)
        val body = skillRes1.content.substringAfter('\n')
        assertTrue(body.length <= SkillResolver.MAX_SKILL_INSTRUCTION_CHARS)

        // Repeat Skill is idempotent
        val skillRes2 = tool.execute(JsonSafe.parse("""{"type":"skill","id":"skill_audit"}""").asObj()!!)
        assertFalse(skillRes2.isError)
        assertTrue(skillRes2.content.contains("zaten etkinleştirildi"))

        // Invalid/missing/unknown inputs fail cleanly
        assertTrue(tool.execute(JsonSafe.parse("""{"type":"mcp","id":"missing"}""").asObj()!!).isError)
        assertTrue(tool.execute(JsonSafe.parse("""{"type":"skill","id":"missing"}""").asObj()!!).isError)
        assertTrue(tool.execute(JsonSafe.parse("""{"type":"other","id":"mcp_github"}""").asObj()!!).isError)
        assertTrue(tool.execute(JsonSafe.parse("""{"type":"","id":""}""").asObj()!!).isError)
    }

    @Test
    fun staticPromptOmitsDuplicateMcpDescriptionsDynamicContextOmitsWebNoteAndStandaloneSlashUsesFallbackPrompt() {
        val notion = McpServerConfig("mcp_notion", "Notion", "https://mcp.notion.com/mcp", enabled = true)
        val staticPrompt = StaticPromptBuilder.build("Sistem", listOf(notion))
        assertTrue(staticPrompt.contains("activate_capability"))
        assertFalse(staticPrompt.contains("Notion"))
        assertFalse(staticPrompt.contains("mcp.notion.com"))
        assertFalse(staticPrompt.contains("Etkin MCP"))

        val dynamicWeb = DynamicTurnContextBuilder.build(null, ResolvedSkills(emptyList(), ""), hasWebTool = true)
        assertEquals("", dynamicWeb)
        assertFalse(dynamicWeb.contains("Web Araması Notu"))

        val githubMcp = McpServerConfig("mcp_github", "GitHub", "https://api.githubcopilot.com/mcp/", enabled = true)
        val standaloneMcp = SlashCommandParser.parseInlineCommands("/github", listOf(githubMcp), emptyList())
        assertEquals(listOf("mcp_github"), standaloneMcp.matchedMcpIds)
        assertEquals(SlashCommandParser.SLASH_ONLY_FALLBACK_PROMPT, standaloneMcp.cleanedPrompt)
        assertFalse(standaloneMcp.cleanedPrompt.contains("/github"))

        val reviewSkill = SkillItem("skill_ki", "Kod İncele", "a".repeat(1_200), enabled = true)
        val standaloneSkill = SlashCommandParser.parseInlineCommands("/kod-incele", emptyList(), listOf(reviewSkill))
        assertEquals(listOf("skill_ki"), standaloneSkill.matchedSkillIds)
        assertEquals(SlashCommandParser.SLASH_ONLY_FALLBACK_PROMPT, standaloneSkill.cleanedPrompt)
        assertTrue(SkillResolver.clipInstruction("a".repeat(1_200)).length <= SkillResolver.MAX_SKILL_INSTRUCTION_CHARS)
    }

    @Test
    fun activatorHandlesExceptionsEmptyResultsAndConcurrentCallsSafely() = runTest {
        val server = McpServerConfig("mcp_docs", "Docs", "https://docs.example.com/mcp", enabled = true)
        val stubTool = object : AppTool {
            override val isReadOnly: Boolean = true
            override val definition = ToolDefinition("mcp_docs_search", "Search", """{"type":"object"}""")
            override suspend fun execute(args: JsonObject) = ToolExecutionResult("ok", "ok")
        }
        var attempts = 0
        val activator = CapabilityActivator.createToolOrNull(
            unloadedServers = listOf(server),
            unloadedSkills = emptyList(),
            usedToolNames = mutableSetOf(),
            loadServerTools = { _, _ ->
                attempts++
                when (attempts) {
                    1 -> throw RuntimeException("geçici ağ hatası")
                    2 -> emptyList<AppTool>() to null
                    else -> {
                        delay(50)
                        listOf(stubTool) to null
                    }
                }
            }
        )!!
        val args = JsonSafe.parse("""{"type":"mcp","id":"mcp_docs"}""").asObj()!!
        assertTrue(activator.execute(args).isError)
        val emptyRes = activator.execute(args)
        assertFalse(emptyRes.isError)
        assertTrue(emptyRes.discoveredTools.isEmpty())

        val (r1, r2) = coroutineScope {
            val d1 = async { activator.execute(args) }
            val d2 = async { activator.execute(args) }
            d1.await() to d2.await()
        }
        assertEquals(3, attempts)
        assertEquals(1, listOf(r1, r2).count { it.discoveredTools.isNotEmpty() })
        assertEquals(1, listOf(r1, r2).count { it.summary.contains("zaten etkin") })
    }
}
