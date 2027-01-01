package com.titaniumai.app.components

import androidx.annotation.DrawableRes
import com.titaniumai.app.R

enum class BrandColorMode {
    FULL_COLOR,
    MONOCHROME_ADAPTIVE
}

data class BrandAsset(
    @DrawableRes val resId: Int,
    val colorMode: BrandColorMode
)

internal fun brandAssetOf(brand: BrandKey): BrandAsset = when (brand) {
    BrandKey.OPENAI -> BrandAsset(R.drawable.ic_brand_openai, BrandColorMode.MONOCHROME_ADAPTIVE)
    BrandKey.ANTHROPIC -> BrandAsset(R.drawable.ic_brand_anthropic, BrandColorMode.FULL_COLOR)
    BrandKey.GEMINI -> BrandAsset(R.drawable.ic_brand_gemini, BrandColorMode.FULL_COLOR)
    BrandKey.DEEPSEEK -> BrandAsset(R.drawable.ic_brand_deepseek, BrandColorMode.FULL_COLOR)
    BrandKey.XAI -> BrandAsset(R.drawable.ic_brand_xai, BrandColorMode.MONOCHROME_ADAPTIVE)
    BrandKey.MISTRAL -> BrandAsset(R.drawable.ic_brand_mistral, BrandColorMode.FULL_COLOR)
    BrandKey.GROQ -> BrandAsset(R.drawable.ic_brand_groq, BrandColorMode.MONOCHROME_ADAPTIVE)
    BrandKey.OPENROUTER -> BrandAsset(R.drawable.ic_brand_openrouter, BrandColorMode.MONOCHROME_ADAPTIVE)
    BrandKey.PERPLEXITY -> BrandAsset(R.drawable.ic_brand_perplexity, BrandColorMode.FULL_COLOR)
    BrandKey.FIREWORKS -> BrandAsset(R.drawable.ic_brand_fireworks, BrandColorMode.FULL_COLOR)
    BrandKey.TOGETHER -> BrandAsset(R.drawable.ic_brand_together, BrandColorMode.MONOCHROME_ADAPTIVE)
    BrandKey.OLLAMA -> BrandAsset(R.drawable.ic_brand_ollama, BrandColorMode.MONOCHROME_ADAPTIVE)
    BrandKey.KIMI -> BrandAsset(R.drawable.ic_brand_kimi, BrandColorMode.FULL_COLOR)
    BrandKey.GLM -> BrandAsset(R.drawable.ic_brand_glm, BrandColorMode.MONOCHROME_ADAPTIVE)
    BrandKey.QWEN -> BrandAsset(R.drawable.ic_brand_qwen, BrandColorMode.FULL_COLOR)
    BrandKey.MINIMAX -> BrandAsset(R.drawable.ic_brand_minimax, BrandColorMode.FULL_COLOR)
    BrandKey.NVIDIA -> BrandAsset(R.drawable.ic_brand_nvidia, BrandColorMode.FULL_COLOR)
    BrandKey.META -> BrandAsset(R.drawable.ic_brand_meta, BrandColorMode.FULL_COLOR)
    BrandKey.GITHUB -> BrandAsset(R.drawable.ic_brand_github, BrandColorMode.MONOCHROME_ADAPTIVE)
    BrandKey.CONTEXT7 -> BrandAsset(R.drawable.ic_brand_context7, BrandColorMode.FULL_COLOR)
    BrandKey.DEEPWIKI -> BrandAsset(R.drawable.ic_brand_deepwiki, BrandColorMode.FULL_COLOR)
    BrandKey.FIRECRAWL -> BrandAsset(R.drawable.ic_brand_firecrawl, BrandColorMode.FULL_COLOR)
    BrandKey.TAVILY -> BrandAsset(R.drawable.ic_brand_tavily, BrandColorMode.FULL_COLOR)
    BrandKey.BRAVE -> BrandAsset(R.drawable.ic_brand_brave, BrandColorMode.FULL_COLOR)
    BrandKey.EXA -> BrandAsset(R.drawable.ic_brand_exa, BrandColorMode.FULL_COLOR)
    BrandKey.SUPABASE -> BrandAsset(R.drawable.ic_brand_supabase, BrandColorMode.FULL_COLOR)
    BrandKey.CLOUDFLARE -> BrandAsset(R.drawable.ic_brand_cloudflare, BrandColorMode.FULL_COLOR)
    BrandKey.SENTRY -> BrandAsset(R.drawable.ic_brand_sentry, BrandColorMode.FULL_COLOR)
    BrandKey.NOTION -> BrandAsset(R.drawable.ic_brand_notion, BrandColorMode.MONOCHROME_ADAPTIVE)
    BrandKey.LINEAR -> BrandAsset(R.drawable.ic_brand_linear, BrandColorMode.FULL_COLOR)
    BrandKey.STRIPE -> BrandAsset(R.drawable.ic_brand_stripe, BrandColorMode.FULL_COLOR)
    BrandKey.HUGGINGFACE -> BrandAsset(R.drawable.ic_brand_huggingface, BrandColorMode.FULL_COLOR)
    BrandKey.CANVA -> BrandAsset(R.drawable.ic_brand_canva, BrandColorMode.FULL_COLOR)
    BrandKey.GENERIC -> BrandAsset(R.drawable.ic_brand_generic, BrandColorMode.MONOCHROME_ADAPTIVE)
}
