package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.int
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.capabilities.ReasoningRequestMapper
import com.titaniumai.app.ai.prompt.PromptCachePolicy
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.MessageRole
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

    private sealed interface PendingThinkingSlot {
        class Thinking(
            val thinking: StringBuilder = StringBuilder(),
            val signature: StringBuilder = StringBuilder()
        ) : PendingThinkingSlot

        class Redacted(val data: String) : PendingThinkingSlot
    }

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
        val pendingThinking = linkedMapOf<Int, PendingThinkingSlot>()
        var usage = TokenUsage()
        var stopReason = ""

        ProtocolHttp.readSse(conn) { _, data ->
            val root = JsonSafe.parse(data).asObj() ?: return@readSse
            when (root.str("type")) {
                "message_start" -> {
                    val deltaUsage = com.titaniumai.app.ai.prompt.PromptCachePolicy.parseAnthropicStartUsage(
                        root.obj("message").obj("usage")
                    )
                    if (deltaUsage.inputTokens > 0 || deltaUsage.cachedInputTokens > 0) {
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
                    when (block.str("type")) {
                        "tool_use" -> pendingBlocks[idx] = PendingToolBlock(
                            id = block.str("id") ?: "tool_${idx + 1}",
                            name = block.str("name").orEmpty()
                        )
                        "thinking" -> {
                            val initThink = block.str("thinking").orEmpty()
                            val initSig = block.str("signature").orEmpty()
                            pendingThinking[idx] = PendingThinkingSlot.Thinking(
                                thinking = StringBuilder(initThink),
                                signature = StringBuilder(initSig)
                            )
                            if (initThink.isNotEmpty()) {
                                thinkBuf.append(initThink)
                                onChunk(StreamChunk(thinkingDelta = initThink))
                            }
                        }
                        "redacted_thinking" -> {
                            val redactedData = block.str("data").orEmpty()
                            if (redactedData.isNotEmpty()) {
                                pendingThinking[idx] = PendingThinkingSlot.Redacted(redactedData)
                            }
                        }
                    }
                }
                "content_block_delta" -> {
                    val idx = root.int("index") ?: -1
                    val delta = root.obj("delta") ?: return@readSse
                    when (delta.str("type")) {
                        "thinking_delta" -> {
                            val t = delta.str("thinking").orEmpty()
                            if (t.isNotEmpty()) {
                                val slot = pendingThinking.getOrPut(idx) { PendingThinkingSlot.Thinking() }
                                if (slot is PendingThinkingSlot.Thinking) slot.thinking.append(t)
                                thinkBuf.append(t)
                                onChunk(StreamChunk(thinkingDelta = t))
                            }
                        }
                        "signature_delta" -> {
                            val sig = delta.str("signature").orEmpty()
                            if (sig.isNotEmpty()) {
                                val slot = pendingThinking.getOrPut(idx) { PendingThinkingSlot.Thinking() }
                                if (slot is PendingThinkingSlot.Thinking) slot.signature.append(sig)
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
        val thinkingBlocks = pendingThinking.entries.sortedBy { it.key }.mapNotNull { (_, slot) ->
            when (slot) {
                is PendingThinkingSlot.Thinking -> {
                    val t = slot.thinking.toString()
                    val s = slot.signature.toString()
                    if (t.isEmpty() && s.isEmpty()) null else ThinkingBlock.Thinking(t, s)
                }
                is PendingThinkingSlot.Redacted -> ThinkingBlock.RedactedThinking(slot.data)
            }
        }
        return ProtocolStreamResult(
            text = textBuf.toString(),
            thinking = thinkBuf.toString(),
            thinkingBlocks = thinkingBlocks,
            toolCalls = toolCalls,
            usage = usage,
            isTruncated = stopReason.equals("max_tokens", ignoreCase = true),
            stopReason = stopReason
        )
    }

    internal fun buildRequestBody(request: ProtocolRequest): JsonObject = buildJsonObject {
        val reasoningFields = ReasoningRequestMapper.mapAnthropicFields(
            model = request.model,
            requestedEffort = request.effort,
            fallback = request.reasoningFallback
        )
        val budgetTokens = reasoningFields["thinking"].asObj().int("budget_tokens") ?: 0
        val maxTokens = when {
            budgetTokens > 0 -> maxOf(budgetTokens + 8192, 12288)
            reasoningFields.containsKey("thinking") -> 12288
            else -> 8192
        }
        put("model", request.model.id)
        put("max_tokens", maxTokens)
        put("stream", true)
        val useCache = PromptCachePolicy.shouldUseAnthropicCacheControl(request)
        if (request.systemPrompt.isNotBlank()) {
            if (useCache) {
                put("system", buildJsonArray {
                    add(buildJsonObject {
                        put("type", "text")
                        put("text", request.systemPrompt)
                        put("cache_control", PromptCachePolicy.ephemeralCacheControl())
                    })
                })
            } else {
                put("system", request.systemPrompt)
            }
        }
        reasoningFields.forEach { (key, value) -> put(key, value) }
        if (request.tools.isNotEmpty()) {
            val sortedTools = request.tools.sortedBy { it.name }
            put("tools", buildJsonArray {
                sortedTools.forEachIndexed { idx, tool ->
                    val schema = JsonSafe.parse(tool.inputSchemaJson).asObj()
                        ?: buildJsonObject { put("type", "object") }
                    add(buildJsonObject {
                        put("name", tool.name)
                        put("description", tool.description)
                        put("input_schema", schema)
                        if (useCache && idx == sortedTools.lastIndex) {
                            put("cache_control", PromptCachePolicy.ephemeralCacheControl())
                        }
                    })
                }
            })
        }
        put("messages", buildMessages(request))
    }

    private fun buildMessages(request: ProtocolRequest): JsonArray = buildJsonArray {
        val safeHistory = AgentTurn.ensureLeadingUserRole(request.history)
        val grouped = groupAdjacentByRole(safeHistory)
        val lastUserGroupIdx = grouped.indexOfLast { it.first == MessageRole.USER }
        grouped.forEachIndexed { groupIdx, (role, group) ->
            val apiRole = if (role == MessageRole.USER) "user" else "assistant"
            val blocks = mutableListOf<JsonObject>()
            group.forEachIndexed { msgIdx, msg ->
                val msgAtt = request.attachmentsByMessageId[msg.id].orEmpty()
                val baseText = ProtocolHttp.appendTextAttachments(msg.content, msgAtt)
                val text = if (groupIdx == lastUserGroupIdx && msgIdx == group.lastIndex) {
                    ProtocolHttp.appendDynamicTurnContext(baseText, request.dynamicTurnContext)
                } else {
                    baseText
                }
                val imgs = if (request.model.supportsVision) {
                    msgAtt.filter { it.isImage && !it.base64Data.isNullOrBlank() }
                } else {
                    emptyList()
                }
                imgs.forEach { img ->
                    blocks.add(buildJsonObject {
                        put("type", "image")
                        put("source", buildJsonObject {
                            put("type", "base64")
                            put("media_type", img.mimeType)
                            put("data", img.base64Data ?: "")
                        })
                    })
                }
                blocks.add(buildJsonObject { put("type", "text"); put("text", text) })
            }
            add(buildJsonObject {
                put("role", apiRole)
                if (blocks.size == 1 && blocks.first().str("type") == "text") {
                    put("content", blocks.first().str("text").orEmpty())
                } else {
                    put("content", buildJsonArray { blocks.forEach { add(it) } })
                }
            })
        }
        request.toolTurns.forEach { turn ->
            add(buildJsonObject {
                put("role", "assistant")
                put("content", buildJsonArray {
                    turn.assistantThinkingBlocks.forEach { tb ->
                        when (tb) {
                            is ThinkingBlock.Thinking -> add(buildJsonObject {
                                put("type", "thinking")
                                put("thinking", tb.thinking)
                                if (tb.signature.isNotEmpty()) put("signature", tb.signature)
                            })
                            is ThinkingBlock.RedactedThinking -> add(buildJsonObject {
                                put("type", "redacted_thinking")
                                put("data", tb.data)
                            })
                        }
                    }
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

    private fun groupAdjacentByRole(history: List<ChatMessage>): List<Pair<MessageRole, List<ChatMessage>>> {
        val groups = mutableListOf<Pair<MessageRole, MutableList<ChatMessage>>>()
        history.forEach { msg ->
            val last = groups.lastOrNull()
            if (last != null && last.first == msg.role) {
                last.second.add(msg)
            } else {
                groups.add(msg.role to mutableListOf(msg))
            }
        }
        return groups
    }
}
