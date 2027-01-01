package com.titaniumai.app

import com.titaniumai.app.ai.AgentLoop
import com.titaniumai.app.ai.AppTool
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.ProtocolStreamResult
import com.titaniumai.app.ai.StreamChunk
import com.titaniumai.app.ai.TokenUsage
import com.titaniumai.app.ai.ToolCallRequest
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolExecutionResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentLoopTest {

    @Test
    fun executesToolCallAndReturnsFinalModelResponse() = runTest {
        val echoTool = object : AppTool {
            override val definition = ToolDefinition(
                name = "echo_tool",
                description = "Echoes input",
                inputSchemaJson = """{"type":"object","properties":{"q":{"type":"string"}}}"""
            )

            override suspend fun execute(args: JsonObject): ToolExecutionResult {
                val q = args.str("q").orEmpty()
                return ToolExecutionResult(
                    content = "ECHO:$q",
                    summary = "echo_tool çalıştı",
                    sources = listOf("https://example.com/$q")
                )
            }
        }

        var stepCalls = 0
        val loop = AgentLoop(maxSteps = 6)
        val result = loop.run(
            tools = listOf(echoTool),
            onChunk = {},
            onTraceUpdate = {}
        ) { _, toolTurns, onChunk ->
            stepCalls++
            if (stepCalls == 1) {
                ProtocolStreamResult(
                    text = "",
                    thinking = "Önce aracı çağırayım.",
                    toolCalls = listOf(ToolCallRequest("c1", "echo_tool", """{"q":"hello"}""")),
                    usage = TokenUsage(100, 20)
                )
            } else {
                assertEquals(1, toolTurns.size)
                assertEquals("ECHO:hello", toolTurns.first().results.first().content)
                onChunk(StreamChunk(textDelta = "Final cevap"))
                ProtocolStreamResult(
                    text = "Final cevap",
                    thinking = "",
                    toolCalls = emptyList(),
                    usage = TokenUsage(150, 40)
                )
            }
        }

        assertEquals(2, result.stepsExecuted)
        assertEquals("Final cevap", result.finalText)
        assertTrue(result.traceMarkdown.contains("echo_tool"))
        assertEquals(1, result.sourceCount)
    }

    @Test
    fun handlesUnknownToolAndEnforcesMaxStepsLimit() = runTest {
        var totalInvocations = 0
        val loop = AgentLoop(maxSteps = 2)
        val result = loop.run(
            tools = emptyList(),
            onChunk = {},
            onTraceUpdate = {}
        ) { stepTools, _, _ ->
            totalInvocations++
            if (stepTools.isEmpty() && totalInvocations > 2) {
                ProtocolStreamResult(text = "Sentez yanıtı", thinking = "")
            } else {
                ProtocolStreamResult(
                    text = "",
                    thinking = "",
                    toolCalls = listOf(ToolCallRequest("id_$totalInvocations", "missing_tool", "{}"))
                )
            }
        }

        assertEquals(3, result.stepsExecuted)
        assertEquals(3, totalInvocations)
        assertEquals("Sentez yanıtı", result.finalText)
        assertTrue(result.traceMarkdown.contains("Araç bulunamadı"))
    }

    @Test
    fun recordToolSourcesCountsOnlyRealSourcesForNonErrorCalls() {
        val turn = com.titaniumai.app.ai.AgentTurn()
        turn.recordToolSources(emptyList(), isError = false)
        turn.recordToolSources(emptyList(), emptyList(), com.titaniumai.app.ai.trace.TraceStepType.WEB_SEARCH, isError = false)
        assertEquals(0, turn.sourceCount)
        turn.recordToolSources(
            listOf(com.titaniumai.app.ai.trace.TraceSource.fromUrl("A", "https://example.com/a")),
            emptyList(),
            com.titaniumai.app.ai.trace.TraceStepType.WEB_SEARCH,
            isError = true
        )
        assertEquals(0, turn.sourceCount)
        turn.recordToolSources(
            listOf(com.titaniumai.app.ai.trace.TraceSource.fromUrl("A", "https://example.com/a")),
            emptyList(),
            com.titaniumai.app.ai.trace.TraceStepType.WEB_SEARCH,
            isError = false
        )
        assertEquals(1, turn.sourceCount)
    }
}
