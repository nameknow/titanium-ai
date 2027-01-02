package com.titaniumai.app.ai

import com.titaniumai.app.ai.trace.TraceSource
import com.titaniumai.app.ai.trace.TraceStepType
import com.titaniumai.app.data.StoredAttachment
import kotlinx.serialization.json.JsonObject

data class ToolDefinition(
    val name: String,
    val description: String,
    val inputSchemaJson: String
)

data class ToolApprovalMeta(
    val serverId: String,
    val serverName: String,
    val remoteToolName: String,
    val requiresApproval: Boolean
)

data class ToolApprovalRequest(
    val serverId: String,
    val serverName: String,
    val toolName: String,
    val remoteToolName: String,
    val argumentsPreview: String,
    val reason: String = "",
    val allowTrustServer: Boolean = true
)

enum class ToolApprovalDecision {
    ALLOW_ONCE,
    TRUST_SERVER,
    DENY
}

data class ToolExecutionResult(
    val content: String,
    val summary: String,
    val sources: List<String> = emptyList(),
    val isError: Boolean = false,
    val discoveredTools: List<AppTool> = emptyList(),
    val traceSources: List<TraceSource> = emptyList(),
    val traceType: TraceStepType = TraceStepType.TOOL,
    val generatedAttachments: List<StoredAttachment> = emptyList()
)

interface AppTool {
    val definition: ToolDefinition
    val approvalMetadata: ToolApprovalMeta? get() = null
    val isReadOnly: Boolean get() = false
    val canReadPrivateData: Boolean get() = false
    val isOutboundWebTool: Boolean get() = false
    val traceType: TraceStepType get() = TraceStepType.TOOL
    suspend fun execute(args: JsonObject): ToolExecutionResult
}
