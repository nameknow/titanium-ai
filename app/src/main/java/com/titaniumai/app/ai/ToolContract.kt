package com.titaniumai.app.ai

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
    val argumentsPreview: String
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
    val discoveredTools: List<AppTool> = emptyList()
)

interface AppTool {
    val definition: ToolDefinition
    val approvalMetadata: ToolApprovalMeta? get() = null
    val isReadOnly: Boolean get() = false
    suspend fun execute(args: JsonObject): ToolExecutionResult
}
