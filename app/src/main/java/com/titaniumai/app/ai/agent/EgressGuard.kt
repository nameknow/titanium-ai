package com.titaniumai.app.ai.agent

import com.titaniumai.app.ai.AgentTurn
import com.titaniumai.app.ai.AppTool
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.ToolApprovalRequest
import com.titaniumai.app.ai.ToolCallRequest
import com.titaniumai.app.ai.trace.TraceStepType
import kotlinx.serialization.json.JsonObject

/**
 * Evaluates outbound data-exfiltration guards for tool calls:
 * 1. After private data (GitHub PAT / MCP) is read in the same turn, any outbound web call requires approval.
 * 2. When local memories or project notes are in the prompt, `web_read_page` to any URL not returned
 *    by `web_search` in this turn requires explicit one-time user approval.
 */
internal object EgressGuard {

    fun isPrivateDataTool(call: ToolCallRequest, tool: AppTool): Boolean =
        tool.canReadPrivateData ||
            call.name == "github_repo_tree" ||
            call.name == "github_read_file" ||
            tool.traceType == TraceStepType.MCP

    fun isOutboundWebTool(call: ToolCallRequest, tool: AppTool): Boolean =
        tool.isOutboundWebTool || call.name == "web_search" || call.name == "web_read_page"

    fun needsSequentialEvaluation(call: ToolCallRequest, tool: AppTool, turn: AgentTurn): Boolean =
        isPrivateDataTool(call, tool) ||
            (turn.taintedWithPrivateData && isOutboundWebTool(call, tool)) ||
            (turn.hasPrivatePromptContext && call.name == "web_read_page")

    fun buildApprovalIfRequired(
        call: ToolCallRequest,
        tool: AppTool,
        turn: AgentTurn,
        argsObj: JsonObject,
        argsPreview: String
    ): ToolApprovalRequest? {
        if (turn.taintedWithPrivateData && isOutboundWebTool(call, tool)) {
            return ToolApprovalRequest(
                serverId = "web_egress_guard",
                serverName = "Dış Web İsteği",
                toolName = call.name,
                remoteToolName = call.name,
                argumentsPreview = argsPreview,
                reason = "Bu turda özel veri (GitHub/MCP) okunduğu için dış web isteği veri sızdırma koruması gereği onayınıza sunuluyor.",
                allowTrustServer = false
            )
        }
        if (turn.hasPrivatePromptContext && call.name == "web_read_page") {
            val targetUrl = argsObj.str("url").orEmpty().trim()
            if (targetUrl.isNotEmpty() && !turn.isVerifiedSearchUrl(targetUrl)) {
                return ToolApprovalRequest(
                    serverId = "web_egress_guard",
                    serverName = "Dış Web İsteği",
                    toolName = call.name,
                    remoteToolName = call.name,
                    argumentsPreview = argsPreview,
                    reason = "Hafıza veya proje bağlamı aktifken arama sonuçlarında yer almayan bir adrese istek tespit edildi.",
                    allowTrustServer = false
                )
            }
        }
        return null
    }
}
