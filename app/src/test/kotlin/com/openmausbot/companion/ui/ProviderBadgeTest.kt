package com.openmausbot.companion.ui

import com.openmausbot.companion.R
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProviderBadgeTest {
    @Test
    fun `maps every PC OpenMausBot provider and alias to its monochrome drawable`() {
        val cases = listOf(
            "antigravity" to R.drawable.ic_provider_antigravity,
            "antigravityAgent" to R.drawable.ic_provider_antigravity,
            "claude" to R.drawable.ic_provider_claude,
            "claudeAgent" to R.drawable.ic_provider_claude,
            "anthropic" to R.drawable.ic_provider_claude,
            "openai" to R.drawable.ic_provider_openai,
            "codex" to R.drawable.ic_provider_openai,
            "gpt-5" to R.drawable.ic_provider_openai,
            "grok" to R.drawable.ic_provider_grok,
            "grokBuild" to R.drawable.ic_provider_grok,
            "grokAgent" to R.drawable.ic_provider_grok,
            "xai" to R.drawable.ic_provider_grok,
            "opencode" to R.drawable.ic_provider_opencode,
            "opencodeGo" to R.drawable.ic_provider_opencode,
            "cursor" to R.drawable.ic_provider_cursor,
            "gemini" to R.drawable.ic_provider_gemini,
            "google" to R.drawable.ic_provider_gemini,
            "copilot" to R.drawable.ic_provider_copilot,
            "copilotAgent" to R.drawable.ic_provider_copilot,
            "github" to R.drawable.ic_provider_copilot,
            "deepseek" to R.drawable.ic_provider_deepseek,
            "deepseekAgent" to R.drawable.ic_provider_deepseek,
            "openrouter" to R.drawable.ic_provider_openrouter,
            "ollama" to R.drawable.ic_provider_ollama,
            "mistral" to R.drawable.ic_provider_mistral,
            "mistralVibeAgent" to R.drawable.ic_provider_mistral,
            "meta" to R.drawable.ic_provider_meta,
            "llama" to R.drawable.ic_provider_meta,
            "museCode" to R.drawable.ic_provider_meta,
            "qwen" to R.drawable.ic_provider_qwen,
            "qwenAgent" to R.drawable.ic_provider_qwen,
            "alibaba" to R.drawable.ic_provider_qwen,
            "dashscope" to R.drawable.ic_provider_qwen,
            "moonshot" to R.drawable.ic_provider_moonshot,
            "kimi" to R.drawable.ic_provider_moonshot,
            "kimiAgent" to R.drawable.ic_provider_moonshot,
            "zai" to R.drawable.ic_provider_zai,
            "z.ai" to R.drawable.ic_provider_zai,
            "glm" to R.drawable.ic_provider_zai,
            "zhipu" to R.drawable.ic_provider_zai,
            "minimax" to R.drawable.ic_provider_minimax,
            "groq" to R.drawable.ic_provider_groq,
            "cerebras" to R.drawable.ic_provider_cerebras,
            "modelgo" to R.drawable.ic_provider_modelgo,
            "bedrock" to R.drawable.ic_provider_bedrock,
            "aws" to R.drawable.ic_provider_bedrock,
            "greenference" to R.drawable.ic_provider_greenference,
            "perplexity" to R.drawable.ic_provider_perplexity,
            "cohere" to R.drawable.ic_provider_cohere,
            "azure" to R.drawable.ic_provider_azure,
            "droidAgent" to R.drawable.ic_provider_droid,
            "devinAgent" to R.drawable.ic_provider_devin,
            "kiroAgent" to R.drawable.ic_provider_kiro,
            "hermesAgent" to R.drawable.ic_provider_hermes,
            "pi" to R.drawable.ic_provider_pi,
            "piAgent" to R.drawable.ic_provider_pi,
            "openai-compat" to R.drawable.ic_provider_custom,
            "openaiCompat" to R.drawable.ic_provider_custom,
            "custom" to R.drawable.ic_provider_custom,
            "lmstudio" to R.drawable.ic_provider_custom,
            "vllm" to R.drawable.ic_provider_custom,
            "local" to R.drawable.ic_provider_custom,
        )

        for ((provider, expected) in cases) {
            val actual = resolveProviderDrawable(provider)
            assertNotNull(actual, "Expected drawable for provider '$provider'")
            assertEquals(expected, actual, "Unexpected drawable for provider '$provider'")
        }
    }

    @Test
    fun `keeps confusable provider names distinct`() {
        assertNotEquals(
            resolveProviderDrawable("groq"),
            resolveProviderDrawable("grok"),
        )
        assertNotEquals(
            resolveProviderDrawable("openrouter"),
            resolveProviderDrawable("openai"),
        )
        assertNotEquals(
            resolveProviderDrawable("opencode"),
            resolveProviderDrawable("openai"),
        )
        assertNotEquals(
            resolveProviderDrawable("openai-compat"),
            resolveProviderDrawable("openai"),
        )
        assertNotEquals(
            resolveProviderDrawable("copilot"),
            resolveProviderDrawable("pi"),
        )
    }

    @Test
    fun `returns null for commandCode inline badge blank and unknown providers`() {
        assertNull(resolveProviderDrawable("commandCode"))
        assertNull(resolveProviderDrawable("command-code"))
        assertNull(resolveProviderDrawable("commandCodeAgent"))
        assertNull(resolveProviderDrawable(null))
        assertNull(resolveProviderDrawable(""))
        assertNull(resolveProviderDrawable("   "))
        assertNull(resolveProviderDrawable("totally-unknown-provider"))
    }
}
