package com.titaniumai.app

import com.sun.net.httpserver.HttpServer
import com.titaniumai.app.ai.GeminiHistoryBuilder
import com.titaniumai.app.ai.GeminiProtocol
import com.titaniumai.app.ai.JsonSafe
import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.ProtocolRequest
import com.titaniumai.app.ai.ToolCallOutput
import com.titaniumai.app.ai.ToolTurnRecord
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.ReasoningEffort
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.Executors

class GeminiSignatureRoundTripTest {

    private fun startSseServer(sse: String): Pair<HttpServer, String> {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newCachedThreadPool()
        server.createContext("/") { ex ->
            ex.requestBody.readBytes()
            val bytes = sse.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=utf-8")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        return server to "http://127.0.0.1:${server.address.port}"
    }

    private fun geminiModel() = ModelSpec(
        id = "gemini-3.8-flash",
        displayName = "Gemini 3.8 Flash",
        provider = ProviderId.GEMINI,
        supportsReasoning = true
    )

    private fun userMessage() = ChatMessage(
        id = "u1",
        sessionId = "s-gem",
        role = MessageRole.USER,
        content = "Titanium AI durumunu ara",
        createdAt = 1L
    )

    @Test
    fun capturesThoughtSignatureSiblingFromSseAndRoundTripsAsPartSiblingNotInsideFunctionCall() = runBlocking {
        val sseCamel = """data: {"candidates":[{"content":{"parts":[{"functionCall":{"name":"web_search","args":{"query":"titanium"}},"thoughtSignature":"sig-alpha-123"}]}}]}""" + "\n\n"
        val (server1, url1) = startSseServer(sseCamel)
        val firstResult = try {
            GeminiProtocol().stream(
                ProtocolRequest(url1, "AIza-test", geminiModel(), listOf(userMessage()), "sys", ReasoningEffort.LOW, emptyMap())
            ) {}
        } finally {
            server1.stop(0)
        }

        assertEquals(1, firstResult.toolCalls.size)
        val call = firstResult.toolCalls.single()
        assertEquals("web_search", call.name)
        assertEquals("sig-alpha-123", call.thoughtSignature)
        assertNull(call.providerCallId)

        val turn2Req = ProtocolRequest(
            baseUrl = url1,
            apiKey = "AIza-test",
            model = geminiModel(),
            history = listOf(userMessage()),
            systemPrompt = "sys",
            effort = ReasoningEffort.LOW,
            attachmentsByMessageId = emptyMap(),
            toolTurns = listOf(
                ToolTurnRecord(
                    assistantText = "",
                    calls = firstResult.toolCalls,
                    results = listOf(ToolCallOutput(call.id, call.name, "[1] Ok | https://example.com"))
                )
            )
        )
        val body = GeminiProtocol().buildRequestBody(turn2Req)
        val contents = body.arr("contents")!!
        val modelTurn = contents[1].asObj()!!
        val userToolTurn = contents[2].asObj()!!
        assertEquals("model", modelTurn.str("role"))
        assertEquals("user", userToolTurn.str("role"))

        val modelPart0 = modelTurn.arr("parts")!![0].asObj()!!
        val fcObj = modelPart0.obj("functionCall")!!
        assertEquals("sig-alpha-123", modelPart0.str("thoughtSignature"))
        assertFalse(fcObj.containsKey("thoughtSignature"))
        assertFalse(fcObj.containsKey("id"))

        val frObj = userToolTurn.arr("parts")!![0].asObj()!!.obj("functionResponse")!!
        assertFalse(frObj.containsKey("id"))

        // Snake_case thought_signature variant from proxies must also be captured
        val sseSnake = """data: {"candidates":[{"content":{"parts":[{"functionCall":{"name":"web_search","args":{"query":"kotlin"}},"thought_signature":"sig-snake-456"}]}}]}""" + "\n\n"
        val (server2, url2) = startSseServer(sseSnake)
        val snakeResult = try {
            GeminiProtocol().stream(
                ProtocolRequest(url2, "AIza-test", geminiModel(), listOf(userMessage()), "sys", ReasoningEffort.LOW, emptyMap())
            ) {}
        } finally {
            server2.stop(0)
        }
        assertEquals("sig-snake-456", snakeResult.toolCalls.single().thoughtSignature)
        assertNull(snakeResult.toolCalls.single().providerCallId)
    }

    @Test
    fun preservesParallelFunctionCallOrderSingleFirstSignatureAndGenuineProviderCallId() = runBlocking {
        // Case A: parallel calls without provider id; signature present only on first part
        val sseParallel = """data: {"candidates":[{"content":{"parts":[{"functionCall":{"name":"web_search","args":{"query":"one"}},"thoughtSignature":"sig-parallel-0"},{"functionCall":{"name":"web_search","args":{"query":"two"}}}]}}]}""" + "\n\n"
        val (srvA, urlA) = startSseServer(sseParallel)
        val resA = try {
            GeminiProtocol().stream(
                ProtocolRequest(urlA, "AIza-test", geminiModel(), listOf(userMessage()), "sys", ReasoningEffort.LOW, emptyMap())
            ) {}
        } finally {
            srvA.stop(0)
        }

        assertEquals(2, resA.toolCalls.size)
        assertEquals("sig-parallel-0", resA.toolCalls[0].thoughtSignature)
        assertNull(resA.toolCalls[1].thoughtSignature)
        assertNull(resA.toolCalls[0].providerCallId)
        assertNull(resA.toolCalls[1].providerCallId)
        assertEquals("one", JsonSafe.parse(resA.toolCalls[0].argumentsJson).asObj().str("query"))
        assertEquals("two", JsonSafe.parse(resA.toolCalls[1].argumentsJson).asObj().str("query"))

        val contentsA = GeminiHistoryBuilder.buildContents(
            ProtocolRequest(
                baseUrl = urlA,
                apiKey = "AIza-test",
                model = geminiModel(),
                history = listOf(userMessage()),
                systemPrompt = "sys",
                effort = ReasoningEffort.LOW,
                attachmentsByMessageId = emptyMap(),
                toolTurns = listOf(
                    ToolTurnRecord(
                        assistantText = "",
                        calls = resA.toolCalls,
                        results = resA.toolCalls.mapIndexed { idx, c -> ToolCallOutput(c.id, c.name, "res-$idx") }
                    )
                )
            )
        )
        val modelPartsA = contentsA[1].asObj()!!.arr("parts")!!
        val userPartsA = contentsA[2].asObj()!!.arr("parts")!!
        assertEquals("sig-parallel-0", modelPartsA[0].asObj()!!.str("thoughtSignature"))
        assertFalse(modelPartsA[1].asObj()!!.containsKey("thoughtSignature"))
        assertFalse(modelPartsA[0].asObj()!!.obj("functionCall")!!.containsKey("id"))
        assertFalse(modelPartsA[1].asObj()!!.obj("functionCall")!!.containsKey("id"))
        assertFalse(userPartsA[0].asObj()!!.obj("functionResponse")!!.containsKey("id"))
        assertFalse(userPartsA[1].asObj()!!.obj("functionResponse")!!.containsKey("id"))

        // Case B: genuine provider functionCall.id echoed in both functionCall and functionResponse
        val sseWithId = """data: {"candidates":[{"content":{"parts":[{"functionCall":{"id":"call_real_99","name":"github_repo_tree","args":{"owner":"a","repo":"b"}},"thoughtSignature":"sig-99"}]}}]}""" + "\n\n"
        val (srvB, urlB) = startSseServer(sseWithId)
        val resB = try {
            GeminiProtocol().stream(
                ProtocolRequest(urlB, "AIza-test", geminiModel(), listOf(userMessage()), "sys", ReasoningEffort.LOW, emptyMap())
            ) {}
        } finally {
            srvB.stop(0)
        }

        val realCall = resB.toolCalls.single()
        assertEquals("call_real_99", realCall.providerCallId)
        assertEquals("call_real_99", realCall.id)
        assertEquals("sig-99", realCall.thoughtSignature)

        val contentsB = GeminiHistoryBuilder.buildContents(
            ProtocolRequest(
                baseUrl = urlB,
                apiKey = "AIza-test",
                model = geminiModel(),
                history = listOf(userMessage()),
                systemPrompt = "sys",
                effort = ReasoningEffort.LOW,
                attachmentsByMessageId = emptyMap(),
                toolTurns = listOf(
                    ToolTurnRecord(
                        assistantText = "",
                        calls = listOf(realCall),
                        results = listOf(ToolCallOutput(realCall.id, realCall.name, "tree-ok"))
                    )
                )
            )
        )
        val fcPartB = contentsB[1].asObj()!!.arr("parts")!![0].asObj()!!
        val frPartB = contentsB[2].asObj()!!.arr("parts")!![0].asObj()!!
        assertEquals("call_real_99", fcPartB.obj("functionCall")!!.str("id"))
        assertEquals("sig-99", fcPartB.str("thoughtSignature"))
        assertEquals("call_real_99", frPartB.obj("functionResponse")!!.str("id"))
        assertTrue(fcPartB.obj("functionCall")!!.containsKey("args"))
    }
}
