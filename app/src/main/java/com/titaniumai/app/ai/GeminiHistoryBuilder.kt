package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.MessageRole
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Builds Gemini `contents` payload while preserving `thoughtSignature` as a
 * sibling of `functionCall` on the `part` object and echoing `id` only when
 * the provider returned a genuine call identifier.
 */
internal object GeminiHistoryBuilder {

    fun buildContents(request: ProtocolRequest): JsonArray = buildJsonArray {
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
            val callsById = turn.calls.associateBy { it.id }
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
                                call.providerCallId?.takeIf { it.isNotBlank() }?.let { put("id", it) }
                                put("name", call.name)
                                put("args", argsObj)
                            })
                            call.thoughtSignature?.takeIf { it.isNotBlank() }?.let {
                                put("thoughtSignature", it)
                            }
                        })
                    }
                })
            })
            add(buildJsonObject {
                put("role", "user")
                put("parts", buildJsonArray {
                    turn.results.forEach { res ->
                        val matchedCall = callsById[res.callId]
                        add(buildJsonObject {
                            put("functionResponse", buildJsonObject {
                                matchedCall?.providerCallId?.takeIf { it.isNotBlank() }?.let { put("id", it) }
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
}
