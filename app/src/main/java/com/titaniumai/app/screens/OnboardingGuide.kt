package com.titaniumai.app.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.LocalTitaniumFeedback
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.ui.LocalTitaniumPalette

internal data class ProviderGuide(
    val description: String,
    val keyUrl: String,
    val linkLabel: String
)

internal object OnboardingGuide {
    const val GITHUB_PAT_URL = "https://github.com/settings/tokens"
    const val TAVILY_KEY_URL = "https://app.tavily.com/home"
    const val BRAVE_KEY_URL = "https://brave.com/search/api/"

    fun forProvider(provider: ProviderId): ProviderGuide? = when (provider) {
        ProviderId.OPENROUTER -> ProviderGuide(
            description = "Tek anahtarla yüzlerce modele erişim sağlar; ücretsiz (:free) modeller de mevcuttur.",
            keyUrl = "https://openrouter.ai/keys",
            linkLabel = "OpenRouter Anahtar Al"
        )
        ProviderId.GEMINI -> ProviderGuide(
            description = "Google AI Studio üzerinden ücretsiz kullanım katmanıyla API anahtarı alabilirsiniz.",
            keyUrl = "https://aistudio.google.com/apikey",
            linkLabel = "Gemini Anahtar Al"
        )
        ProviderId.ANTHROPIC -> ProviderGuide(
            description = "Claude modellerine doğrudan erişmek için Anthropic Console üzerinden anahtar oluşturun.",
            keyUrl = "https://console.anthropic.com/settings/keys",
            linkLabel = "Anthropic Anahtar Al"
        )
        ProviderId.OPENAI -> ProviderGuide(
            description = "GPT modellerine doğrudan erişmek için OpenAI Platform anahtarınızı girin.",
            keyUrl = "https://platform.openai.com/api-keys",
            linkLabel = "OpenAI Anahtar Al"
        )
        ProviderId.KIMI -> ProviderGuide(
            description = "Moonshot AI platformundan Kimi K3.1 Pro, K3.2 Flash (1M) ve K2.7 Code için anahtar alın.",
            keyUrl = "https://platform.moonshot.ai/console/api-keys",
            linkLabel = "Kimi Anahtar Al"
        )
        ProviderId.DEEPSEEK -> ProviderGuide(
            description = "DeepSeek V4.1 Flash ve V4 Pro (1M bağlam) modellerine düşük maliyetle doğrudan erişin.",
            keyUrl = "https://platform.deepseek.com/api_keys",
            linkLabel = "DeepSeek Anahtar Al"
        )
        ProviderId.XAI -> ProviderGuide(
            description = "Grok 5 Beta ve Grok 4.7 modellerini doğrudan xAI Console anahtarıyla kullanın.",
            keyUrl = "https://console.x.ai/",
            linkLabel = "xAI Anahtar Al"
        )
        ProviderId.GROQ -> ProviderGuide(
            description = "Kredi kartı gerektirmeyen ücretsiz katmanla saniyede 500–1000 token hızında açık modeller çalıştırın.",
            keyUrl = "https://console.groq.com/keys",
            linkLabel = "Groq Anahtar Al"
        )
        ProviderId.MISTRAL -> ProviderGuide(
            description = "Mistral Large 4, 5 Flash ve Small 4 modellerine La Plateforme üzerinden erişin.",
            keyUrl = "https://console.mistral.ai/api-keys",
            linkLabel = "Mistral Anahtar Al"
        )
        ProviderId.NVIDIA -> ProviderGuide(
            description = "NVIDIA NIM ücretsiz prototipleme kredisiyle Nemotron, DeepSeek R1 ve Qwen3 çalıştırın.",
            keyUrl = "https://build.nvidia.com/settings/api-keys",
            linkLabel = "NVIDIA NIM Anahtar Al"
        )
        ProviderId.QWEN -> ProviderGuide(
            description = "Alibaba Model Studio üzerinden Qwen3 Max ve Qwen3 Coder Plus modellerine bağlanın.",
            keyUrl = "https://modelstudio.console.alibabacloud.com/",
            linkLabel = "Qwen Anahtar Al"
        )
        ProviderId.ZAI -> ProviderGuide(
            description = "Z.AI platformundan GLM 5.4 ve ücretsiz GLM 5.3 Flash modellerine doğrudan erişin.",
            keyUrl = "https://z.ai/manage-apikey/apikey-list",
            linkLabel = "Z.AI Anahtar Al"
        )
        ProviderId.MINIMAX -> ProviderGuide(
            description = "MiniMax M4 (1M bağlam) modelini doğrudan MiniMax API anahtarıyla kullanın.",
            keyUrl = "https://platform.minimax.io/",
            linkLabel = "MiniMax Anahtar Al"
        )
        ProviderId.PERPLEXITY -> ProviderGuide(
            description = "Web araması dahili Sonar Pro ve Sonar Reasoning Pro modellerini kullanın.",
            keyUrl = "https://www.perplexity.ai/settings/api",
            linkLabel = "Perplexity Anahtar Al"
        )
        ProviderId.HUGGINGFACE -> ProviderGuide(
            description = "FLUX.1-schnell, FLUX.1-dev ve SDXL dahil açık kaynaklı görsel üretim modellerini çalıştırın.",
            keyUrl = "https://huggingface.co/settings/tokens",
            linkLabel = "Hugging Face Token Al"
        )
        ProviderId.CLOUDFLARE -> ProviderGuide(
            description = "Cloudflare Workers AI günlük ücretsiz görsel üretim kotasıyla FLUX ve SDXL kullanın.",
            keyUrl = "https://dash.cloudflare.com/profile/api-tokens",
            linkLabel = "Cloudflare API Token Al"
        )
        ProviderId.OLLAMA -> ProviderGuide(
            description = "Yerel kurulum için mDNS adresi (http://bilgisayar.local:11434/v1) veya HTTPS reverse proxy kullanın.",
            keyUrl = "https://ollama.com/download",
            linkLabel = "Ollama İndir"
        )
        else -> null
    }
}

@Composable
internal fun KeyLinkRow(
    label: String,
    url: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalTitaniumPalette.current
    val uriHandler = LocalUriHandler.current
    val feedback = LocalTitaniumFeedback.current

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .semantics { role = Role.Button }
            .clickable {
                try {
                    uriHandler.openUri(url)
                } catch (_: Throwable) {
                    feedback.showError("Bağlantı açılamadı")
                }
            }
            .padding(horizontal = 4.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                textDecoration = TextDecoration.Underline
            ),
            color = palette.accent
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(14.dp)
        )
    }
}
