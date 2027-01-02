package com.titaniumai.app.data

import android.content.ContentValues
import android.database.Cursor
import com.titaniumai.app.ai.JsonSafe
import com.titaniumai.app.ai.trace.TraceStepCodec
import kotlinx.serialization.encodeToString

internal object ChatDatabaseMappers {

    fun messageFromCursor(c: Cursor): ChatMessage {
        val rawNames = c.getString(8)
        val storedList = decodeStoredAttachments(c.getString(9))
        val rawTraceSteps = if (c.columnCount > 22) c.getString(22).orEmpty() else ""
        return ChatMessage(
            id = c.getString(0),
            sessionId = c.getString(1),
            role = runCatching { MessageRole.valueOf(c.getString(2)) }.getOrDefault(MessageRole.ASSISTANT),
            content = c.getString(3),
            thinking = c.getString(4),
            searchTrace = c.getString(5),
            thinkingSeconds = c.getInt(6),
            searchSourceCount = c.getInt(7),
            attachmentNames = if (rawNames.isBlank()) storedList.map { it.name } else rawNames.split("||"),
            attachments = storedList,
            modelName = c.getString(10),
            createdAt = c.getLong(11),
            isError = c.getInt(12) == 1,
            isInterrupted = c.getInt(13) == 1,
            isTruncated = c.getInt(14) == 1,
            errorMessage = c.getString(15),
            inputTokens = c.getInt(16),
            outputTokens = c.getInt(17),
            contextOptimized = c.getInt(18) == 1,
            contextDroppedCount = c.getInt(19),
            cachedInputTokens = c.getInt(20),
            thinkingForcedByModel = c.getInt(21) == 1,
            traceSteps = TraceStepCodec.decode(rawTraceSteps)
        )
    }

    fun messageToValues(msg: ChatMessage): ContentValues = ContentValues().apply {
        put("id", msg.id)
        put("session_id", msg.sessionId)
        put("role", msg.role.name)
        put("content", msg.content)
        put("thinking", msg.thinking)
        put("search_trace", msg.searchTrace)
        put("thinking_seconds", msg.thinkingSeconds)
        put("search_sources", msg.searchSourceCount)
        put("attachments", msg.attachmentNames.joinToString("||"))
        put("attachment_paths", encodeStoredAttachments(msg.attachments))
        put("model_name", msg.modelName)
        put("created_at", msg.createdAt)
        put("is_error", if (msg.isError) 1 else 0)
        put("is_interrupted", if (msg.isInterrupted) 1 else 0)
        put("is_truncated", if (msg.isTruncated) 1 else 0)
        put("error_message", msg.errorMessage)
        put("input_tokens", msg.inputTokens)
        put("output_tokens", msg.outputTokens)
        put("context_optimized", if (msg.contextOptimized) 1 else 0)
        put("context_dropped_count", msg.contextDroppedCount)
        put("cached_input_tokens", msg.cachedInputTokens)
        put("thinking_forced", if (msg.thinkingForcedByModel) 1 else 0)
        put("trace_steps_json", TraceStepCodec.encode(msg.traceSteps))
    }

    fun sessionFromCursor(c: Cursor): ChatSession = ChatSession(
        id = c.getString(0),
        title = c.getString(1),
        updatedAt = c.getLong(2),
        isPinned = c.getInt(3) == 1,
        projectId = if (c.columnCount > 4 && !c.isNull(4)) c.getString(4) else null,
        summaryText = if (c.columnCount > 5 && !c.isNull(5)) c.getString(5) else "",
        summaryCutoffCreatedAt = if (c.columnCount > 6 && !c.isNull(6)) c.getLong(6) else 0L
    )

    fun sessionToValues(session: ChatSession): ContentValues = ContentValues().apply {
        put("id", session.id)
        put("title", session.title)
        put("updated_at", session.updatedAt)
        put("is_pinned", if (session.isPinned) 1 else 0)
        if (session.projectId.isNullOrBlank()) putNull("project_id") else put("project_id", session.projectId)
        put("summary_text", session.summaryText)
        put("summary_cutoff_created_at", session.summaryCutoffCreatedAt)
    }

    fun customModelFromCursor(c: Cursor): ModelSpec {
        val prov = runCatching { ProviderId.valueOf(c.getString(0)) }.getOrDefault(ProviderId.CUSTOM)
        val supportsReasoning = c.getInt(3) == 1
        val rawMode = if (c.columnCount > 6) c.getString(6).orEmpty() else ""
        val mode = rawMode.takeIf { it.isNotBlank() }?.let {
            runCatching { com.titaniumai.app.ai.capabilities.ReasoningMode.valueOf(it) }.getOrNull()
        } ?: if (supportsReasoning) com.titaniumai.app.ai.capabilities.ReasoningMode.OPTIONAL
        else com.titaniumai.app.ai.capabilities.ReasoningMode.NONE
        val rawCategory = if (c.columnCount > 7) c.getString(7).orEmpty() else ""
        val category = runCatching { ModelCategory.valueOf(rawCategory) }.getOrDefault(ModelCategory.CHAT)
        return ModelSpec(
            id = c.getString(1),
            displayName = c.getString(2),
            provider = prov,
            supportsReasoning = mode != com.titaniumai.app.ai.capabilities.ReasoningMode.NONE,
            supportsVision = c.getInt(4) == 1,
            isCustom = true,
            contextWindow = c.getInt(5).takeIf { it > 0 } ?: 128_000,
            reasoningMode = mode,
            category = category
        )
    }

    fun customModelToValues(model: ModelSpec): ContentValues = ContentValues().apply {
        put("provider", model.provider.name)
        put("model_id", model.id)
        put("display_name", model.displayName)
        put("supports_reasoning", if (model.supportsReasoning) 1 else 0)
        put("supports_vision", if (model.supportsVision) 1 else 0)
        put("context_window", model.contextWindow)
        put("reasoning_mode", model.reasoningMode.name)
        put("category", model.category.name)
    }


    private fun encodeStoredAttachments(list: List<StoredAttachment>): String =
        if (list.isEmpty()) "" else runCatching { JsonSafe.json.encodeToString(list) }.getOrDefault("")

    internal fun decodeStoredAttachments(raw: String): List<StoredAttachment> =
        if (raw.isBlank()) emptyList()
        else runCatching { JsonSafe.json.decodeFromString<List<StoredAttachment>>(raw) }.getOrDefault(emptyList())
}
