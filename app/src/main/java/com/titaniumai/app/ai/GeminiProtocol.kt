package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.bool
import com.titaniumai.app.ai.JsonSafe.int
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.ReasoningEffort
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class GeminiProtocol : ChatProtocol {

    override suspend fun stream(
        request: ProtocolRequest,
        onChunk: (StreamChunk) -> Unit
    ): ProtocolStreamResult {
        val baseUrl = request.baseUrl.trimEnd('/')
        val modelPath = if (request.model.id.startsWith("models/")) request.model.id else "models/${request.model.id}"
        val endpoint = "$baseUrl/$modelPath:streamGenerateContent?alt=sse&key=${request.apiKey}"
        val body = buildRequestBody(request).toString()

        val conn = ProtocolHttp.openSsePost(
            endpoint = endpoint,
            body = body,
            providerName = request.model.provider.displayName,
            modelId = request.model.id
        ) {}

        val textBuf = StringBuilder()
        val thinkBuf = StringBuilder()
        val toolCalls = mutableListOf<ToolCallRequest>()
        var usage = TokenUsage()
        var finishReason = ""

        ProtocolHttp.readSse(conn) { _, data ->
            val root = JsonSafe.parse(data).asObj() ?: return@readSse

            root.obj("usageMetadata")?.let { meta ->
                val inp = meta.int("promptTokenCount") ?: 0
                val out = (meta.int("candidatesTokenCount") ?: 0) + (meta.int("thoughtsTokenCount") ?: 0)
                if (inp > 0 || out > 0) {
                    val deltaUsage = TokenUsage(inp, out)
                    usage = usage.merge(deltaUsage)
                    onChunk(StreamChunk(usage = deltaUsage))
                }
            }

            val candidate = root.arr("candidates")?.firstOrNull().asObj()
            candidate.str("finishReason")?.takeIf { it.isNotBlank() }?.let { finishReason = it }
            val parts = candidate.obj("content").arr("parts") ?: return@readSse
            parts.forEach { partEl ->
                val part = partEl.asObj() ?: return@forEach
                part.obj("functionCall")?.let { fc ->
                    val name = fc.str("name").orEmpty()
                    if (name.isNotBlank()) {
                        val argsObj = fc.obj("args") ?: buildJsonObject {}
                        toolCalls.add(
                            ToolCallRequest(
                                id = "gemini_call_${toolCalls.size + 1}",
                                name = name,
                                argumentsJson = argsObj.toString()
                            )
                        )
                    }
                    return@forEach
                }
                val text = part.str("text").orEmpty()
                if (text.isEmpty()) return@forEach
                val isThought = part.bool("thought") == true
                if (isThought) {
                    thinkBuf.append(text)
                    onChunk(StreamChunk(thinkingDelta = text))
                } else {
                    textBuf.append(text)
                    onChunk(StreamChunk(textDelta = text))
                }
            }
        }

        return ProtocolStreamResult(
            text = textBuf.toString(),
            thinking = thinkBuf.toString(),
            toolCalls = toolCalls,
            usage = usage,
            isTruncated = finishReason.equals("MAX_TOKENS", ignoreCase = true) ||
                finishReason.equals("length", ignoreCase = true),
            stopReason = finishReason
        )
    }

    private fun buildRequestBody(request: ProtocolRequest): JsonObject = buildJsonObject {
        if (request.systemPrompt.isNotBlank()) {
            put("systemInstruction", buildJsonObject {
                put("parts", buildJsonArray {
                    add(buildJsonObject { put("text", request.systemPrompt) })
                })
            })
        }
        if (request.model.supportsReasoning && request.effort != ReasoningEffort.OFF) {
            val budget = when (request.effort) {
                ReasoningEffort.LOW -> 1024
                ReasoningEffort.MEDIUM -> 4096
                ReasoningEffort.HIGH -> 8192
                ReasoningEffort.OFF -> 0
            }
            put("generationConfig", buildJsonObject {
                put("thinkingConfig", buildJsonObject {
                    put("includeThoughts", true)
                    put("thinkingBudget", budget)
                })
            })
        }
        if (request.tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                add(buildJsonObject {
                    put("functionDeclarations", buildJsonArray {
                        request.tools.forEach { tool ->
                            val schema = sanitizeSchemaForGemini(JsonSafe.parse(tool.inputSchemaJson).asObj())
                            add(buildJsonObject {
                                put("name", tool.name)
                                put("description", tool.description)
                                put("parameters", schema)
                            })
                        }
                    })
                })
            })
        }
        put("contents", buildContents(request))
    }

    private fun buildContents(request: ProtocolRequest): JsonArray = buildJsonArray {
        request.history.forEach { msg ->
            val role = if (msg.role == MessageRole.USER) "user" else "model"
            val msgAtt = request.attachmentsByMessageId[msg.id].orEmpty()
            add(buildJsonObject {
                put("role", role)
                put("parts", buildJsonArray {
                    add(buildJsonObject { put("text", ProtocolHttp.appendTextAttachments(msg.content, msgAtt)) })
                    if (request.model.supportsVision) {
                        msgAtt.filter { it.isImage && !it.base64Data.isNullOrBlank() }.forEach { img ->
                            add(buildJsonObject {
                                put("inlineData", buildJsonObject {
                                    put("mimeType", img.mimeType)
                                    put("data", img.base64Data ?: "")
                                })
                            })
                        }
                    }
                })
            })
        }
        request.toolTurns.forEach { turn ->
            add(buildJsonObject {
                put("role", "model")
                put("parts", buildJsonArray {
                    if (turn.assistantText.isNotBlank()) {
                        add(buildJsonObject { put("text", turn.assistantText) })
                    }
                    turn.calls.forEach { call ->
                        val argsObj = JsonSafe.parse(call.argumentsJson).asObj() ?: buildJsonObject {}
                        add(buildJsonObject {
                            put("functionCall", buildJsonObject {
                                put("name", call.name)
                                put("args", argsObj)
                            })
                        })
                    }
                })
            })
            add(buildJsonObject {
                put("role", "user")
                put("parts", buildJsonArray {
                    turn.results.forEach { res ->
                        add(buildJsonObject {
                            put("functionResponse", buildJsonObject {
                                put("name", res.toolName)
                                put("response", buildJsonObject { put("result", res.content) })
                            })
                        })
                    }
                })
            })
        }
    }

    private fun sanitizeSchemaForGemini(raw: JsonObject?): JsonObject {
        if (raw == null) return buildJsonObject { put("type", "object") }
        return buildJsonObject {
            raw.forEach { (k, v) ->
                if (k != "\$schema" && k != "additionalProperties") put(k, v)
            }
            if (!raw.containsKey("type")) put("type", "object")
        }
    }
}
