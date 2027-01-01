package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.int
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.capabilities.ReasoningRequestMapper
import com.titaniumai.app.ai.capabilities.StreamOptionsFallbackOverride
import com.titaniumai.app.ai.capabilities.ThinkTagSplitter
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
        val explicitThinkBuf = StringBuilder()
        val pendingTools = linkedMapOf<Int, PendingToolCall>()
        val thinkSplitter = ThinkTagSplitter()
        var usage = TokenUsage()
        var finishReason = ""

        ProtocolHttp.readSse(conn) { _, data ->
            if (data == "[DONE]") return@readSse
            val root = JsonSafe.parse(data).asObj() ?: return@readSse

            root.obj("usage")?.let { u ->
                val deltaUsage = com.titaniumai.app.ai.prompt.PromptCachePolicy.parseOpenAiUsage(u)
                if (deltaUsage.inputTokens > 0 || deltaUsage.outputTokens > 0 || deltaUsage.cachedInputTokens > 0) {
                    usage = usage.merge(deltaUsage)
                    onChunk(StreamChunk(usage = deltaUsage))
                }
            }

            val choice = root.arr("choices")?.firstOrNull().asObj()
            choice.str("finish_reason")?.takeIf { it.isNotBlank() }?.let { finishReason = it }
            val delta = choice.obj("delta") ?: return@readSse
            val explicitReasoning = extractExplicitReasoning(delta)
            val rawText = delta.str("content").orEmpty()
            val split = if (rawText.isNotEmpty()) thinkSplitter.process(rawText) else ThinkTagSplitter.SplitOutput()
            val combinedThinking = explicitReasoning + split.thinkingDelta

            delta.arr("tool_calls")?.forEachIndexed { fallbackIdx, el ->
                val tc = el.asObj() ?: return@forEachIndexed
                val index = tc.int("index") ?: fallbackIdx
                val slot = pendingTools.getOrPut(index) { PendingToolCall() }
                tc.str("id")?.takeIf { it.isNotBlank() }?.let { slot.id = it }
                val fn = tc.obj("function")
                fn.str("name")?.takeIf { it.isNotBlank() }?.let { slot.name += it }
                fn.str("arguments")?.let { slot.args.append(it) }
            }

            if (explicitReasoning.isNotEmpty()) explicitThinkBuf.append(explicitReasoning)
            if (split.textDelta.isNotEmpty() || combinedThinking.isNotEmpty()) {
                textBuf.append(split.textDelta)
                thinkBuf.append(combinedThinking)
                onChunk(StreamChunk(textDelta = split.textDelta, thinkingDelta = combinedThinking))
            }
        }

        val tail = thinkSplitter.flush()
        if (tail.unclosedThinkRecovered) {
            thinkBuf.clear()
            thinkBuf.append(explicitThinkBuf)
            textBuf.append(tail.textDelta)
            onChunk(StreamChunk(textDelta = tail.textDelta))
        } else if (tail.textDelta.isNotEmpty() || tail.thinkingDelta.isNotEmpty()) {
            textBuf.append(tail.textDelta)
            thinkBuf.append(tail.thinkingDelta)
            onChunk(StreamChunk(textDelta = tail.textDelta, thinkingDelta = tail.thinkingDelta))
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

    internal fun extractExplicitReasoning(delta: JsonObject): String {
        val direct = delta.str("reasoning_content")?.takeIf { it.isNotEmpty() }
            ?: delta.str("reasoning")?.takeIf { it.isNotEmpty() }
        if (!direct.isNullOrEmpty()) return direct
        return buildString {
            delta.arr("reasoning_details")?.forEach { el ->
                val item = el.asObj() ?: return@forEach
                val part = item.str("text")?.takeIf { it.isNotEmpty() }
                    ?: item.str("summary")?.takeIf { it.isNotEmpty() }
                    ?: ""
                if (part.isNotEmpty()) append(part)
            }
        }
    }

    internal fun buildRequestBody(request: ProtocolRequest): JsonObject = buildJsonObject {
        put("model", request.model.id)
        put("stream", true)
        if (request.model.provider != ProviderId.PERPLEXITY &&
            request.streamOptionsFallback != StreamOptionsFallbackOverride.DROP_STREAM_OPTIONS
        ) {
            put("stream_options", buildJsonObject { put("include_usage", true) })
        }
        com.titaniumai.app.ai.prompt.PromptCachePolicy.openAiPromptCacheKey(request)?.let {
            put("prompt_cache_key", it)
        }
        ReasoningRequestMapper.mapOpenAiCompatFields(
            model = request.model,
            requestedEffort = request.effort,
            fallback = request.reasoningFallback
        ).forEach { (key, value) -> put(key, value) }
        if (request.tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                request.tools.sortedBy { it.name }.forEach { tool ->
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
        val useOrCache = com.titaniumai.app.ai.prompt.PromptCachePolicy.shouldUseOpenRouterEphemeralCache(
            request.model, request.cacheFallback
        )
        if (request.systemPrompt.isNotBlank()) {
            add(buildJsonObject {
                put("role", "system")
                if (useOrCache) {
                    put("content", buildJsonArray {
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", request.systemPrompt)
                            put("cache_control", com.titaniumai.app.ai.prompt.PromptCachePolicy.ephemeralCacheControl())
                        })
                    })
                } else {
                    put("content", request.systemPrompt)
                }
            })
        }
        val lastUserIdx = request.history.indexOfLast { it.role == MessageRole.USER }
        request.history.forEachIndexed { idx, msg ->
            val role = if (msg.role == MessageRole.USER) "user" else "assistant"
            val msgAtt = request.attachmentsByMessageId[msg.id].orEmpty()
            val imgs = if (request.model.supportsVision) {
                msgAtt.filter { it.isImage && !it.base64Data.isNullOrBlank() }
            } else {
                emptyList()
            }
            val baseText = ProtocolHttp.appendTextAttachments(msg.content, msgAtt)
            val text = if (idx == lastUserIdx) {
                ProtocolHttp.appendDynamicTurnContext(baseText, request.dynamicTurnContext)
            } else {
                baseText
            }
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
