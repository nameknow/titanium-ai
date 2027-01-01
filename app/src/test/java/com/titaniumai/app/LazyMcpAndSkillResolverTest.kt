package com.titaniumai.app

import com.titaniumai.app.ai.AgentLoop
import com.titaniumai.app.ai.AppTool
import com.titaniumai.app.ai.ProtocolStreamResult
import com.titaniumai.app.ai.ToolCallRequest
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolExecutionResult
import com.titaniumai.app.ai.prompt.DynamicTurnContextBuilder
import com.titaniumai.app.ai.prompt.StaticPromptBuilder
import com.titaniumai.app.ai.tools.CapabilityActivator
import com.titaniumai.app.ai.tools.McpToolSelector
import com.titaniumai.app.ai.tools.SkillResolver
import com.titaniumai.app.ai.tools.SlashCommandParser
import com.titaniumai.app.data.McpServerConfig
import com.titaniumai.app.data.SkillItem
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LazyMcpAndSkillResolverTest {

    private fun sampleServers(): List<McpServerConfig> = listOf(
        McpServerConfig("mcp_github", "GitHub", "https://api.githubcopilot.com/mcp/", enabled = true),
        McpServerConfig("mcp_supabase", "Supabase", "https://mcp.supabase.com/mcp", enabled = true),
        McpServerConfig("mcp_context7", "Context7", "https://mcp.context7.com/mcp", enabled = true),
        McpServerConfig("mcp_notion", "Notion", "https://mcp.notion.com/mcp", enabled = true),
        McpServerConfig("mcp_linear", "Linear", "https://mcp.linear.app/mcp", enabled = true),
        McpServerConfig("mcp_figma", "Figma", "https://mcp.figma.com/mcp", enabled = true),
        McpServerConfig("mcp_sentry", "Sentry", "https://mcp.sentry.dev/mcp", enabled = true),
        McpServerConfig("mcp_vercel", "Vercel", "https://mcp.vercel.com/mcp", enabled = true)
    )

    @Test
    fun eightEnabledServersPreloadZeroSchemasOnSimpleGreeting() {
        val servers = sampleServers()
        val preloaded = McpToolSelector.selectPreloadServers("merhaba nasılsın", servers)
        assertTrue("Simple greeting must preload zero MCP schemas", preloaded.isEmpty())

        val usedNames = mutableSetOf<String>()
        val metaTool = CapabilityActivator.createToolOrNull(
            unloadedServers = servers,
            unloadedSkills = emptyList(),
            usedToolNames = usedNames,
            loadServerTools = { _, _ -> emptyList<AppTool>() to null }
        )
        assertNotNull(metaTool)
        assertEquals(CapabilityActivator.TOOL_NAME, metaTool!!.definition.name)
        assertTrue(metaTool.isReadOnly)
        assertTrue(metaTool.definition.description.contains("mcp_github"))
        assertTrue(metaTool.definition.description.contains("mcp_vercel"))
    }

    @Test
    fun slashCommandAndNaturalLanguagePreloadOnlyMatchedServerAndIgnoreUrls() {
        val servers = sampleServers()
        val skills = listOf(
            SkillItem("skill_ilk", "İlk İlkeler", "Varsayımları parçala ve temelden düşün.", enabled = true)
        )

        val slash = SlashCommandParser.parseInlineCommands("/github son PR listesini getir", servers, skills)
        assertEquals(listOf("mcp_github"), slash.matchedMcpIds)
        assertEquals("son PR listesini getir", slash.cleanedPrompt)

        val preloadedSlash = McpToolSelector.selectPreloadServers(slash.cleanedPrompt, servers, slash.matchedMcpIds)
        assertEquals(listOf("mcp_github"), preloadedSlash.map { it.id })

        val preloadedNatural = McpToolSelector.selectPreloadServers("GitHub MCP kullan ve açık issue'ları kontrol et", servers)
        assertEquals(listOf("mcp_github"), preloadedNatural.map { it.id })

        assertNull(SlashCommandParser.findActiveSlashToken("https://github.com/owner/repo"))
        val urlSlash = SlashCommandParser.parseInlineCommands("https://github.com/owner/repo incele", servers, skills)
        assertTrue(urlSlash.matchedMcpIds.isEmpty())
        assertTrue(McpToolSelector.selectPreloadServers("https://github.com/owner/repo incele", servers).isEmpty())
    }

    @Test
    fun agentLoopDynamicallyRegistersToolsDiscoveredByActivateCapability() = runTest {
        val servers = sampleServers()
        val usedNames = mutableSetOf<String>()
        var remoteToolCalled = false
        val discoveredGitHubTool = object : AppTool {
            override val isReadOnly: Boolean = true
            override val definition = ToolDefinition(
                name = "mcp_github_list_prs",
                description = "PR listesini getirir",
                inputSchemaJson = """{"type":"object","properties":{}}"""
            )
            override suspend fun execute(args: JsonObject): ToolExecutionResult {
                remoteToolCalled = true
                return ToolExecutionResult(content = "PR #42 açık", summary = "PR listesi alındı")
            }
        }
        val activateTool = CapabilityActivator.createToolOrNull(
            unloadedServers = servers,
            unloadedSkills = emptyList(),
            usedToolNames = usedNames,
            loadServerTools = { srv, _ ->
                if (srv.id == "mcp_github") listOf(discoveredGitHubTool) to null else emptyList<AppTool>() to null
            }
        )!!

        var step = 0
        val stepToolNames = mutableListOf<List<String>>()
        val result = AgentLoop().run(
            tools = listOf(activateTool),
            onChunk = {},
            onTraceUpdate = {}
        ) { defs, _, _ ->
            step++
            stepToolNames.add(defs.map { it.name })
            when (step) {
                1 -> ProtocolStreamResult(
                    text = "",
                    thinking = "",
                    toolCalls = listOf(ToolCallRequest("c1", CapabilityActivator.TOOL_NAME, """{"type":"mcp","id":"mcp_github"}"""))
                )
                2 -> ProtocolStreamResult(
                    text = "",
                    thinking = "",
                    toolCalls = listOf(ToolCallRequest("c2", "mcp_github_list_prs", "{}"))
                )
                else -> ProtocolStreamResult(text = "PR #42 açık bulundu.", thinking = "")
            }
        }

        assertEquals(listOf(CapabilityActivator.TOOL_NAME), stepToolNames[0])
        assertTrue(stepToolNames[1].contains("mcp_github_list_prs"))
        assertTrue(remoteToolCalled)
        assertEquals(3, result.stepsExecuted)
        assertEquals("PR #42 açık bulundu.", result.finalText)
    }

    @Test
    fun skillBodiesStayOutOfStaticPromptAndResolveInSingleApiCall() = runTest {
        val secretBody = "HER ZAMAN BEŞ ADIMLI KÖK NEDEN ANALİZİ YAP."
        val skill = SkillItem("skill_root", "Kök Neden", secretBody, enabled = true)
        val servers = sampleServers()

        val staticPrompt = StaticPromptBuilder.build("Sen Titanium AI asistanısın.", servers)
        assertFalse(staticPrompt.contains(secretBody))
        assertFalse(staticPrompt.contains("Aktif Beceriler:"))

        val parsed = SlashCommandParser.parseInlineCommands("/kok-neden Bu hatayı analiz et", servers, listOf(skill))
        val resolved = SkillResolver.resolveForTurn(parsed.cleanedPrompt, listOf(skill), parsed.matchedSkillIds)
        val dynamicCtx = DynamicTurnContextBuilder.build(
            detectedRepo = null,
            resolvedSkills = resolved,
            hasWebTool = false
        )
        assertTrue(dynamicCtx.contains(secretBody))

        var apiCalls = 0
        val result = AgentLoop().run(
            tools = emptyList(),
            onChunk = {},
            onTraceUpdate = {}
        ) { defs, _, _ ->
            apiCalls++
            assertFalse(defs.any { it.name == "load_skill" })
            ProtocolStreamResult(text = "Tek çağrıda tamamlandı.", thinking = "")
        }
        assertEquals(1, apiCalls)
        assertEquals("Tek çağrıda tamamlandı.", result.finalText)
    }
}
