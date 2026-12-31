package com.titaniumai.app.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProviderId
import com.titaniumai.app.ui.LocalTitaniumPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class BrandKey {
    GEMINI, ANTHROPIC, OPENAI, DEEPSEEK, XAI, MISTRAL, KIMI, QWEN, GLM, NVIDIA,
    MINIMAX, GROQ, PERPLEXITY, TOGETHER, FIREWORKS, OLLAMA, OPENROUTER,
    GITHUB, CONTEXT7, DEEPWIKI, FIRECRAWL, CLOUDFLARE, SENTRY, NOTION, LINEAR,
    SUPABASE, TAVILY, EXA, CANVA, STRIPE, GENERIC
}

fun resolveModelBrand(model: ModelSpec): BrandKey {
    val id = model.id.lowercase()
    return when {
        id.startsWith("anthropic/") || id.startsWith("claude") -> BrandKey.ANTHROPIC
        id.startsWith("google/") || id.startsWith("gemini") -> BrandKey.GEMINI
        id.startsWith("openai/") || id.startsWith("gpt") || id.startsWith("o4") -> BrandKey.OPENAI
        id.startsWith("deepseek/") || id.startsWith("deepseek") -> BrandKey.DEEPSEEK
        id.startsWith("x-ai/") || id.startsWith("grok") -> BrandKey.XAI
        id.startsWith("mistral") -> BrandKey.MISTRAL
        id.startsWith("moonshot") || id.contains("kimi") -> BrandKey.KIMI
        id.startsWith("qwen") -> BrandKey.QWEN
        id.startsWith("z-ai/") || id.startsWith("glm") -> BrandKey.GLM
        id.startsWith("nvidia/") || id.contains("nemotron") -> BrandKey.NVIDIA
        id.startsWith("minimax") -> BrandKey.MINIMAX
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

fun resolveMcpBrand(name: String, url: String = ""): BrandKey {
    val s = "$name $url".lowercase()
    return when {
        "github" in s -> BrandKey.GITHUB
        "context7" in s -> BrandKey.CONTEXT7
        "deepwiki" in s -> BrandKey.DEEPWIKI
        "firecrawl" in s -> BrandKey.FIRECRAWL
        "cloudflare" in s -> BrandKey.CLOUDFLARE
        "sentry" in s -> BrandKey.SENTRY
        "notion" in s -> BrandKey.NOTION
        "linear" in s -> BrandKey.LINEAR
        "supabase" in s -> BrandKey.SUPABASE
        "tavily" in s -> BrandKey.TAVILY
        "exa" in s -> BrandKey.EXA
        "canva" in s -> BrandKey.CANVA
        "stripe" in s -> BrandKey.STRIPE
        else -> BrandKey.GENERIC
    }
}

@Composable
fun BrandIcon(
    brand: BrandKey,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp
) {
    val palette = LocalTitaniumPalette.current
    val accent = brandAccent(brand, palette.isDark)
    val boxSize = size + 6.dp

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(boxSize)
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = if (palette.isDark) 0.14f else 0.11f))
    ) {
        Canvas(modifier = Modifier.size(size - 2.dp)) {
            drawBrandGlyph(brand, accent)
        }
    }
}

private fun brandAccent(brand: BrandKey, isDark: Boolean): Color = when (brand) {
    BrandKey.GEMINI -> if (isDark) Color(0xFF8AB4F8) else Color(0xFF1A73E8)
    BrandKey.ANTHROPIC -> Color(0xFFD97757)
    BrandKey.OPENAI -> if (isDark) Color(0xFFECEBE6) else Color(0xFF141413)
    BrandKey.DEEPSEEK -> Color(0xFF4D6BFE)
    BrandKey.XAI -> if (isDark) Color(0xFFFAF8F5) else Color(0xFF141413)
    BrandKey.MISTRAL -> Color(0xFFFA520F)
    BrandKey.KIMI -> if (isDark) Color(0xFFE484E2) else Color(0xFF813861)
    BrandKey.QWEN -> Color(0xFF615CED)
    BrandKey.GLM -> if (isDark) Color(0xFF5B87FF) else Color(0xFF3366FF)
    BrandKey.NVIDIA -> if (isDark) Color(0xFF76B900) else Color(0xFF5A8E00)
    BrandKey.MINIMAX -> Color(0xFFEF5350)
    BrandKey.GROQ -> if (isDark) Color(0xFFF55036) else Color(0xFFD03E28)
    BrandKey.PERPLEXITY -> if (isDark) Color(0xFF1FB8CD) else Color(0xFF20808D)
    BrandKey.TOGETHER -> if (isDark) Color(0xFF60A5FA) else Color(0xFF0F6FFF)
    BrandKey.FIREWORKS -> if (isDark) Color(0xFF8F5CFF) else Color(0xFF6720FF)
    BrandKey.OLLAMA -> if (isDark) Color(0xFFFAF8F5) else Color(0xFF141413)
    BrandKey.OPENROUTER -> if (isDark) Color(0xFF818CF8) else Color(0xFF4F46E5)
    BrandKey.GITHUB -> if (isDark) Color(0xFFFAF8F5) else Color(0xFF181717)
    BrandKey.CONTEXT7 -> if (isDark) Color(0xFF00E9A3) else Color(0xFF007A55)
    BrandKey.DEEPWIKI -> if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
    BrandKey.FIRECRAWL -> if (isDark) Color(0xFFFA5D19) else Color(0xFFD9460A)
    BrandKey.CLOUDFLARE -> if (isDark) Color(0xFFF38020) else Color(0xFFD4660B)
    BrandKey.SENTRY -> if (isDark) Color(0xFF8E84E0) else Color(0xFF362D59)
    BrandKey.NOTION -> if (isDark) Color(0xFFFAF8F5) else Color(0xFF141413)
    BrandKey.LINEAR -> if (isDark) Color(0xFF7A85E8) else Color(0xFF5E6AD2)
    BrandKey.SUPABASE -> if (isDark) Color(0xFF3ECF8E) else Color(0xFF1F9D64)
    BrandKey.TAVILY -> if (isDark) Color(0xFF79DEEB) else Color(0xFF1F1E1E)
    BrandKey.EXA -> if (isDark) Color(0xFF93C5FD) else Color(0xFF1D4ED8)
    BrandKey.CANVA -> if (isDark) Color(0xFF00C4CC) else Color(0xFF7D2AE8)
    BrandKey.STRIPE -> if (isDark) Color(0xFF7A73FF) else Color(0xFF635BFF)
    BrandKey.GENERIC -> if (isDark) Color(0xFFB5B2A8) else Color(0xFF5A5750)
}

private fun DrawScope.drawBrandGlyph(brand: BrandKey, color: Color) {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val cy = h / 2f
    val stroke = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)

    when (brand) {
        BrandKey.GEMINI -> {
            val path = Path().apply {
                moveTo(cx, h * 0.06f); quadraticTo(cx, cy, w * 0.94f, cy); quadraticTo(cx, cy, cx, h * 0.94f)
                quadraticTo(cx, cy, w * 0.06f, cy); quadraticTo(cx, cy, cx, h * 0.06f); close()
            }
            drawPath(path, color)
        }
        BrandKey.ANTHROPIC -> {
            for (i in 0 until 10) {
                val angle = (i * 36.0) * PI / 180.0
                val inner = w * 0.14f
                val outer = if (i % 2 == 0) w * 0.44f else w * 0.34f
                drawLine(
                    color = color,
                    start = Offset(cx + (cos(angle) * inner).toFloat(), cy + (sin(angle) * inner).toFloat()),
                    end = Offset(cx + (cos(angle) * outer).toFloat(), cy + (sin(angle) * outer).toFloat()),
                    strokeWidth = w * 0.10f,
                    cap = StrokeCap.Round
                )
            }
        }
        BrandKey.OPENAI -> {
            val r = w * 0.24f
            for (i in 0 until 6) {
                val a = (i * 60.0) * PI / 180.0
                drawCircle(
                    color = color,
                    radius = r * 0.62f,
                    center = Offset(cx + (cos(a) * r).toFloat(), cy + (sin(a) * r).toFloat()),
                    style = Stroke(width = w * 0.09f)
                )
            }
        }
        BrandKey.DEEPSEEK, BrandKey.MINIMAX -> {
            val path = Path().apply {
                moveTo(w * 0.14f, cy * 1.1f)
                quadraticTo(w * 0.36f, h * 0.18f, cx, cy)
                quadraticTo(w * 0.68f, h * 0.82f, w * 0.88f, h * 0.36f)
            }
            drawPath(path, color, style = stroke)
        }
        BrandKey.XAI -> {
            drawCircle(color, radius = w * 0.34f, center = Offset(cx, cy), style = stroke)
            drawLine(color, Offset(w * 0.2f, h * 0.82f), Offset(w * 0.82f, h * 0.18f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
        }
        BrandKey.MISTRAL -> {
            val s = w * 0.18f
            val coords = listOf(0 to 0, 3 to 0, 0 to 1, 1 to 1, 2 to 1, 3 to 1, 0 to 2, 1 to 2, 2 to 2, 3 to 2, 0 to 3, 3 to 3)
            coords.forEach { (gx, gy) ->
                drawRect(color, Offset(w * 0.14f + gx * s, h * 0.14f + gy * s), Size(s * 0.86f, s * 0.86f))
            }
        }
        BrandKey.KIMI -> {
            drawArc(color, startAngle = 35f, sweepAngle = 260f, useCenter = false, style = stroke)
            drawCircle(color, radius = w * 0.10f, center = Offset(w * 0.72f, h * 0.30f))
        }
        BrandKey.QWEN, BrandKey.PERPLEXITY -> {
            for (i in 0 until 3) {
                val a = (i * 60.0) * PI / 180.0
                val dx = (cos(a) * w * 0.38f).toFloat()
                val dy = (sin(a) * h * 0.38f).toFloat()
                drawLine(color, Offset(cx - dx, cy - dy), Offset(cx + dx, cy + dy), strokeWidth = w * 0.10f, cap = StrokeCap.Round)
            }
            drawCircle(color, radius = w * 0.12f, center = Offset(cx, cy))
        }
        BrandKey.GLM -> {
            val path = Path().apply {
                moveTo(w * 0.2f, h * 0.22f); lineTo(w * 0.8f, h * 0.22f); lineTo(w * 0.2f, h * 0.78f); lineTo(w * 0.8f, h * 0.78f)
            }
            drawPath(path, color, style = stroke)
        }
        BrandKey.NVIDIA -> {
            drawRoundRect(color, Offset(w * 0.14f, h * 0.22f), Size(w * 0.72f, h * 0.56f), CornerRadius(w * 0.25f), style = stroke)
            drawCircle(color, radius = w * 0.13f, center = Offset(cx, cy))
        }
        BrandKey.GROQ -> {
            drawCircle(color, radius = w * 0.30f, center = Offset(cx, cy), style = stroke)
            drawLine(color, Offset(cx + w * 0.16f, cy + h * 0.16f), Offset(w * 0.86f, h * 0.86f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
        }
        BrandKey.OPENROUTER -> {
            drawLine(color, Offset(w * 0.16f, cy), Offset(cx, cy), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
            drawLine(color, Offset(cx, cy), Offset(w * 0.82f, h * 0.24f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
            drawLine(color, Offset(cx, cy), Offset(w * 0.82f, h * 0.76f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
            drawCircle(color, w * 0.09f, Offset(w * 0.82f, h * 0.24f))
            drawCircle(color, w * 0.09f, Offset(w * 0.82f, h * 0.76f))
        }
        BrandKey.TOGETHER -> {
            drawCircle(color, w * 0.24f, Offset(w * 0.38f, cy), style = stroke)
            drawCircle(color, w * 0.24f, Offset(w * 0.62f, cy), style = stroke)
        }
        BrandKey.FIREWORKS -> {
            for (i in 0 until 8) {
                val a = (i * 45.0) * PI / 180.0
                drawLine(
                    color,
                    Offset(cx + (cos(a) * w * 0.16f).toFloat(), cy + (sin(a) * h * 0.16f).toFloat()),
                    Offset(cx + (cos(a) * w * 0.42f).toFloat(), cy + (sin(a) * h * 0.42f).toFloat()),
                    strokeWidth = w * 0.10f,
                    cap = StrokeCap.Round
                )
            }
        }
        BrandKey.OLLAMA -> {
            drawRoundRect(color, Offset(w * 0.24f, h * 0.42f), Size(w * 0.52f, h * 0.44f), CornerRadius(w * 0.2f), style = stroke)
            drawLine(color, Offset(w * 0.34f, h * 0.42f), Offset(w * 0.32f, h * 0.16f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
            drawLine(color, Offset(w * 0.66f, h * 0.42f), Offset(w * 0.68f, h * 0.16f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
        }
        BrandKey.GITHUB -> {
            drawCircle(color, w * 0.10f, Offset(w * 0.30f, h * 0.26f))
            drawCircle(color, w * 0.10f, Offset(w * 0.30f, h * 0.74f))
            drawCircle(color, w * 0.10f, Offset(w * 0.72f, h * 0.36f))
            drawLine(color, Offset(w * 0.30f, h * 0.34f), Offset(w * 0.30f, h * 0.66f), strokeWidth = w * 0.10f)
            drawLine(color, Offset(w * 0.30f, h * 0.62f), Offset(w * 0.70f, h * 0.40f), strokeWidth = w * 0.10f)
        }
        BrandKey.CONTEXT7 -> {
            drawRoundRect(color, Offset(w * 0.14f, h * 0.14f), Size(w * 0.72f, h * 0.72f), CornerRadius(w * 0.16f), style = stroke)
            val p = Path().apply {
                moveTo(w * 0.34f, h * 0.34f); lineTo(w * 0.66f, h * 0.34f); lineTo(w * 0.44f, h * 0.70f)
            }
            drawPath(p, color, style = stroke)
        }
        BrandKey.DEEPWIKI -> {
            drawLine(color, Offset(cx, h * 0.24f), Offset(cx, h * 0.80f), strokeWidth = w * 0.10f, cap = StrokeCap.Round)
            val left = Path().apply { moveTo(cx, h * 0.28f); lineTo(w * 0.16f, h * 0.20f); lineTo(w * 0.16f, h * 0.74f); lineTo(cx, h * 0.80f) }
            val right = Path().apply { moveTo(cx, h * 0.28f); lineTo(w * 0.84f, h * 0.20f); lineTo(w * 0.84f, h * 0.74f); lineTo(cx, h * 0.80f) }
            drawPath(left, color, style = stroke)
            drawPath(right, color, style = stroke)
        }
        BrandKey.FIRECRAWL -> {
            val flame = Path().apply {
                moveTo(cx, h * 0.12f); quadraticTo(w * 0.88f, h * 0.56f, cx, h * 0.88f); quadraticTo(w * 0.12f, h * 0.56f, cx, h * 0.12f); close()
            }
            drawPath(flame, color, style = stroke)
        }
        BrandKey.CLOUDFLARE -> {
            drawArc(color, 180f, 180f, false, Offset(w * 0.24f, h * 0.28f), Size(w * 0.52f, h * 0.52f), style = stroke)
            drawLine(color, Offset(w * 0.16f, h * 0.68f), Offset(w * 0.84f, h * 0.68f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
        }
        BrandKey.SENTRY -> {
            val tri = Path().apply {
                moveTo(cx, h * 0.16f); lineTo(w * 0.84f, h * 0.80f); lineTo(w * 0.16f, h * 0.80f); close()
            }
            drawPath(tri, color, style = stroke)
        }
        BrandKey.NOTION -> {
            drawRoundRect(color, Offset(w * 0.16f, h * 0.16f), Size(w * 0.68f, h * 0.68f), CornerRadius(w * 0.12f), style = stroke)
            val n = Path().apply {
                moveTo(w * 0.34f, h * 0.68f); lineTo(w * 0.34f, h * 0.32f)
                lineTo(w * 0.66f, h * 0.68f); lineTo(w * 0.66f, h * 0.32f)
            }
            drawPath(n, color, style = stroke)
        }
        BrandKey.LINEAR -> {
            drawCircle(color, w * 0.36f, Offset(cx, cy), style = stroke)
            drawLine(color, Offset(w * 0.24f, h * 0.56f), Offset(w * 0.44f, h * 0.76f), strokeWidth = w * 0.10f, cap = StrokeCap.Round)
        }
        BrandKey.SUPABASE -> {
            val bolt = Path().apply {
                moveTo(w * 0.56f, h * 0.12f); lineTo(w * 0.22f, h * 0.56f)
                lineTo(w * 0.50f, h * 0.56f); lineTo(w * 0.44f, h * 0.88f)
                lineTo(w * 0.78f, h * 0.44f); lineTo(w * 0.50f, h * 0.44f); close()
            }
            drawPath(bolt, color)
        }
        BrandKey.TAVILY -> {
            drawLine(color, Offset(w * 0.16f, h * 0.24f), Offset(w * 0.84f, h * 0.24f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
            drawLine(color, Offset(cx, h * 0.24f), Offset(cx, h * 0.82f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
            drawCircle(color, w * 0.09f, Offset(w * 0.76f, h * 0.72f))
        }
        BrandKey.EXA -> {
            drawLine(color, Offset(w * 0.22f, h * 0.22f), Offset(w * 0.78f, h * 0.78f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
            drawLine(color, Offset(w * 0.78f, h * 0.22f), Offset(w * 0.22f, h * 0.78f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
        }
        BrandKey.CANVA -> {
            drawArc(color, startAngle = 45f, sweepAngle = 270f, useCenter = false, style = stroke)
        }
        BrandKey.STRIPE -> {
            val stripe = Path().apply {
                moveTo(w * 0.22f, h * 0.64f); lineTo(w * 0.78f, h * 0.34f)
                lineTo(w * 0.78f, h * 0.56f); lineTo(w * 0.22f, h * 0.84f); close()
            }
            drawPath(stripe, color)
        }
        BrandKey.GENERIC -> {
            drawCircle(color, w * 0.32f, Offset(cx, cy), style = stroke)
            drawCircle(color, w * 0.10f, Offset(cx, cy))
        }
    }
}
