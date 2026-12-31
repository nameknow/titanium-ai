package com.titaniumai.app.ai

import kotlinx.serialization.json.JsonObject

data class ToolDefinition(
    val name: String,
    val description: String,
    val inputSchemaJson: String
)

data class ToolExecutionResult(
    val content: String,
    val summary: String,
    val sources: List<String> = emptyList(),
    val isError: Boolean = false
)

interface AppTool {
    val definition: ToolDefinition
    suspend fun execute(args: JsonObject): ToolExecutionResult
}
