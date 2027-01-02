package com.titaniumai.app.data

import com.titaniumai.app.ai.capabilities.ReasoningMode

object DefaultCatalog {
    val models: List<ModelSpec> = listOf(
        // OpenRouter — Açık ağırlıklı, çoklu sağlayıcı ve ücretsiz modeller
        ModelSpec("moonshotai/kimi-k3.2-flash", "Kimi K3.2 Flash", ProviderId.OPENROUTER, true, true, badge = "1M", contextWindow = 1_000_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("z-ai/glm-5.4", "GLM 5.4", ProviderId.OPENROUTER, true, true, badge = "F/P", contextWindow = 128_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("qwen/qwen4-max", "Qwen4 Max", ProviderId.OPENROUTER, true, true, badge = "Amiral", contextWindow = 256_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("minimax/minimax-m4", "MiniMax M4", ProviderId.OPENROUTER, true, true, badge = "1M", contextWindow = 1_000_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("meta-llama/llama-4-maverick", "Llama 4 Maverick", ProviderId.OPENROUTER, false, true, badge = "Açık", contextWindow = 1_000_000, reasoningMode = ReasoningMode.NONE),
        ModelSpec("nvidia/nemotron-3.5-super-vl:free", "Nemotron 3.5 Super VL", ProviderId.OPENROUTER, true, true, badge = "Ücretsiz", contextWindow = 128_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("z-ai/glm-5.3:free", "GLM 5.3", ProviderId.OPENROUTER, true, false, badge = "Ücretsiz", contextWindow = 128_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("qwen/qwen3-coder:free", "Qwen3 Coder", ProviderId.OPENROUTER, true, false, badge = "Ücretsiz", contextWindow = 256_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("meta-llama/llama-4-scout:free", "Llama 4 Scout", ProviderId.OPENROUTER, false, true, badge = "Ücretsiz", contextWindow = 512_000, reasoningMode = ReasoningMode.NONE),
        ModelSpec("stepfun/step-3.5-flash:free", "Step 3.5 Flash", ProviderId.OPENROUTER, true, false, badge = "Ücretsiz", contextWindow = 128_000, reasoningMode = ReasoningMode.OPTIONAL),

        // Google Gemini (Direct)
        ModelSpec("gemini-4-neon", "Gemini 4 Neon", ProviderId.GEMINI, true, true, badge = "Amiral", contextWindow = 1_000_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("gemini-4-carbon", "Gemini 4 Carbon", ProviderId.GEMINI, true, true, badge = "Amiral", contextWindow = 1_000_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("gemini-helium", "Gemini Helium", ProviderId.GEMINI, true, true, badge = "1M", contextWindow = 1_000_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("gemini-3.8-flash", "Gemini 3.8 Flash", ProviderId.GEMINI, true, true, badge = "F/P", contextWindow = 1_000_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite", ProviderId.GEMINI, false, true, badge = "Ultra F/P", contextWindow = 1_000_000, reasoningMode = ReasoningMode.NONE),

        // Anthropic (Direct)
        ModelSpec("claude-fable-5-2", "Claude Fable 5.2", ProviderId.ANTHROPIC, true, true, badge = "Derin", contextWindow = 200_000, reasoningMode = ReasoningMode.ADAPTIVE),
        ModelSpec("claude-opus-5-6", "Claude Opus 5.6", ProviderId.ANTHROPIC, true, true, badge = "Amiral", contextWindow = 200_000, reasoningMode = ReasoningMode.ADAPTIVE),
        ModelSpec("claude-sonnet-5-6", "Claude Sonnet 5.6", ProviderId.ANTHROPIC, true, true, badge = "Dengeli", contextWindow = 200_000, reasoningMode = ReasoningMode.ADAPTIVE),
        ModelSpec("claude-haiku-5-5", "Claude Haiku 5.5", ProviderId.ANTHROPIC, true, true, badge = "Hızlı F/P", contextWindow = 200_000, reasoningMode = ReasoningMode.ADAPTIVE),

        // OpenAI (Direct)
        ModelSpec("gpt-6.3-astra", "GPT-6.3 Astra", ProviderId.OPENAI, true, true, badge = "Amiral", contextWindow = 256_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("gpt-6.2-sol", "GPT-6.2 Sol", ProviderId.OPENAI, true, true, badge = "Kod", contextWindow = 256_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("gpt-6.1-terra", "GPT-6.1 Terra", ProviderId.OPENAI, true, true, badge = "F/P", contextWindow = 256_000, reasoningMode = ReasoningMode.OPTIONAL),

        // Kimi / Moonshot AI (Direct)
        ModelSpec("kimi-k3.1-pro", "Kimi K3.1 Pro", ProviderId.KIMI, true, true, badge = "Amiral", contextWindow = 256_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("kimi-k3.2-flash", "Kimi K3.2 Flash", ProviderId.KIMI, true, true, badge = "1M", contextWindow = 1_000_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("kimi-k2.7-code", "Kimi K2.7 Code", ProviderId.KIMI, true, false, badge = "Kod", contextWindow = 256_000, reasoningMode = ReasoningMode.OPTIONAL),

        // DeepSeek (Direct)
        ModelSpec("deepseek-flash", "DeepSeek V4.1 Flash", ProviderId.DEEPSEEK, true, true, badge = "En İyi F/P", contextWindow = 1_000_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("deepseek-v4-pro", "DeepSeek V4 Pro", ProviderId.DEEPSEEK, true, false, badge = "Amiral", contextWindow = 1_000_000, reasoningMode = ReasoningMode.OPTIONAL),

        // xAI (Grok)
        ModelSpec("grok-5-beta", "Grok 5 Beta", ProviderId.XAI, true, true, badge = "Yeni", contextWindow = 512_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("grok-4.7", "Grok 4.7", ProviderId.XAI, true, true, badge = "Amiral", contextWindow = 500_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("grok-4-fast", "Grok 4 Fast", ProviderId.XAI, false, true, badge = "Hızlı", contextWindow = 128_000, reasoningMode = ReasoningMode.NONE),

        // Groq (LPU Ultra Hızlı)
        ModelSpec("openai/gpt-oss-120b", "GPT-OSS 120B (Groq)", ProviderId.GROQ, true, false, badge = "500 tps", contextWindow = 131_072, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("openai/gpt-oss-20b", "GPT-OSS 20B (Groq)", ProviderId.GROQ, true, false, badge = "1000 tps", contextWindow = 131_072, reasoningMode = ReasoningMode.OPTIONAL),

        // Mistral AI
        ModelSpec("mistral-large-latest", "Mistral Large 4", ProviderId.MISTRAL, true, true, badge = "Amiral", contextWindow = 1_000_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("mistral-5-flash", "Mistral 5 Flash", ProviderId.MISTRAL, true, true, badge = "1M", contextWindow = 1_000_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("mistral-small-latest", "Mistral Small 4", ProviderId.MISTRAL, true, true, badge = "Açık", contextWindow = 256_000, reasoningMode = ReasoningMode.OPTIONAL),

        // NVIDIA NIM (Ücretsiz Prototipleme Kredisi)
        ModelSpec("nvidia/llama-3.3-nemotron-super-49b-v1.5", "Nemotron Super 49B", ProviderId.NVIDIA, true, false, badge = "Ücretsiz", contextWindow = 128_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("deepseek-ai/deepseek-r1", "DeepSeek R1 (NIM)", ProviderId.NVIDIA, true, false, badge = "Ücretsiz", contextWindow = 128_000, reasoningMode = ReasoningMode.MANDATORY),
        ModelSpec("qwen/qwen3-235b-a22b", "Qwen3 235B (NIM)", ProviderId.NVIDIA, true, false, badge = "Ücretsiz", contextWindow = 128_000, reasoningMode = ReasoningMode.OPTIONAL),

        // Qwen (Alibaba Cloud) / Z.AI (GLM) / MiniMax
        ModelSpec("qwen3-max", "Qwen3 Max", ProviderId.QWEN, true, true, badge = "Amiral", contextWindow = 256_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("qwen3-coder-plus", "Qwen3 Coder Plus", ProviderId.QWEN, true, false, badge = "Kod", contextWindow = 256_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("glm-5.4", "GLM 5.4 (Z.AI)", ProviderId.ZAI, true, true, badge = "Amiral", contextWindow = 128_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("glm-5.3-flash", "GLM 5.3 Flash", ProviderId.ZAI, true, false, badge = "Ücretsiz", contextWindow = 128_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("minimax-m4", "MiniMax M4", ProviderId.MINIMAX, true, true, badge = "1M", contextWindow = 1_000_000, reasoningMode = ReasoningMode.OPTIONAL),

        // Perplexity / Together / Fireworks / Ollama
        ModelSpec("sonar-pro", "Sonar Pro", ProviderId.PERPLEXITY, false, true, badge = "Web", contextWindow = 200_000, reasoningMode = ReasoningMode.NONE),
        ModelSpec("sonar-reasoning-pro", "Sonar Reasoning Pro", ProviderId.PERPLEXITY, true, true, badge = "Derin Web", contextWindow = 128_000, reasoningMode = ReasoningMode.MANDATORY),
        ModelSpec("meta-llama/Llama-4-Maverick-17B-128E-Instruct-FP8", "Llama 4 Maverick (Together)", ProviderId.TOGETHER, false, true, badge = "Açık", contextWindow = 512_000, reasoningMode = ReasoningMode.NONE),
        ModelSpec("accounts/fireworks/models/deepseek-r1", "DeepSeek R1 (Fireworks)", ProviderId.FIREWORKS, true, false, badge = "Hızlı", contextWindow = 128_000, reasoningMode = ReasoningMode.MANDATORY),
        ModelSpec("qwen3.8:27b", "Qwen 3.8 27B (Yerel)", ProviderId.OLLAMA, true, false, badge = "Yerel", contextWindow = 64_000, reasoningMode = ReasoningMode.OPTIONAL),
        ModelSpec("deepseek-r1:14b", "DeepSeek R1 14B (Yerel)", ProviderId.OLLAMA, true, false, badge = "Yerel", contextWindow = 64_000, reasoningMode = ReasoningMode.MANDATORY),

        // Görsel Üretimi (IMAGE_GEN)
        ModelSpec("black-forest-labs/FLUX.1-schnell", "FLUX.1 Schnell (HF)", ProviderId.HUGGINGFACE, false, false, badge = "Ücretsiz", contextWindow = 4_096, reasoningMode = ReasoningMode.NONE, category = ModelCategory.IMAGE_GEN),
        ModelSpec("black-forest-labs/FLUX.1-dev", "FLUX.1 Dev (HF)", ProviderId.HUGGINGFACE, false, false, badge = "Kalite", contextWindow = 4_096, reasoningMode = ReasoningMode.NONE, category = ModelCategory.IMAGE_GEN),
        ModelSpec("stabilityai/stable-diffusion-xl-base-1.0", "SDXL Base 1.0 (HF)", ProviderId.HUGGINGFACE, false, false, badge = "Ücretsiz", contextWindow = 4_096, reasoningMode = ReasoningMode.NONE, category = ModelCategory.IMAGE_GEN),
        ModelSpec("@cf/black-forest-labs/flux-1-schnell", "FLUX.1 Schnell (CF)", ProviderId.CLOUDFLARE, false, false, badge = "Ücretsiz", contextWindow = 4_096, reasoningMode = ReasoningMode.NONE, category = ModelCategory.IMAGE_GEN),
        ModelSpec("@cf/stabilityai/stable-diffusion-xl-base-1.0", "SDXL Base 1.0 (CF)", ProviderId.CLOUDFLARE, false, false, badge = "Ücretsiz", contextWindow = 4_096, reasoningMode = ReasoningMode.NONE, category = ModelCategory.IMAGE_GEN),
        ModelSpec("imagen-3.0-generate-002", "Imagen 3", ProviderId.GEMINI, false, false, badge = "Görsel", contextWindow = 4_096, reasoningMode = ReasoningMode.NONE, category = ModelCategory.IMAGE_GEN),
        ModelSpec("imagen-3.0-fast-generate-001", "Imagen 3 Fast", ProviderId.GEMINI, false, false, badge = "Hızlı", contextWindow = 4_096, reasoningMode = ReasoningMode.NONE, category = ModelCategory.IMAGE_GEN),
        ModelSpec("gpt-image-1", "GPT Image 1", ProviderId.OPENAI, false, false, badge = "Görsel", contextWindow = 4_096, reasoningMode = ReasoningMode.NONE, category = ModelCategory.IMAGE_GEN)
    )

    fun defaultModelForProvider(provider: ProviderId): ModelSpec =
        models.firstOrNull { it.provider == provider } ?: models.first()

    fun resolveModel(available: List<ModelSpec>, storedKey: String): ModelSpec {
        val chatFallback = available.firstOrNull { it.category == ModelCategory.CHAT }
            ?: available.firstOrNull()
            ?: models.first()
        if (storedKey.startsWith("COUNCIL:")) return chatFallback
        val exact = available.firstOrNull { it.uniqueKey == storedKey }
        if (exact != null) return exact
        val legacy = available.firstOrNull { it.id == storedKey }
        return legacy ?: chatFallback
    }

    fun resolveDefaultImageModel(available: List<ModelSpec>, storedKey: String): ModelSpec? {
        val imageModels = available.filter { it.category == ModelCategory.IMAGE_GEN }
        if (imageModels.isEmpty()) return null
        return imageModels.firstOrNull { it.uniqueKey == storedKey || it.id == storedKey }
            ?: imageModels.first()
    }
}
