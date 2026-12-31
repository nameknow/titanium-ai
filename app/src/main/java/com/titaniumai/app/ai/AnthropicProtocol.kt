package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.asObj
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

class AnthropicProtocol : ChatProtocol {

    private class PendingToolBlock(
        val id: String,
        val name: String,
        val inputJson: StringBuilder = StringBuilder()
    )

    override suspend fun stream(
        request: ProtocolRequest,
        onChunk: (StreamChunk) -> Unit
    ): ProtocolStreamResult {
        val endpoint = "${request.baseUrl.trimEnd('/')}/messages"
        val body = buildRequestBody(request).toString()

        val conn = ProtocolHttp.openSsePost(
            endpoint = endpoint,
            body = body,
            providerName = request.model.provider.displayName,
            modelId = request.model.id
        ) {
            setRequestProperty("x-api-key", request.apiKey)
            setRequestProperty("anthropic-version", "2023-06-01")
        }

        val textBuf = StringBuilder()
        val thinkBuf = StringBuilder()
        val pendingBlocks = linkedMapOf<Int, PendingToolBlock>()
        var usage = TokenUsage()
        var stopReason = ""

        ProtocolHttp.readSse(conn) { _, data ->
            val root = JsonSafe.parse(data).asObj() ?: return@readSse
            when (root.str("type")) {
                "message_start" -> {
                    val u = root.obj("message").obj("usage")
                    val inp = u.int("input_tokens") ?: 0
                    if (inp > 0) {
                        val deltaUsage = TokenUsage(inputTokens = inp)
                        usage = usage.merge(deltaUsage)
                        onChunk(StreamChunk(usage = deltaUsage))
                    }
                }
                "message_delta" -> {
                    root.obj("delta").str("stop_reason")?.takeIf { it.isNotBlank() }?.let { stopReason = it }
                    val u = root.obj("usage")
                    val out = u.int("output_tokens") ?: 0
                    if (out > 0) {
                        val deltaUsage = TokenUsage(outputTokens = out)
                        usage = usage.merge(deltaUsage)
                        onChunk(StreamChunk(usage = deltaUsage))
                    }
                }
                "content_block_start" -> {
                    val idx = root.int("index") ?: return@readSse
                    val block = root.obj("content_block") ?: return@readSse
                    if (block.str("type") == "tool_use") {
                        pendingBlocks[idx] = PendingToolBlock(
                            id = block.str("id") ?: "tool_${idx + 1}",
                            name = block.str("name").orEmpty()
                        )
                    }
                }
                "content_block_delta" -> {
                    val idx = root.int("index") ?: -1
                    val delta = root.obj("delta") ?: return@readSse
                    when (delta.str("type")) {
                        "thinking_delta" -> {
                            val t = delta.str("thinking").orEmpty()
                            if (t.isNotEmpty()) {
                                thinkBuf.append(t)
                                onChunk(StreamChunk(thinkingDelta = t))
                            }
                        }
                        "text_delta" -> {
                            val t = delta.str("text").orEmpty()
                            if (t.isNotEmpty()) {
                                textBuf.append(t)
                                onChunk(StreamChunk(textDelta = t))
                            }
                        }
                        "input_json_delta" -> {
                            pendingBlocks[idx]?.inputJson?.append(delta.str("partial_json").orEmpty())
                        }
                    }
                }
            }
        }

        val toolCalls = pendingBlocks.entries.sortedBy { it.key }.mapNotNull { (_, block) ->
            if (block.name.isBlank()) return@mapNotNull null
            ToolCallRequest(
                id = block.id,
                name = block.name,
                argumentsJson = block.inputJson.toString().ifBlank { "{}" }
            )
        }
        return ProtocolStreamResult(
            text = textBuf.toString(),
            thinking = thinkBuf.toString(),
            toolCalls = toolCalls,
            usage = usage,
            isTruncated = stopReason.equals("max_tokens", ignoreCase = true),
            stopReason = stopReason
        )
    }

    private fun buildRequestBody(request: ProtocolRequest): JsonObject = buildJsonObject {
        put("model", request.model.id)
        put("max_tokens", 8192)
        put("stream", true)
        if (request.systemPrompt.isNotBlank()) put("system", request.systemPrompt)
        if (request.model.supportsReasoning && request.effort != ReasoningEffort.OFF) {
            val budget = when (request.effort) {
                ReasoningEffort.LOW -> 1024
                ReasoningEffort.MEDIUM -> 2048
                ReasoningEffort.HIGH -> 4096
                ReasoningEffort.OFF -> 0
            }
            put("thinking", buildJsonObject {
                put("type", "enabled")
                put("budget_tokens", budget)
            })
        }
        if (request.tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                request.tools.forEach { tool ->
                    val schema = JsonSafe.parse(tool.inputSchemaJson).asObj()
                        ?: buildJsonObject { put("type", "object") }
                    add(buildJsonObject {
                        put("name", tool.name)
                        put("description", tool.description)
                        put("input_schema", schema)
                    })
                }
            })
        }
        put("messages", buildMessages(request))
    }

    private fun buildMessages(request: ProtocolRequest): JsonArray = buildJsonArray {
        request.history.forEach { msg ->
            val role = if (msg.role == MessageRole.USER) "user" else "assistant"
            val msgAtt = request.attachmentsByMessageId[msg.id].orEmpty()
            val text = ProtocolHttp.appendTextAttachments(msg.content, msgAtt)
            val imgs = if (request.model.supportsVision) {
                msgAtt.filter { it.isImage && !it.base64Data.isNullOrBlank() }
            } else {
                emptyList()
            }
            add(buildJsonObject {
                put("role", role)
                if (imgs.isEmpty()) {
                    put("content", text)
                } else {
                    put("content", buildJsonArray {
                        imgs.forEach { img ->
                            add(buildJsonObject {
                                put("type", "image")
                                put("source", buildJsonObject {
                                    put("type", "base64")
                                    put("media_type", img.mimeType)
                                    put("data", img.base64Data ?: "")
                                })
                            })
                        }
                        add(buildJsonObject { put("type", "text"); put("text", text) })
                    })
                }
            })
        }
        request.toolTurns.forEach { turn ->
            add(buildJsonObject {
                put("role", "assistant")
                put("content", buildJsonArray {
                    if (turn.assistantText.isNotBlank()) {
                        add(buildJsonObject { put("type", "text"); put("text", turn.assistantText) })
                    }
                    turn.calls.forEach { call ->
                        val inputObj = JsonSafe.parse(call.argumentsJson).asObj() ?: buildJsonObject {}
                        add(buildJsonObject {
                            put("type", "tool_use")
                            put("id", call.id)
                            put("name", call.name)
                            put("input", inputObj)
                        })
                    }
                })
            })
            add(buildJsonObject {
                put("role", "user")
                put("content", buildJsonArray {
                    turn.results.forEach { res ->
                        add(buildJsonObject {
                            put("type", "tool_result")
                            put("tool_use_id", res.callId)
                            put("content", res.content)
                            if (res.isError) put("is_error", true)
                        })
                    }
                })
            })
        }
    }
}
