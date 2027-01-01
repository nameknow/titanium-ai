package com.titaniumai.app

import com.titaniumai.app.ai.ImageGenHttpResponse
import com.titaniumai.app.ai.ImageGenProtocol
import com.titaniumai.app.ai.tools.ImageGenTool
import com.titaniumai.app.ai.trace.TraceStepType
import com.titaniumai.app.data.ApiKeyEntry
import com.titaniumai.app.data.KeyRotationPool
import com.titaniumai.app.data.ModelCategory
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.data.SecretStore
import com.titaniumai.app.data.StoredAttachment
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64

class ImageGenProtocolAndBrokerTest {

    private class ImageTestSecrets(
        private val pools: Map<ProviderId, List<ApiKeyEntry>>,
        private val cfAccountId: String = "acc123456"
    ) : SecretStore {
        override fun getApiKey(provider: ProviderId): String = pools[provider]?.firstOrNull()?.apiKey.orEmpty()
        override fun getApiKeyPool(provider: ProviderId): List<ApiKeyEntry> = pools[provider].orEmpty()
        override fun getCloudflareAccountId(): String = cfAccountId
        override fun getBaseUrl(provider: ProviderId): String = provider.defaultBaseUrl
        override fun getGitHubToken(): String = ""
        override fun getMcpToken(serverId: String): String = ""
        override fun hasMcpToken(serverId: String): Boolean = false
        override fun saveMcpToken(serverId: String, token: String) = Unit
        override fun deleteMcpToken(serverId: String) = Unit
    }

    @Before
    fun resetPool() {
        KeyRotationPool.clearAll()
    }

    @Test
    fun geminiImagenUsesHeaderAuthNeverQueryParam() = runTest {
        val model = ModelSpec(
            id = "imagen-3.0-generate-002",
            displayName = "Imagen 3",
            provider = ProviderId.GEMINI,
            category = ModelCategory.IMAGE_GEN
        )
        val secrets = ImageTestSecrets(
            mapOf(ProviderId.GEMINI to listOf(ApiKeyEntry("g1", "G1", "gem-secret-key")))
        )
        val sampleBytes = byteArrayOf(1, 2, 3, 4)
        val b64 = Base64.getEncoder().encodeToString(sampleBytes)
        var capturedUrl = ""
        var capturedHeaders: Map<String, String> = emptyMap()

        val result = ImageGenProtocol.generateWithPool(
            vault = secrets,
            model = model,
            prompt = "A warm terracotta library",
            aspectRatio = "16:9",
            httpExecutor = { url, headers, _ ->
                capturedUrl = url
                capturedHeaders = headers
                ImageGenHttpResponse(
                    statusCode = 200,
                    contentType = "application/json",
                    bytes = """{"predictions":[{"bytesBase64Encoded":"$b64","mimeType":"image/png"}]}""".toByteArray()
                )
            }
        )

        assertFalse(capturedUrl.contains("?key="))
        assertFalse(capturedUrl.contains("&key="))
        assertEquals("gem-secret-key", capturedHeaders["x-goog-api-key"])
        assertArrayEquals(sampleBytes, result.bytes)
        assertEquals("image/png", result.mimeType)
    }

    @Test
    fun huggingFacePoolFailsOverOn429ToSecondKeyAndReturnsBinaryPng() = runTest {
        val model = ModelSpec(
            id = "black-forest-labs/FLUX.1-schnell",
            displayName = "FLUX.1 Schnell",
            provider = ProviderId.HUGGINGFACE,
            category = ModelCategory.IMAGE_GEN
        )
        val secrets = ImageTestSecrets(
            mapOf(
                ProviderId.HUGGINGFACE to listOf(
                    ApiKeyEntry("hf1", "HF #1", "hf_first"),
                    ApiKeyEntry("hf2", "HF #2", "hf_second")
                )
            )
        )
        val pngStub = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        val attemptedAuth = mutableListOf<String>()
        val notices = mutableListOf<String>()

        val result = ImageGenProtocol.generateWithPool(
            vault = secrets,
            model = model,
            prompt = "Minimal mountain cabin",
            onFailoverNotice = { notices.add(it) },
            httpExecutor = { _, headers, _ ->
                val auth = headers["Authorization"].orEmpty()
                attemptedAuth.add(auth)
                if (auth.endsWith("hf_first")) {
                    ImageGenHttpResponse(429, "application/json", """{"error":"rate limit"}""".toByteArray())
                } else {
                    ImageGenHttpResponse(200, "image/png", pngStub)
                }
            }
        )

        assertEquals(2, attemptedAuth.size)
        assertTrue(notices.isNotEmpty())
        assertArrayEquals(pngStub, result.bytes)
    }

    @Test
    fun cloudflareAndOpenAiGptImageFormatRequestsCorrectly() = runTest {
        val cfModel = ModelSpec(
            id = "@cf/black-forest-labs/flux-1-schnell",
            displayName = "CF FLUX",
            provider = ProviderId.CLOUDFLARE,
            category = ModelCategory.IMAGE_GEN
        )
        val oaModel = ModelSpec(
            id = "gpt-image-1",
            displayName = "GPT Image 1",
            provider = ProviderId.OPENAI,
            category = ModelCategory.IMAGE_GEN
        )
        val secrets = ImageTestSecrets(
            mapOf(
                ProviderId.CLOUDFLARE to listOf(ApiKeyEntry("c1", "CF", "cf-token")),
                ProviderId.OPENAI to listOf(ApiKeyEntry("o1", "OA", "oa-token"))
            ),
            cfAccountId = "acc-xyz"
        )
        val raw = byteArrayOf(7, 8, 9)
        val b64 = Base64.getEncoder().encodeToString(raw)

        var cfUrl = ""
        val cfRes = ImageGenProtocol.generateWithPool(secrets, cfModel, "sunset") { url, _, _ ->
            cfUrl = url
            ImageGenHttpResponse(200, "application/json", """{"result":{"image":"$b64"}}""".toByteArray())
        }
        assertTrue(cfUrl.contains("/accounts/acc-xyz/ai/run/@cf/black-forest-labs/flux-1-schnell"))
        assertArrayEquals(raw, cfRes.bytes)

        var oaBody = ""
        val oaRes = ImageGenProtocol.generateWithPool(secrets, oaModel, "sunset") { _, _, body ->
            oaBody = body
            ImageGenHttpResponse(200, "application/json", """{"data":[{"b64_json":"$b64"}]}""".toByteArray())
        }
        assertFalse(oaBody.contains("response_format"))
        assertArrayEquals(raw, oaRes.bytes)
    }

    @Test
    fun imageGenToolBrokersPromptAndReturnsStoredAttachmentAndTrace() = runTest {
        val model = ModelSpec(
            id = "black-forest-labs/FLUX.1-schnell",
            displayName = "FLUX.1 Schnell",
            provider = ProviderId.HUGGINGFACE,
            category = ModelCategory.IMAGE_GEN
        )
        val secrets = ImageTestSecrets(
            mapOf(ProviderId.HUGGINGFACE to listOf(ApiKeyEntry("hf1", "HF", "hf_ok")))
        )
        val tool = ImageGenTool(
            vault = secrets,
            imageModel = model,
            saveImageBytes = { name, mime, _ -> StoredAttachment(name, mime, "/tmp/$name") },
            httpExecutor = { _, _, _ -> ImageGenHttpResponse(200, "image/png", byteArrayOf(1, 2, 3)) }
        )
        val args = buildJsonObject {
            put("prompt", "Editorial watercolor coffee cup")
            put("aspect_ratio", "1:1")
        }
        val res = tool.execute(args)
        assertEquals(1, res.generatedAttachments.size)
        assertEquals(TraceStepType.IMAGE_GEN, res.traceType)
        assertTrue(res.content.contains("başarıyla üretildi") || res.content.contains("üretildi"))
    }

    @Test
    fun huggingFaceCustomKeyWithoutCustomUrlUsesInferenceEndpoint() {
        val model = ModelSpec(
            id = "black-forest-labs/FLUX.1-schnell",
            displayName = "FLUX.1 Schnell",
            provider = ProviderId.HUGGINGFACE,
            category = ModelCategory.IMAGE_GEN
        )
        val endpoint = com.titaniumai.app.data.ResolvedEndpoint(
            apiKey = "hf_custom",
            baseUrl = ProviderId.HUGGINGFACE.defaultBaseUrl,
            format = com.titaniumai.app.data.ApiFormat.OPENAI_COMPAT,
            isModelOverride = true
        )
        val (url, _, _) = ImageGenProtocol.buildRequest(model, "cabin", "1:1", endpoint, "")
        assertEquals("https://router.huggingface.co/hf-inference/models/black-forest-labs/FLUX.1-schnell", url)
    }

    @Test
    fun base64DecoderHandlesUrlSafeAndNewlinesAndBoundedReaderRejectsOversized() {
        val raw = byteArrayOf(0x89.toByte(), 0xFB.toByte(), 0xFF.toByte(), 0xFE.toByte(), 0x50)
        val urlSafe = Base64.getUrlEncoder().withoutPadding().encodeToString(raw)
        val withNewline = urlSafe.chunked(3).joinToString("\n")
        assertArrayEquals(raw, ImageGenProtocol.decodeBase64(withNewline))

        var threw = false
        try {
            ImageGenProtocol.readBoundedBytes(java.io.ByteArrayInputStream(ByteArray(32)), maxBytes = 16)
        } catch (e: com.titaniumai.app.ai.AiError.ApiRequestError) {
            threw = e.httpCode == 413
        }
        assertTrue(threw)
    }
}
