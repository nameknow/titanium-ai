package com.titaniumai.app.ai.tools

import com.titaniumai.app.ai.AiError
import com.titaniumai.app.ai.AppTool
import com.titaniumai.app.ai.ImageGenHttpExecutor
import com.titaniumai.app.ai.ImageGenProtocol
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.ToolDefinition
import com.titaniumai.app.ai.ToolExecutionResult
import com.titaniumai.app.ai.trace.TraceStepType
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.SecretStore
import com.titaniumai.app.data.StoredAttachment
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject

/**
 * Chat-brokered `generate_image` tool allowing any chat LLM to craft an optimized
 * visual prompt and invoke the user's configured default IMAGE_GEN model.
 */
class ImageGenTool(
    private val vault: SecretStore,
    private val imageModel: ModelSpec,
    private val saveImageBytes: (name: String, mimeType: String, bytes: ByteArray) -> StoredAttachment?,
    private val onFailoverNotice: (String) -> Unit = {},
    private val httpExecutor: ImageGenHttpExecutor? = null
) : AppTool {

    override val isReadOnly: Boolean = false
    override val traceType: TraceStepType = TraceStepType.IMAGE_GEN

    override val definition: ToolDefinition = ToolDefinition(
        name = TOOL_NAME,
        description = "Kullanıcı görsel, illüstrasyon, logo veya konsept tasarım istediğinde '${imageModel.displayName}' görsel modelini çağırarak yüksek kaliteli görsel üretir. 'prompt' alanını her zaman ayrıntılı İngilizce görsel tarifine çevir.",
        inputSchemaJson = """{"type":"object","properties":{"prompt":{"type":"string","description":"Üretilecek görselin ayrıntılı İngilizce tarifi (özne, stil, ışık, kompozisyon)"},"aspect_ratio":{"type":"string","enum":["1:1","16:9","9:16","4:3","3:4"],"description":"İsteğe bağlı en-boy oranı (varsayılan 1:1)"}},"required":["prompt"]}"""
    )

    override suspend fun execute(args: JsonObject): ToolExecutionResult {
        val prompt = args.str("prompt")?.trim().orEmpty()
        val ratio = args.str("aspect_ratio")?.trim().orEmpty().ifBlank { "1:1" }
        if (prompt.isBlank()) {
            return ToolExecutionResult(
                content = "Hata: 'prompt' parametresi boş olamaz.",
                summary = "Eksik görsel tarifi",
                isError = true,
                traceType = TraceStepType.IMAGE_GEN
            )
        }
        return try {
            val result = if (httpExecutor != null) {
                ImageGenProtocol.generateWithPool(vault, imageModel, prompt, ratio, onFailoverNotice, httpExecutor)
            } else {
                ImageGenProtocol.generateWithPool(vault, imageModel, prompt, ratio, onFailoverNotice)
            }
            val ext = when {
                result.mimeType.contains("jpeg") -> "jpg"
                result.mimeType.contains("webp") -> "webp"
                else -> "png"
            }
            val fileName = "titanium_img_${System.currentTimeMillis()}.$ext"
            val stored = saveImageBytes(fileName, result.mimeType, result.bytes)
                ?: return ToolExecutionResult(
                    content = "Görsel üretildi ancak cihaz depolamasına kaydedilemedi.",
                    summary = "Görsel kaydedilemedi",
                    isError = true,
                    traceType = TraceStepType.IMAGE_GEN
                )
            ToolExecutionResult(
                content = "Görsel başarıyla üretildi (${imageModel.displayName}, oran: $ratio, dosya: ${stored.name}). Görsel kullanıcıya kart olarak gösterildi; yanıtında kısaca ne ürettiğini özetle.",
                summary = "Görsel üretildi · ${imageModel.displayName}",
                isError = false,
                traceType = TraceStepType.IMAGE_GEN,
                generatedAttachments = listOf(stored)
            )
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            val msg = AiError.classifyThrowable(t).userMessage
            ToolExecutionResult(
                content = "Görsel üretilemedi (${imageModel.displayName}): $msg",
                summary = "Görsel üretimi başarısız",
                isError = true,
                traceType = TraceStepType.IMAGE_GEN
            )
        }
    }

    companion object {
        const val TOOL_NAME = "generate_image"
    }
}
