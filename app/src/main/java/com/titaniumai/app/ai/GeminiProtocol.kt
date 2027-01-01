package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.bool
import com.titaniumai.app.ai.JsonSafe.int
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.MessageRole
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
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
        val endpoint = "$baseUrl/$modelPath:streamGenerateContent?alt=sse"
        val body = buildRequestBody(request).toString()

        val conn = ProtocolHttp.openSsePost(
            endpoint = endpoint,
            body = body,
            providerName = request.model.provider.displayName,
            modelId = request.model.id
        ) {
            if (request.apiKey.isNotBlank()) setRequestProperty("x-goog-api-key", request.apiKey)
        }

        val textBuf = StringBuilder()
        val thinkBuf = StringBuilder()
        val toolCalls = mutableListOf<ToolCallRequest>()
        var usage = TokenUsage()
        var finishReason = ""

        ProtocolHttp.readSse(conn) { _, data ->
            val root = JsonSafe.parse(data).asObj() ?: return@readSse

            root.obj("usageMetadata")?.let { meta ->
                val deltaUsage = com.titaniumai.app.ai.prompt.PromptCachePolicy.parseGeminiUsage(meta)
                if (deltaUsage.inputTokens > 0 || deltaUsage.outputTokens > 0 || deltaUsage.cachedInputTokens > 0) {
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

    internal fun buildRequestBody(request: ProtocolRequest): JsonObject = buildJsonObject {
        if (request.systemPrompt.isNotBlank()) {
            put("systemInstruction", buildJsonObject {
                put("parts", buildJsonArray {
                    add(buildJsonObject { put("text", request.systemPrompt) })
                })
            })
        }
        com.titaniumai.app.ai.capabilities.ReasoningRequestMapper.mapGeminiThinkingConfig(
            model = request.model,
            requestedEffort = request.effort,
            fallback = request.reasoningFallback
        )?.let { thinkingCfg ->
            put("generationConfig", buildJsonObject {
                put("thinkingConfig", thinkingCfg)
            })
        }
        if (request.tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                add(buildJsonObject {
                    put("functionDeclarations", buildJsonArray {
                        request.tools.sortedBy { it.name }.forEach { tool ->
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
        val safeHistory = AgentTurn.ensureLeadingUserRole(request.history)
        val lastUserId = safeHistory.lastOrNull { it.role == MessageRole.USER }?.id
        val grouped = groupAdjacentByRole(safeHistory)
        grouped.forEach { (role, group) ->
            val apiRole = if (role == MessageRole.USER) "user" else "model"
            add(buildJsonObject {
                put("role", apiRole)
                put("parts", buildJsonArray {
                    group.forEach { msg ->
                        val msgAtt = request.attachmentsByMessageId[msg.id].orEmpty()
                        val baseText = ProtocolHttp.appendTextAttachments(msg.content, msgAtt)
                        val text = if (msg.id == lastUserId) {
                            ProtocolHttp.appendDynamicTurnContext(baseText, request.dynamicTurnContext)
                        } else {
                            baseText
                        }
                        add(buildJsonObject { put("text", text) })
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

    internal fun sanitizeSchemaForGemini(raw: JsonObject?): JsonObject {
        if (raw == null) return buildJsonObject { put("type", "object") }
        val sanitized = sanitizeSchemaObject(raw)
        return if (sanitized.containsKey("type")) sanitized
        else buildJsonObject {
            sanitized.forEach { (k, v) -> put(k, v) }
            put("type", "object")
        }
    }

    private fun sanitizeSchemaElement(el: JsonElement): JsonElement = when (el) {
        is JsonObject -> sanitizeSchemaObject(el)
        is JsonArray -> buildJsonArray { el.forEach { add(sanitizeSchemaElement(it)) } }
        else -> el
    }

    private fun sanitizeSchemaObject(obj: JsonObject): JsonObject = buildJsonObject {
        obj.forEach { (k, v) ->
            if (k in UNSUPPORTED_SCHEMA_KEYS) return@forEach
            if (k == "properties" && v is JsonObject) {
                put("properties", buildJsonObject {
                    v.forEach { (propName, propSchema) ->
                        put(propName, sanitizeSchemaElement(propSchema))
                    }
                })
            } else {
                put(k, sanitizeSchemaElement(v))
            }
        }
    }

    companion object {
        private val UNSUPPORTED_SCHEMA_KEYS = setOf(
            "\$schema",
            "\$id",
            "\$defs",
            "definitions",
            "additionalProperties",
            "additionalItems",
            "examples",
            "exclusiveMinimum",
            "exclusiveMaximum"
        )
    }
}
