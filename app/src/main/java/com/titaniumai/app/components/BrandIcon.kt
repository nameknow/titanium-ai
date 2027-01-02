package com.titaniumai.app.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.ui.LocalTitaniumPalette

enum class BrandKey {
    OPENAI, ANTHROPIC, GEMINI, DEEPSEEK, XAI, MISTRAL, GROQ,
    OPENROUTER, PERPLEXITY, FIREWORKS, TOGETHER, OLLAMA, KIMI, GLM, QWEN,
    MINIMAX, NVIDIA, META, GITHUB, CONTEXT7, DEEPWIKI, FIRECRAWL,
    TAVILY, BRAVE, EXA, SUPABASE, CLOUDFLARE, SENTRY, NOTION,
    LINEAR, STRIPE, HUGGINGFACE, CANVA, GENERIC
}

fun resolveProviderBrand(provider: ProviderId): BrandKey = when (provider) {
    ProviderId.OPENROUTER -> BrandKey.OPENROUTER
    ProviderId.GEMINI -> BrandKey.GEMINI
    ProviderId.ANTHROPIC -> BrandKey.ANTHROPIC
    ProviderId.OPENAI -> BrandKey.OPENAI
    ProviderId.KIMI -> BrandKey.KIMI
    ProviderId.DEEPSEEK -> BrandKey.DEEPSEEK
    ProviderId.XAI -> BrandKey.XAI
    ProviderId.GROQ -> BrandKey.GROQ
    ProviderId.MISTRAL -> BrandKey.MISTRAL
    ProviderId.NVIDIA -> BrandKey.NVIDIA
    ProviderId.QWEN -> BrandKey.QWEN
    ProviderId.ZAI -> BrandKey.GLM
    ProviderId.MINIMAX -> BrandKey.MINIMAX
    ProviderId.PERPLEXITY -> BrandKey.PERPLEXITY
    ProviderId.FIREWORKS -> BrandKey.FIREWORKS
    ProviderId.TOGETHER -> BrandKey.TOGETHER
    ProviderId.HUGGINGFACE -> BrandKey.HUGGINGFACE
    ProviderId.CLOUDFLARE -> BrandKey.CLOUDFLARE
    ProviderId.OLLAMA -> BrandKey.OLLAMA
    ProviderId.CUSTOM -> BrandKey.GENERIC
}

fun resolveModelBrand(model: ModelSpec): BrandKey {
    val hay = "${model.id} ${model.displayName}".lowercase()
    return when {
        "claude" in hay || "anthropic" in hay -> BrandKey.ANTHROPIC
        "gemini" in hay || "imagen" in hay || "google/" in hay -> BrandKey.GEMINI
        "gpt" in hay || "openai" in hay || hay.startsWith("o1") || hay.startsWith("o3") -> BrandKey.OPENAI
        "deepseek" in hay -> BrandKey.DEEPSEEK
        "grok" in hay || "x-ai" in hay -> BrandKey.XAI
        "mistral" in hay || "mixtral" in hay -> BrandKey.MISTRAL
        "kimi" in hay || "moonshot" in hay -> BrandKey.KIMI
        "glm" in hay || "z-ai" in hay || "zhipu" in hay -> BrandKey.GLM
        "qwen" in hay -> BrandKey.QWEN
        "minimax" in hay -> BrandKey.MINIMAX
        "nemotron" in hay || "nvidia" in hay -> BrandKey.NVIDIA
        "llama" in hay || "meta-llama" in hay -> BrandKey.META
        else -> resolveProviderBrand(model.provider)
    }
}

fun resolveMcpBrand(name: String, url: String = ""): BrandKey {
    val hay = "$name $url".lowercase()
    return when {
        "github" in hay -> BrandKey.GITHUB
        "context7" in hay -> BrandKey.CONTEXT7
        "deepwiki" in hay -> BrandKey.DEEPWIKI
        "firecrawl" in hay -> BrandKey.FIRECRAWL
        "tavily" in hay -> BrandKey.TAVILY
        "brave" in hay -> BrandKey.BRAVE
        "exa" in hay -> BrandKey.EXA
        "supabase" in hay -> BrandKey.SUPABASE
        "cloudflare" in hay -> BrandKey.CLOUDFLARE
        "sentry" in hay -> BrandKey.SENTRY
        "notion" in hay -> BrandKey.NOTION
        "linear" in hay -> BrandKey.LINEAR
        "stripe" in hay -> BrandKey.STRIPE
        "hugging" in hay || "hf.co" in hay -> BrandKey.HUGGINGFACE
        "canva" in hay -> BrandKey.CANVA
        else -> BrandKey.GENERIC
    }
}

@Composable
fun BrandIcon(
    brand: BrandKey,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color? = null
) {
    val palette = LocalTitaniumPalette.current
    val asset = brandAssetOf(brand)
    when (asset.colorMode) {
        BrandColorMode.FULL_COLOR -> Image(
            painter = painterResource(id = asset.resId),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = modifier.size(size)
        )
        BrandColorMode.MONOCHROME_ADAPTIVE -> Icon(
            painter = painterResource(id = asset.resId),
            contentDescription = null,
            tint = tint ?: palette.onBackground,
            modifier = modifier.size(size)
        )
    }
}
