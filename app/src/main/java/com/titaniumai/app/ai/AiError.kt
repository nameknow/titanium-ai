package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

sealed class AiError(
    val userMessage: String,
    val httpCode: Int? = null,
    val isRetryable: Boolean = false,
    cause: Throwable? = null
) : Exception(userMessage, cause) {

    class AuthError(
        httpCode: Int,
        val providerName: String,
        val rawDetail: String = ""
    ) : AiError(
        userMessage = "$providerName yetkilendirmesi reddedildi (HTTP $httpCode). Sol menüdeki API sayfasından anahtarınızı kontrol edin.",
        httpCode = httpCode,
        isRetryable = false
    )

    class QuotaExhaustedError(
        val providerName: String,
        val rawDetail: String = ""
    ) : AiError(
        userMessage = "$providerName kredi veya kota limiti doldu (HTTP 402). Yedek anahtar ekleyin veya kredinizi kontrol edin.",
        httpCode = 402,
        isRetryable = false
    )

    class RateLimitError(
        val retryAfterSeconds: Int? = null,
        val rawDetail: String = ""
    ) : AiError(
        userMessage = if (retryAfterSeconds != null) {
            "İstek limiti aşıldı (HTTP 429). Yaklaşık $retryAfterSeconds sn sonra tekrar deneyin."
        } else {
            "İstek hız limiti aşıldı (HTTP 429). Kısa bir süre bekleyip tekrar deneyin."
        },
        httpCode = 429,
        isRetryable = true
    )

    class ModelNotFoundError(
        val modelId: String,
        val rawDetail: String = ""
    ) : AiError(
        userMessage = "Seçili model ($modelId) sağlayıcıda bulunamadı (HTTP 404). Modeller ekranından başka bir model seçin.",
        httpCode = 404,
        isRetryable = false
    )

    class ContextOverflowError(
        val rawDetail: String = ""
    ) : AiError(
        userMessage = "Mesaj geçmişi veya ekler modelin bağlam sınırını aştı. Yeni sohbet başlatın veya ek dosyaları küçültün.",
        httpCode = 400,
        isRetryable = false
    )

    class NetworkError(
        reason: String,
        cause: Throwable? = null
    ) : AiError(
        userMessage = reason,
        httpCode = null,
        isRetryable = false,
        cause = cause
    )

    class ServerError(
        httpCode: Int,
        val rawDetail: String = ""
    ) : AiError(
        userMessage = "Sağlayıcı sunucusu geçici olarak yanıt veremedi (HTTP $httpCode). Biraz sonra tekrar deneyin.",
        httpCode = httpCode,
        isRetryable = true
    )

    class ApiRequestError(
        httpCode: Int,
        val rawDetail: String
    ) : AiError(
        userMessage = rawDetail.ifBlank { "İstek reddedildi (HTTP $httpCode). Ayarları kontrol edin." },
        httpCode = httpCode,
        isRetryable = false
    )

    class ConfigurationError(
        message: String
    ) : AiError(
        userMessage = message,
        httpCode = null,
        isRetryable = false
    )

    companion object {
        private val BACKOFF_MS = longArrayOf(1_500L, 3_500L)

        fun parseRetryAfterSeconds(headerValue: String?): Int? {
            val clean = headerValue?.trim().orEmpty()
            if (clean.isEmpty()) return null
            val direct = clean.toIntOrNull()
            if (direct != null && direct >= 0) return direct.coerceIn(1, 30)
            val floatVal = clean.toDoubleOrNull()
            if (floatVal != null && floatVal >= 0.0) return floatVal.toInt().coerceIn(1, 30)
            return null
        }

        fun extractErrorDetail(rawBody: String): String {
            val obj = JsonSafe.parse(rawBody).asObj() ?: return rawBody.trim().take(240)
            return (obj.obj("error").str("message")
                ?: obj.str("message")
                ?: obj.str("detail")
                ?: rawBody.trim()).take(240)
        }

        fun classifyHttpError(
            statusCode: Int,
            rawBody: String,
            retryAfterHeader: String? = null,
            providerName: String = "Sağlayıcı",
            modelId: String = ""
        ): AiError {
            val detail = extractErrorDetail(rawBody)
            val lower = detail.lowercase()
            return when {
                statusCode == 401 || statusCode == 403 -> AuthError(statusCode, providerName, detail)
                statusCode == 402 -> QuotaExhaustedError(providerName, detail)
                statusCode == 404 -> ModelNotFoundError(modelId.ifBlank { providerName }, detail)
                statusCode == 429 && isQuotaExhaustedHint(lower) -> QuotaExhaustedError(providerName, detail)
                statusCode == 429 -> RateLimitError(parseRetryAfterSeconds(retryAfterHeader), detail)
                statusCode == 413 || (statusCode == 400 && isContextOverflowHint(lower)) ->
                    ContextOverflowError(detail)
                statusCode in 500..599 -> ServerError(statusCode, detail)
                else -> ApiRequestError(statusCode, detail)
            }
        }

        fun classifyThrowable(t: Throwable): AiError {
            if (t is AiError) return t
            if (t is CancellationException) throw t
            val msg = t.message.orEmpty()
            val lower = msg.lowercase()
            return when {
                lower.contains("cleartext") && lower.contains("not permitted") -> NetworkError(
                    "Yerel ağ cleartext HTTP engellendi. Bilgisayarınızın .local (mDNS) adını (ör. http://bilgisayar.local:11434/v1) veya HTTPS kullanın.",
                    t
                )
                t is UnknownHostException -> NetworkError(
                    "Sunucu adresi çözümlenemedi. İnternet bağlantınızı veya Base URL ayarınızı kontrol edin.",
                    t
                )
                t is SocketTimeoutException -> NetworkError(
                    "Sunucu yanıt süresi zaman aşımına uğradı. Ağ bağlantınızı kontrol edip tekrar deneyin.",
                    t
                )
                t is SSLException -> NetworkError(
                    "Güvenli TLS/HTTPS bağlantısı kurulamadı. Sunucu sertifikasını ve adresini kontrol edin.",
                    t
                )
                t is IOException -> NetworkError(
                    "Ağ bağlantısı kesildi: ${msg.ifBlank { "Sunucuya ulaşılamıyor." }}",
                    t
                )
                else -> NetworkError(msg.ifBlank { "Beklenmeyen bir hata oluştu." }, t)
            }
        }

        fun computeRetryDelayMs(error: AiError, attemptIndex: Int): Long {
            if (error is RateLimitError && error.retryAfterSeconds != null) {
                return (error.retryAfterSeconds * 1000L).coerceIn(1_000L, 15_000L)
            }
            return BACKOFF_MS.getOrElse(attemptIndex) { BACKOFF_MS.last() }
        }

        suspend fun <T> withRetry(
            maxRetries: Int = 2,
            canRetry: () -> Boolean = { true },
            delayFn: suspend (Long) -> Unit = { delay(it) },
            block: suspend (attempt: Int) -> T
        ): T {
            var attempt = 0
            while (true) {
                try {
                    return block(attempt)
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    val classified = classifyThrowable(t)
                    val shouldRetry = classified.isRetryable && attempt < maxRetries && canRetry()
                    if (!shouldRetry) throw classified
                    delayFn(computeRetryDelayMs(classified, attempt))
                    attempt++
                }
            }
        }

        private fun isQuotaExhaustedHint(lower: String): Boolean =
            lower.contains("insufficient_quota") ||
                lower.contains("exceeded your current quota") ||
                lower.contains("out of credits") ||
                lower.contains("credit balance")

        private fun isContextOverflowHint(lower: String): Boolean =
            lower.contains("context length") ||
                lower.contains("maximum context") ||
                lower.contains("too many tokens") ||
                lower.contains("token limit") ||
                lower.contains("prompt is too long") ||
                lower.contains("exceeds the maximum")
    }
}
