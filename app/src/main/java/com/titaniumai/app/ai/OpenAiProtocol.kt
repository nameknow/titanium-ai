package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.int
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.ProviderId
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class OpenAiProtocol : ChatProtocol {

    private class PendingToolCall(
        var id: String = "",
        var name: String = "",
        val args: StringBuilder = StringBuilder()
    )

    override suspend fun stream(
        request: ProtocolRequest,
        onChunk: (StreamChunk) -> Unit
    ): ProtocolStreamResult {
        val baseUrl = request.baseUrl.trimEnd('/')
        val endpoint = if (baseUrl.endsWith("/chat/completions")) baseUrl else "$baseUrl/chat/completions"
        val body = buildRequestBody(request).toString()

        val conn = ProtocolHttp.openSsePost(
            endpoint = endpoint,
            body = body,
            providerName = request.model.provider.displayName,
            modelId = request.model.id
        ) {
            if (request.apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer ${request.apiKey}")
            setRequestProperty("HTTP-Referer", "https://github.com/nameknow/titanium-ai")
            setRequestProperty("X-Title", "Titanium AI")
        }

        val textBuf = StringBuilder()
        val thinkBuf = StringBuilder()
        val pendingTools = linkedMapOf<Int, PendingToolCall>()
        var usage = TokenUsage()
        var finishReason = ""

        ProtocolHttp.readSse(conn) { _, data ->
            if (data == "[DONE]") return@readSse
            val root = JsonSafe.parse(data).asObj() ?: return@readSse

            root.obj("usage")?.let { u ->
                val inp = u.int("prompt_tokens") ?: u.int("input_tokens") ?: 0
                val out = u.int("completion_tokens") ?: u.int("output_tokens") ?: 0
                if (inp > 0 || out > 0) {
                    val deltaUsage = TokenUsage(inp, out)
                    usage = usage.merge(deltaUsage)
                    onChunk(StreamChunk(usage = deltaUsage))
                }
            }

            val choice = root.arr("choices")?.firstOrNull().asObj()
            choice.str("finish_reason")?.takeIf { it.isNotBlank() }?.let { finishReason = it }
            val delta = choice.obj("delta") ?: return@readSse
            val reasoning = delta.str("reasoning_content") ?: delta.str("reasoning").orEmpty()
            val text = delta.str("content").orEmpty()

            delta.arr("tool_calls")?.forEachIndexed { fallbackIdx, el ->
                val tc = el.asObj() ?: return@forEachIndexed
                val index = tc.int("index") ?: fallbackIdx
                val slot = pendingTools.getOrPut(index) { PendingToolCall() }
                tc.str("id")?.takeIf { it.isNotBlank() }?.let { slot.id = it }
                val fn = tc.obj("function")
                fn.str("name")?.takeIf { it.isNotBlank() }?.let { slot.name += it }
                fn.str("arguments")?.let { slot.args.append(it) }
            }

            if (text.isNotEmpty() || reasoning.isNotEmpty()) {
                textBuf.append(text)
                thinkBuf.append(reasoning)
                onChunk(StreamChunk(textDelta = text, thinkingDelta = reasoning))
            }
        }

        val toolCalls = pendingTools.entries.sortedBy { it.key }.mapIndexedNotNull { idx, (_, slot) ->
            if (slot.name.isBlank()) return@mapIndexedNotNull null
            ToolCallRequest(
                id = slot.id.ifBlank { "call_${idx + 1}" },
                name = slot.name.trim(),
                argumentsJson = slot.args.toString().ifBlank { "{}" }
            )
        }
        return ProtocolStreamResult(
            text = textBuf.toString(),
            thinking = thinkBuf.toString(),
            toolCalls = toolCalls,
            usage = usage,
            isTruncated = finishReason.equals("length", ignoreCase = true),
            stopReason = finishReason
        )
    }

    private fun buildRequestBody(request: ProtocolRequest): JsonObject = buildJsonObject {
        put("model", request.model.id)
        put("stream", true)
        if (request.model.provider != ProviderId.PERPLEXITY) {
            put("stream_options", buildJsonObject { put("include_usage", true) })
        }
        if (request.model.supportsReasoning && request.effort.apiValue != null && request.model.provider != ProviderId.GROQ) {
            put("reasoning_effort", request.effort.apiValue)
        }
        if (request.tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                request.tools.forEach { tool ->
                    val params = JsonSafe.parse(tool.inputSchemaJson).asObj()
                        ?: buildJsonObject { put("type", "object") }
                    add(buildJsonObject {
                        put("type", "function")
                        put("function", buildJsonObject {
                            put("name", tool.name)
                            put("description", tool.description)
                            put("parameters", params)
                        })
                    })
                }
            })
        }
        put("messages", buildMessages(request))
    }

    private fun buildMessages(request: ProtocolRequest): JsonArray = buildJsonArray {
        if (request.systemPrompt.isNotBlank()) {
            add(buildJsonObject {
                put("role", "system")
                put("content", request.systemPrompt)
            })
        }
        request.history.forEach { msg ->
            val role = if (msg.role == MessageRole.USER) "user" else "assistant"
            val msgAtt = request.attachmentsByMessageId[msg.id].orEmpty()
            val imgs = if (request.model.supportsVision) {
                msgAtt.filter { it.isImage && !it.base64Data.isNullOrBlank() }
            } else {
                emptyList()
            }
            val text = ProtocolHttp.appendTextAttachments(msg.content, msgAtt)
            if (imgs.isEmpty()) {
                add(buildJsonObject {
                    put("role", role)
                    put("content", text)
                })
            } else {
                add(buildJsonObject {
                    put("role", role)
                    put("content", buildJsonArray {
                        add(buildJsonObject { put("type", "text"); put("text", text) })
                        imgs.forEach { img ->
                            add(buildJsonObject {
                                put("type", "image_url")
                                put("image_url", buildJsonObject {
                                    put("url", "data:${img.mimeType};base64,${img.base64Data}")
                                })
                            })
                        }
                    })
                })
            }
        }
        request.toolTurns.forEach { turn ->
            add(buildJsonObject {
                put("role", "assistant")
                if (turn.assistantText.isNotBlank()) put("content", turn.assistantText)
                put("tool_calls", buildJsonArray {
                    turn.calls.forEach { call ->
                        add(buildJsonObject {
                            put("id", call.id)
                            put("type", "function")
                            put("function", buildJsonObject {
                                put("name", call.name)
                                put("arguments", call.argumentsJson)
                            })
                        })
                    }
                })
            })
            turn.results.forEach { res ->
                add(buildJsonObject {
                    put("role", "tool")
                    put("tool_call_id", res.callId)
                    put("content", res.content)
                })
            }
        }
    }
}
