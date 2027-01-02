package com.titaniumai.app.data

import com.titaniumai.app.ai.AiError
import com.titaniumai.app.ai.ImageGenProtocol
import com.titaniumai.app.ai.trace.TraceStep
import com.titaniumai.app.ai.trace.TraceStepStatus
import com.titaniumai.app.ai.trace.TraceStepType
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

internal object DirectImageTurnExecutor {

    suspend fun execute(
        db: ChatStore,
        vault: SecretStore,
        saveGeneratedImage: ((String, String, ByteArray) -> StoredAttachment?)?,
        ioDispatcher: CoroutineDispatcher,
        request: TurnExecutionRequest,
        model: ModelSpec,
        prompt: String,
        initial: ChatMessage,
        commitBeforePersist: suspend () -> Unit
    ) {
        val runningStep = TraceStep(
            id = "direct_img",
            type = TraceStepType.IMAGE_GEN,
            title = "Görsel üretimi",
            summary = "${model.displayName} görsel üretiyor...",
            status = TraceStepStatus.RUNNING
        )
        var snap = initial.copy(
            activePhase = ProcessPhase.SEARCHING,
            traceSteps = listOf(runningStep)
        )
        request.onUpdate(snap)
        val result = ImageGenProtocol.generateWithPool(
            vault = vault,
            model = model,
            prompt = prompt,
            onFailoverNotice = { msg -> request.onNotice(msg, NoticeTone.WARNING, NoticeScope.TURN) }
        )
        val ext = when {
            result.mimeType.contains("jpeg") -> "jpg"
            result.mimeType.contains("webp") -> "webp"
            else -> "png"
        }
        val stored = withContext(ioDispatcher) {
            saveGeneratedImage?.invoke(
                "titanium_img_${System.currentTimeMillis()}.$ext",
                result.mimeType,
                result.bytes
            )
        } ?: throw AiError.ApiRequestError(500, "Üretilen görsel cihaza kaydedilemedi.")
        val doneStep = runningStep.copy(
            summary = "Görsel üretildi · ${model.displayName}",
            status = TraceStepStatus.COMPLETED
        )
        snap = snap.copy(
            content = "Görsel üretildi (${model.displayName}).",
            attachments = listOf(stored),
            attachmentNames = listOf(stored.name),
            traceSteps = listOf(doneStep),
            activePhase = ProcessPhase.IDLE
        )
        commitBeforePersist()
        request.onUpdate(snap)
        withContext(ioDispatcher) { db.upsertMessage(snap) }
    }
}
