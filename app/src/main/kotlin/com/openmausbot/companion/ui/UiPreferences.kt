package com.openmausbot.companion.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmausbot.companion.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal object UiPreferences {
    private const val PREFS_NAME = "openmausbot_ui_prefs"
    private const val KEY_SHOW_PROVIDER_ICONS = "show_provider_icons"
    private const val KEY_CALL_SPEAKER_ON = "call_speaker_on"
    private const val KEY_ALLOW_CUSTOM_SERVER_TRANSPORT = "allow_custom_server_transport"

    private val _showProviderIcons = MutableStateFlow(true)
    val showProviderIcons: StateFlow<Boolean> = _showProviderIcons.asStateFlow()

    private val _callSpeakerOn = MutableStateFlow(false)
    val callSpeakerOn: StateFlow<Boolean> = _callSpeakerOn.asStateFlow()

    private val _allowCustomServerTransport = MutableStateFlow(false)
    val allowCustomServerTransport: StateFlow<Boolean> = _allowCustomServerTransport.asStateFlow()

    @Volatile
    private var initialized = false

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _showProviderIcons.value = prefs.getBoolean(KEY_SHOW_PROVIDER_ICONS, true)
        _callSpeakerOn.value = prefs.getBoolean(KEY_CALL_SPEAKER_ON, false)
        _allowCustomServerTransport.value = prefs.getBoolean(KEY_ALLOW_CUSTOM_SERVER_TRANSPORT, false)
        initialized = true
    }

    @Synchronized
    internal fun resetForTesting() {
        initialized = false
        _showProviderIcons.value = true
        _callSpeakerOn.value = false
        _allowCustomServerTransport.value = false
    }

    fun setShowProviderIcons(context: Context, enabled: Boolean) {
        _showProviderIcons.value = enabled
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SHOW_PROVIDER_ICONS, enabled)
            .apply()
    }

    fun setCallSpeakerOn(context: Context, enabled: Boolean) {
        _callSpeakerOn.value = enabled
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_CALL_SPEAKER_ON, enabled)
            .apply()
    }

    fun setAllowCustomServerTransport(context: Context, enabled: Boolean) {
        _allowCustomServerTransport.value = enabled
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ALLOW_CUSTOM_SERVER_TRANSPORT, enabled)
            .apply()
    }
}

/**
 * Resolves a provider/driver id or alias to its monochrome Android drawable resource.
 * Returns null for `commandcode` (rendered inline by [CommandCodeBadge]) and unknown providers.
 */
internal fun resolveProviderDrawable(provider: String?): Int? {
    val raw = provider?.trim().orEmpty()
    if (raw.isEmpty()) return null
    val key = raw.lowercase()
    val normalized = key.filter { it != ' ' && it != '-' && it != '_' }
    if ("commandcode" in normalized) return null
    return when {
        // Specific OpenAI-adjacent names must be checked before generic "openai".
        "openaicompat" in normalized -> R.drawable.ic_provider_custom
        "openrouter" in normalized -> R.drawable.ic_provider_openrouter
        "opencode" in normalized -> R.drawable.ic_provider_opencode
        "antigravity" in normalized -> R.drawable.ic_provider_antigravity
        "deepseek" in normalized -> R.drawable.ic_provider_deepseek
        "copilot" in normalized || "github" in normalized -> R.drawable.ic_provider_copilot
        "cursor" in normalized -> R.drawable.ic_provider_cursor
        "anthropic" in normalized || "claude" in normalized -> R.drawable.ic_provider_claude
        "gemini" in normalized || "google" in normalized -> R.drawable.ic_provider_gemini
        // Keep "groq" and "grok" distinct.
        "groq" in normalized -> R.drawable.ic_provider_groq
        "grok" in normalized || "xai" in normalized -> R.drawable.ic_provider_grok
        "openai" in normalized || "codex" in normalized || "gpt" in normalized -> R.drawable.ic_provider_openai
        "ollama" in normalized -> R.drawable.ic_provider_ollama
        "mistral" in normalized -> R.drawable.ic_provider_mistral
        "meta" in normalized || "llama" in normalized || "musecode" in normalized -> R.drawable.ic_provider_meta
        "qwen" in normalized || "alibaba" in normalized || "dashscope" in normalized -> R.drawable.ic_provider_qwen
        "moonshot" in normalized || "kimi" in normalized -> R.drawable.ic_provider_moonshot
        "z.ai" in key || "zai" in normalized || "zhipu" in normalized || "glm" in normalized -> R.drawable.ic_provider_zai
        "minimax" in normalized -> R.drawable.ic_provider_minimax
        "cerebras" in normalized -> R.drawable.ic_provider_cerebras
        "modelgo" in normalized -> R.drawable.ic_provider_modelgo
        "bedrock" in normalized || "aws" in normalized -> R.drawable.ic_provider_bedrock
        "greenference" in normalized -> R.drawable.ic_provider_greenference
        "perplexity" in normalized -> R.drawable.ic_provider_perplexity
        "cohere" in normalized -> R.drawable.ic_provider_cohere
        "azure" in normalized -> R.drawable.ic_provider_azure
        "droid" in normalized -> R.drawable.ic_provider_droid
        "devin" in normalized -> R.drawable.ic_provider_devin
        "kiro" in normalized -> R.drawable.ic_provider_kiro
        "hermes" in normalized -> R.drawable.ic_provider_hermes
        normalized == "pi" || "piagent" in normalized ||
            key.startsWith("pi-") || key.startsWith("pi ") || key.startsWith("pi_") -> R.drawable.ic_provider_pi
        "lmstudio" in normalized || "vllm" in normalized ||
            "custom" in normalized || "local" in normalized -> R.drawable.ic_provider_custom
        else -> null
    }
}

/**
 * Monochrome PC provider icon shown beside a bot's name or model selector.
 */
@Composable
internal fun ProviderBadge(
    provider: String?,
    size: Dp = 15.dp,
    modifier: Modifier = Modifier,
) {
    val raw = provider?.trim().orEmpty()
    val normalized = raw.lowercase().filter { it != ' ' && it != '-' && it != '_' }
    if ("commandcode" in normalized) {
        CommandCodeBadge(size = size, modifier = modifier)
        return
    }
    val monoTint = MaterialTheme.colorScheme.onSurfaceVariant
    val drawableRes = resolveProviderDrawable(raw)
    if (drawableRes != null) {
        Icon(
            painter = painterResource(drawableRes),
            contentDescription = null,
            tint = monoTint,
            modifier = modifier.size(size),
        )
    } else {
        // Generic fallback matching desktop: initial letter badge, never mislabeled as Antigravity.
        val initial = raw
            .replace(Regex("Agent$", RegexOption.IGNORE_CASE), "")
            .trim()
            .firstOrNull()
            ?.uppercaseChar()
            ?.toString()
            ?: "•"
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(monoTint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = initial,
                fontSize = (size.value * 0.56f).sp,
                fontWeight = FontWeight.SemiBold,
                color = monoTint,
                lineHeight = (size.value * 0.6f).sp,
            )
        }
    }
}

private const val COMMAND_CODE_PATH =
    "M15 6v12a3 3 0 1 0 3-3H6a3 3 0 1 0 3 3V6a3 3 0 1 0-3 3h12a3 3 0 1 0-3-3"

private val CommandCodeSymbol: Path = PathParser().parsePathString(COMMAND_CODE_PATH).toPath()

/**
 * Desktop command-code mark: ink rounded square, panel stroke for the symbol.
 * A single tint would flatten the two colors on a dark surface.
 */
@Composable
private fun CommandCodeBadge(size: Dp, modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onSurface
    val panel = MaterialTheme.colorScheme.surface
    Canvas(modifier = modifier.size(size)) {
        val unit = this.size.minDimension / 24f
        drawRoundRect(
            color = ink,
            cornerRadius = CornerRadius(6f * unit, 6f * unit),
        )
        // viewBox 24, then translate(4.8, 4.8) scale(0.6). Scale is applied first.
        scale(scaleX = unit, scaleY = unit, pivot = Offset.Zero) {
            translate(left = 4.8f, top = 4.8f) {
                scale(scaleX = 0.6f, scaleY = 0.6f, pivot = Offset.Zero) {
                    drawPath(
                        path = CommandCodeSymbol,
                        color = panel,
                        style = Stroke(
                            width = 2.5f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
            }
        }
    }
}

/** PC-style open-front Inbox tray icon. */
@Composable
internal fun InboxTrayIcon(
    tint: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = (w * 0.085f).coerceAtLeast(1.5f), cap = StrokeCap.Round)
        val outer = Path().apply {
            moveTo(w * 0.22f, h * 0.20f)
            lineTo(w * 0.78f, h * 0.20f)
            lineTo(w * 0.90f, h * 0.56f)
            lineTo(w * 0.90f, h * 0.78f)
            quadraticTo(w * 0.90f, h * 0.84f, w * 0.84f, h * 0.84f)
            lineTo(w * 0.16f, h * 0.84f)
            quadraticTo(w * 0.10f, h * 0.84f, w * 0.10f, h * 0.78f)
            lineTo(w * 0.10f, h * 0.56f)
            close()
        }
        drawPath(outer, color = tint, style = stroke)
        val tray = Path().apply {
            moveTo(w * 0.12f, h * 0.56f)
            lineTo(w * 0.34f, h * 0.56f)
            lineTo(w * 0.40f, h * 0.68f)
            lineTo(w * 0.60f, h * 0.68f)
            lineTo(w * 0.66f, h * 0.56f)
            lineTo(w * 0.88f, h * 0.56f)
        }
        drawPath(tray, color = tint, style = stroke)
    }
}
