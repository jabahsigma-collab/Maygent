package com.agentchat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.SubcomposeAsyncImage
import coil.decode.SvgDecoder

data class Preset(val title: String, val baseUrl: String, val icon: String)

/** Пресеты провайдеров. Иконки подгружаются из открытого набора @lobehub/icons-static-svg (jsDelivr) и перекрашиваются в белый. */
object Providers {
    val presets = listOf(
        Preset("OpenAI", "https://api.openai.com/v1", "openai"),
        Preset("Anthropic", "https://api.anthropic.com/v1", "claude"),
        Preset("Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini"),
        Preset("OpenRouter", "https://openrouter.ai/api/v1", "openrouter"),
        Preset("DeepSeek", "https://api.deepseek.com/v1", "deepseek"),
        Preset("xAI Grok", "https://api.x.ai/v1", "grok"),
        Preset("Groq", "https://api.groq.com/openai/v1", "groq"),
        Preset("Mistral", "https://api.mistral.ai/v1", "mistral"),
        Preset("Qwen", "https://dashscope-intl.aliyuncs.com/compatible-mode/v1", "qwen"),
        Preset("Moonshot", "https://api.moonshot.ai/v1", "moonshot"),
        Preset("Zhipu GLM", "https://open.bigmodel.cn/api/paas/v4", "zhipu"),
        Preset("Perplexity", "https://api.perplexity.ai", "perplexity"),
        Preset("Together", "https://api.together.xyz/v1", "together"),
        Preset("Fireworks", "https://api.fireworks.ai/inference/v1", "fireworks"),
        Preset("Cerebras", "https://api.cerebras.ai/v1", "cerebras"),
        Preset("Ollama", "http://localhost:11434/v1", "ollama"),
        Preset("Свой", "", ""),
    )

    fun guessFromModel(model: String): String {
        val m = model.lowercase()
        return when {
            "gpt" in m || Regex("""\bo[134]\b""").containsMatchIn(m) -> "openai"
            "claude" in m -> "claude"
            "gemini" in m || "gemma" in m -> "gemini"
            "llama" in m -> "meta"
            "deepseek" in m -> "deepseek"
            "qwen" in m -> "qwen"
            "mistral" in m || "mixtral" in m -> "mistral"
            "grok" in m -> "grok"
            "glm" in m -> "zhipu"
            "kimi" in m -> "moonshot"
            else -> ""
        }
    }

    fun url(slug: String) = "https://cdn.jsdelivr.net/npm/@lobehub/icons-static-svg@latest/icons/$slug.svg"
}

object IconLoader {
    private var loader: ImageLoader? = null
    fun get(ctx: android.content.Context): ImageLoader = loader ?: synchronized(this) {
        loader ?: ImageLoader.Builder(ctx.applicationContext).components { add(SvgDecoder.Factory()) }.crossfade(true).build().also { loader = it }
    }
}

@Composable
fun ProviderIcon(slug: String, label: String, size: Dp = 28.dp) {
    val ctx = LocalContext.current
    val loader = IconLoader.get(ctx)
    val fallback: @Composable () -> Unit = {
        Box(Modifier.size(size).clip(CircleShape).background(C.surface3), contentAlignment = Alignment.Center) {
            Text(label.take(1).uppercase(), color = C.text, fontSize = (size.value * 0.45f).sp, fontWeight = FontWeight.SemiBold)
        }
    }
    if (slug.isBlank()) { fallback(); return }
    Box(Modifier.size(size).clip(RoundedCornerShape(size / 4)).background(C.surface3), contentAlignment = Alignment.Center) {
        SubcomposeAsyncImage(
            model = Providers.url(slug),
            imageLoader = loader,
            contentDescription = label,
            modifier = Modifier.size(size * 0.62f),
            colorFilter = ColorFilter.tint(C.white),
            error = { Text(label.take(1).uppercase(), color = C.text, fontSize = (size.value * 0.4f).sp, fontWeight = FontWeight.SemiBold) },
        )
    }
}
