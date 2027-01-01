package com.titaniumai.app.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.titaniumai.app.R
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.ui.LocalTitaniumPalette

enum class BrandKey {
    GEMINI,
    ANTHROPIC,
    OPENAI,
    DEEPSEEK,
    XAI,
    MISTRAL,
    KIMI,
    QWEN,
    GLM,
    NVIDIA,
    MINIMAX,
    META,
    GROQ,
    PERPLEXITY,
    TOGETHER,
    FIREWORKS,
    OLLAMA,
    OPENROUTER,
    GITHUB,
    BRAVE,
    CONTEXT7,
    DEEPWIKI,
    FIRECRAWL,
    CLOUDFLARE,
    SENTRY,
    NOTION,
    LINEAR,
    SUPABASE,
    TAVILY,
    EXA,
    CANVA,
    STRIPE,
    GENERIC
}

fun resolveModelBrand(model: ModelSpec): BrandKey {
    val id = model.id.lowercase()
    return when {
        id.contains("gemini") || id.startsWith("google/") -> BrandKey.GEMINI
        id.contains("claude") || id.startsWith("anthropic/") -> BrandKey.ANTHROPIC
        id.contains("gpt") || id.startsWith("openai/") || id.startsWith("o3") || id.startsWith("o4") -> BrandKey.OPENAI
        id.contains("deepseek") -> BrandKey.DEEPSEEK
        id.contains("grok") || id.startsWith("x-ai/") -> BrandKey.XAI
        id.contains("mistral") || id.contains("ministral") || id.contains("devstral") -> BrandKey.MISTRAL
        id.contains("kimi") || id.contains("moonshot") -> BrandKey.KIMI
        id.contains("qwen") -> BrandKey.QWEN
        id.contains("glm") || id.startsWith("z-ai/") -> BrandKey.GLM
        id.contains("nemotron") || id.contains("nvidia") -> BrandKey.NVIDIA
        id.contains("minimax") -> BrandKey.MINIMAX
        id.contains("llama") || id.startsWith("meta-llama/") -> BrandKey.META
        else -> resolveProviderBrand(model.provider)
    }
}

fun resolveProviderBrand(provider: ProviderId): BrandKey = when (provider) {
    ProviderId.OPENROUTER -> BrandKey.OPENROUTER
    ProviderId.GEMINI -> BrandKey.GEMINI
    ProviderId.ANTHROPIC -> BrandKey.ANTHROPIC
    ProviderId.OPENAI -> BrandKey.OPENAI
    ProviderId.DEEPSEEK -> BrandKey.DEEPSEEK
    ProviderId.XAI -> BrandKey.XAI
    ProviderId.GROQ -> BrandKey.GROQ
    ProviderId.MISTRAL -> BrandKey.MISTRAL
    ProviderId.PERPLEXITY -> BrandKey.PERPLEXITY
    ProviderId.TOGETHER -> BrandKey.TOGETHER
    ProviderId.FIREWORKS -> BrandKey.FIREWORKS
    ProviderId.OLLAMA -> BrandKey.OLLAMA
    ProviderId.CUSTOM -> BrandKey.GENERIC
}

fun resolveMcpBrand(name: String, endpointUrl: String): BrandKey {
    val s = "$name $endpointUrl".lowercase()
    return when {
        s.contains("github") -> BrandKey.GITHUB
        s.contains("context7") -> BrandKey.CONTEXT7
        s.contains("deepwiki") -> BrandKey.DEEPWIKI
        s.contains("firecrawl") -> BrandKey.FIRECRAWL
        s.contains("cloudflare") -> BrandKey.CLOUDFLARE
        s.contains("sentry") -> BrandKey.SENTRY
        s.contains("notion") -> BrandKey.NOTION
        s.contains("linear") -> BrandKey.LINEAR
        s.contains("supabase") -> BrandKey.SUPABASE
        s.contains("tavily") -> BrandKey.TAVILY
        s.contains("brave") -> BrandKey.BRAVE
        s.contains("exa") -> BrandKey.EXA
        s.contains("canva") -> BrandKey.CANVA
        s.contains("stripe") -> BrandKey.STRIPE
        else -> BrandKey.GENERIC
    }
}

@DrawableRes
private fun BrandKey.drawableRes(): Int = when (this) {
    BrandKey.GEMINI -> R.drawable.ic_brand_gemini
    BrandKey.ANTHROPIC -> R.drawable.ic_brand_anthropic
    BrandKey.OPENAI -> R.drawable.ic_brand_openai
    BrandKey.DEEPSEEK -> R.drawable.ic_brand_deepseek
    BrandKey.XAI -> R.drawable.ic_brand_xai
    BrandKey.MISTRAL -> R.drawable.ic_brand_mistral
    BrandKey.KIMI -> R.drawable.ic_brand_kimi
    BrandKey.QWEN -> R.drawable.ic_brand_qwen
    BrandKey.GLM -> R.drawable.ic_brand_glm
    BrandKey.NVIDIA -> R.drawable.ic_brand_nvidia
    BrandKey.MINIMAX -> R.drawable.ic_brand_minimax
    BrandKey.META -> R.drawable.ic_brand_meta
    BrandKey.GROQ -> R.drawable.ic_brand_groq
    BrandKey.PERPLEXITY -> R.drawable.ic_brand_perplexity
    BrandKey.TOGETHER -> R.drawable.ic_brand_together
    BrandKey.FIREWORKS -> R.drawable.ic_brand_fireworks
    BrandKey.OLLAMA -> R.drawable.ic_brand_ollama
    BrandKey.OPENROUTER -> R.drawable.ic_brand_openrouter
    BrandKey.GITHUB -> R.drawable.ic_brand_github
    BrandKey.BRAVE -> R.drawable.ic_brand_brave
    BrandKey.CONTEXT7 -> R.drawable.ic_brand_context7
    BrandKey.DEEPWIKI -> R.drawable.ic_brand_deepwiki
    BrandKey.FIRECRAWL -> R.drawable.ic_brand_firecrawl
    BrandKey.CLOUDFLARE -> R.drawable.ic_brand_cloudflare
    BrandKey.SENTRY -> R.drawable.ic_brand_sentry
    BrandKey.NOTION -> R.drawable.ic_brand_notion
    BrandKey.LINEAR -> R.drawable.ic_brand_linear
    BrandKey.SUPABASE -> R.drawable.ic_brand_supabase
    BrandKey.TAVILY -> R.drawable.ic_brand_tavily
    BrandKey.EXA -> R.drawable.ic_brand_exa
    BrandKey.CANVA -> R.drawable.ic_brand_canva
    BrandKey.STRIPE -> R.drawable.ic_brand_stripe
    BrandKey.GENERIC -> R.drawable.ic_brand_generic
}

@Composable
fun BrandIcon(
    brand: BrandKey,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    tint: Color = LocalTitaniumPalette.current.onBackground
) {
    Icon(
        painter = painterResource(id = brand.drawableRes()),
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(size)
    )
}
