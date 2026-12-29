package com.openmausbot.companion.ui

import com.openmausbot.companion.core.Instance
import com.openmausbot.companion.core.InstanceAdapter
import com.openmausbot.companion.core.InstanceCapabilities
import com.openmausbot.companion.core.ModelCatalog
import com.openmausbot.companion.core.ModelOption
import com.openmausbot.companion.core.ModelSelection
import com.openmausbot.companion.core.ModelVariant
import com.openmausbot.companion.core.ProviderSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What the Model section decides. Every expectation is read off the section
 * `ios/App/AgentProfileView.swift` gained in #699 — `instanceChoices`,
 * `selectedModelChoices`, `effortLevels`, `canApplyModel`, `selectDefaults`.
 */
class ModelRulesTest {
    private val codex = instance("codex", default = "gpt-5", options = listOf("gpt-5" to "GPT-5", "gpt-5-mini" to "GPT-5 mini"), efforts = listOf("low", "medium", "high", ""))
    private val claude = instance("claude", default = "opus", options = listOf("opus" to "Opus", "sonnet" to "Sonnet"))
    private val gone = instance("gemini", default = "pro", options = listOf("pro" to "Pro"), available = false)
    private val saved = ModelSelection("codex", "gpt-5", effort = "medium")

    @Test
    fun `available providers are offered, and an unavailable current one leads`() {
        assertEquals(listOf(codex, claude), ModelRules.instanceChoices(listOf(codex, claude, gone), saved))
        assertEquals(
            listOf(gone, codex, claude),
            ModelRules.instanceChoices(listOf(codex, claude, gone), ModelSelection("gemini", "pro")),
        )
        assertTrue(ModelRules.providerMissing(listOf(codex), "ollama"))
        assertFalse(ModelRules.providerMissing(listOf(codex), "codex"))
    }

    @Test
    fun `model rows are the default first, then the options, then a stray selection, each once`() {
        assertEquals(
            listOf(ModelChoice("gpt-5", "GPT-5"), ModelChoice("gpt-5-mini", "GPT-5 mini"), ModelChoice("gpt-4", "gpt-4")),
            ModelRules.modelChoices(codex, "gpt-4"),
        )
        assertEquals(listOf(ModelChoice("gpt-5", "GPT-5"), ModelChoice("gpt-5-mini", "GPT-5 mini")), ModelRules.modelChoices(codex, "gpt-5"))
        assertEquals(listOf(ModelChoice("x", "x")), ModelRules.modelChoices(null, "x"))
        assertEquals(emptyList(), ModelRules.modelChoices(null, ""))
    }

    @Test
    fun `effort levels drop blanks and duplicates, and are empty without capabilities`() {
        assertEquals(listOf("low", "medium", "high"), ModelRules.effortLevels(codex))
        assertEquals(emptyList(), ModelRules.effortLevels(claude))
        assertEquals(emptyList(), ModelRules.effortLevels(null))
    }

    @Test
    fun `apply needs a loaded catalog, an idle bot, an available provider, an offered model, and a change`() {
        val changed = saved.copy(effort = "high")
        assertTrue(ModelRules.canApply(loaded = true, botBusy = false, instance = codex, draft = changed, saved = saved))
        assertTrue(ModelRules.canApply(loaded = true, botBusy = null, instance = codex, draft = changed, saved = saved))
        assertFalse(ModelRules.canApply(loaded = false, botBusy = false, instance = codex, draft = changed, saved = saved))
        assertFalse(ModelRules.canApply(loaded = true, botBusy = true, instance = codex, draft = changed, saved = saved))
        assertFalse(ModelRules.canApply(loaded = true, botBusy = false, instance = null, draft = changed, saved = saved))
        assertFalse(ModelRules.canApply(loaded = true, botBusy = false, instance = gone, draft = ModelSelection("gemini", "pro"), saved = saved))
        assertFalse(ModelRules.canApply(loaded = true, botBusy = false, instance = codex, draft = saved, saved = saved))
        assertFalse(ModelRules.canApply(loaded = true, botBusy = false, instance = codex, draft = saved.copy(model = "gpt-4"), saved = saved))
        assertFalse(ModelRules.canApply(loaded = true, botBusy = false, instance = codex, draft = saved.copy(effort = "max"), saved = saved))
        // Default effort is always offered.
        assertTrue(ModelRules.canApply(loaded = true, botBusy = false, instance = codex, draft = saved.copy(effort = null), saved = saved))
    }

    @Test
    fun `choosing a provider restores the saved model on the saved provider and defaults elsewhere`() {
        assertEquals(saved, ModelRules.defaultsFor(codex, saved))
        assertEquals(ModelSelection("claude", "opus", null), ModelRules.defaultsFor(claude, saved))
        // A saved effort the provider no longer offers is dropped.
        val trimmed = instance("codex", default = "gpt-5", options = listOf("gpt-5" to "GPT-5"), efforts = listOf("low"))
        assertNull(ModelRules.defaultsFor(trimmed, saved).effort)
    }

    @Test
    fun `the note names the one thing in the way`() {
        assertEquals("Stop this bot before changing its model.", ModelRules.note(botBusy = true, instance = codex))
        assertEquals("Choose an available provider to change this bot's model.", ModelRules.note(botBusy = false, instance = gone))
        assertEquals("Choose an available provider to change this bot's model.", ModelRules.note(botBusy = false, instance = null))
        assertNull(ModelRules.note(botBusy = false, instance = codex))
    }

    @Test
    fun `labels read as the Swift renders them`() {
        assertEquals("codex", ModelRules.instanceLabel(codex))
        assertEquals("Gemini (Unavailable)", ModelRules.instanceLabel(gone.copy(displayName = " Gemini ")))
        assertEquals("gemini (Unavailable)", ModelRules.instanceLabel(gone.copy(displayName = "  ")))
        assertEquals("X-High", ModelRules.effortLabel("xhigh"))
        assertEquals("Medium", ModelRules.effortLabel("medium"))
    }

    @Test
    fun `filterInstanceModels returns all available providers and models for blank query`() {
        val result = ModelRules.filterInstanceModels(listOf(codex, claude, gone), saved, "   ")
        assertEquals(
            listOf(
                FilteredInstanceModels(
                    codex,
                    listOf(ModelChoice("gpt-5", "GPT-5"), ModelChoice("gpt-5-mini", "GPT-5 mini")),
                ),
                FilteredInstanceModels(
                    claude,
                    listOf(ModelChoice("opus", "Opus"), ModelChoice("sonnet", "Sonnet")),
                ),
            ),
            result,
        )
    }

    @Test
    fun `filterInstanceModels keeps all models of a provider matching by id or displayName`() {
        val byId = ModelRules.filterInstanceModels(listOf(codex, claude), saved, "CODEX")
        assertEquals(listOf(codex), byId.map { it.instance })
        assertEquals(2, byId.single().models.size)

        val anthropic = claude.copy(displayName = "Anthropic Claude")
        val byDisplayName = ModelRules.filterInstanceModels(listOf(codex, anthropic), saved, "anthropic")
        assertEquals(listOf(anthropic), byDisplayName.map { it.instance })
        assertEquals(2, byDisplayName.single().models.size)
    }

    @Test
    fun `filterInstanceModels matches model id or label and drops providers with no matches`() {
        val byModelId = ModelRules.filterInstanceModels(listOf(codex, claude), saved, "gpt-5-mini")
        assertEquals(
            listOf(FilteredInstanceModels(codex, listOf(ModelChoice("gpt-5-mini", "GPT-5 mini")))),
            byModelId,
        )

        val byModelLabel = ModelRules.filterInstanceModels(listOf(codex, claude), saved, "sonnet")
        assertEquals(
            listOf(FilteredInstanceModels(claude, listOf(ModelChoice("sonnet", "Sonnet")))),
            byModelLabel,
        )
    }

    @Test
    fun `filterInstanceModels returns empty list when nothing matches`() {
        val result = ModelRules.filterInstanceModels(listOf(codex, claude), saved, "nonexistent-model")
        assertTrue(result.isEmpty())
    }

    @Test
    fun `the pill shows only the trailing model segment while other names stay whole`() {
        assertEquals("deepseek-v4.1", ModelRules.shortModelLabel("deepseek/deepseek-v4.1"))
        assertEquals("gpt-5", ModelRules.shortModelLabel("openai/gpt-5"))
        assertEquals("v4.1", ModelRules.shortModelLabel("a/b/v4.1"))
        assertEquals("gpt-5", ModelRules.shortModelLabel("gpt-5"))
        assertEquals("", ModelRules.shortModelLabel(""))
        // A trailing slash leaves nothing to show; the pill falls back to its label.
        assertEquals("", ModelRules.shortModelLabel("deepseek/"))
    }

    @Test
    fun `option effort levels override instance and adapter, and empty list suppresses fallback`() {
        val perModel = Instance(
            instanceId = "codex",
            driverKind = "codex",
            snapshot = ProviderSnapshot(state = "available"),
            models = ModelCatalog(
                defaultModel = "gpt-5",
                options = listOf(
                    ModelOption("gpt-5", "GPT-5", effortLevels = listOf(" low ", "high", "low")),
                    ModelOption("gpt-5-nano", "GPT-5 nano", effortLevels = emptyList()),
                    ModelOption("gpt-5-mini", "GPT-5 mini"),
                ),
            ),
            capabilities = InstanceCapabilities(effortLevels = listOf("medium")),
            adapter = InstanceAdapter(capabilities = InstanceCapabilities(effortLevels = listOf("max"))),
        )
        assertEquals(listOf("low", "high"), ModelRules.effortLevels(perModel, "gpt-5"))
        assertEquals(emptyList(), ModelRules.effortLevels(perModel, "gpt-5-nano"))
        assertEquals(listOf("medium"), ModelRules.effortLevels(perModel, "gpt-5-mini"))

        val adapterFallback = perModel.copy(capabilities = null)
        assertEquals(listOf("max"), ModelRules.effortLevels(adapterFallback, "gpt-5-mini"))
        assertEquals(emptyList(), ModelRules.effortLevels(adapterFallback, "gpt-5-nano"))
    }

    @Test
    fun `modelVariants resolves choices and driver-specific labels`() {
        val antigravity = Instance(
            instanceId = "antigravity",
            driverKind = "antigravity",
            snapshot = ProviderSnapshot(state = "available"),
            models = ModelCatalog(
                defaultModel = "gemini-4-hydrogen",
                options = listOf(
                    ModelOption(
                        id = "gemini-4-hydrogen",
                        label = "Gemini 4 Hydrogen",
                        effortLevels = listOf("low"),
                        variants = listOf(
                            ModelVariant("low", "Low"),
                            ModelVariant("xhigh", "X-High"),
                            ModelVariant("xhigh", "Duplicate"),
                            ModelVariant("", "Blank"),
                        ),
                    ),
                ),
            ),
            capabilities = InstanceCapabilities(modelVariants = true, effortLevels = listOf("high")),
        )
        assertTrue(ModelRules.usesModelVariants(antigravity))
        assertEquals(emptyList(), ModelRules.effortLevels(antigravity, "gemini-4-hydrogen"))
        assertEquals(
            listOf(ModelVariant("low", "Low"), ModelVariant("xhigh", "X-High")),
            ModelRules.modelVariants(antigravity, "gemini-4-hydrogen"),
        )
        val agSaved = ModelSelection("antigravity", "gemini-4-hydrogen", variant = "xhigh")
        assertEquals(
            listOf(
                ReasoningChoice("low", "Low", isVariant = true),
                ReasoningChoice("xhigh", "X-High", isVariant = true),
                ReasoningChoice(null, "Default", isVariant = true),
            ),
            ModelRules.reasoningChoices(antigravity, agSaved, isJa = false),
        )
        assertEquals("X-High", ModelRules.reasoningDisplayLabel(antigravity, agSaved, isJa = true))

        // Unlisted saved variant stays visible at the front so it can be cleared.
        val missingVariant = ModelSelection("antigravity", "gemini-4-hydrogen", variant = "legacy")
        val missingChoices = ModelRules.reasoningChoices(antigravity, missingVariant, isJa = true)
        assertEquals("legacy", missingChoices.first().value)
        assertTrue(missingChoices.first().label.contains("利用不可"))
        assertNull(missingChoices.last().value)

        // opencodeGo "default" and openai-compat effort variant translations.
        val opencode = Instance(
            instanceId = "opencodeGo",
            driverKind = "opencodeGo",
            snapshot = ProviderSnapshot(state = "available"),
            models = ModelCatalog(
                defaultModel = "m1",
                options = listOf(ModelOption("m1", "M1", variants = listOf(ModelVariant("default", "default")))),
            ),
            capabilities = InstanceCapabilities(modelVariants = true),
        )
        val ocSel = ModelSelection("opencodeGo", "m1", variant = "default")
        assertEquals("OpenCodeの既定", ModelRules.reasoningDisplayLabel(opencode, ocSel, isJa = true))
        assertEquals("OpenCode default", ModelRules.reasoningDisplayLabel(opencode, ocSel, isJa = false))

        val compat = Instance(
            instanceId = "openai-compat",
            driverKind = "openai-compat",
            snapshot = ProviderSnapshot(state = "available"),
            models = ModelCatalog(
                defaultModel = "m1",
                options = listOf(ModelOption("m1", "M1", variants = listOf(ModelVariant("xhigh", "xhigh")))),
            ),
            capabilities = InstanceCapabilities(modelVariants = true),
        )
        val compatSel = ModelSelection("openai-compat", "m1", variant = "xhigh")
        assertEquals("X-High", ModelRules.reasoningDisplayLabel(compat, compatSel, isJa = true))
        assertEquals("X-High", ModelRules.reasoningDisplayLabel(compat, compatSel, isJa = false))
    }

    @Test
    fun `canApply enforces effort-variant exclusivity, per-model effort, and valid variants`() {
        val perModel = Instance(
            instanceId = "codex",
            driverKind = "codex",
            snapshot = ProviderSnapshot(state = "available"),
            models = ModelCatalog(
                defaultModel = "gpt-5",
                options = listOf(
                    ModelOption("gpt-5", "GPT-5", effortLevels = listOf("low", "high")),
                    ModelOption("gpt-5-nano", "GPT-5 nano", effortLevels = emptyList()),
                ),
            ),
        )
        val antigravity = Instance(
            instanceId = "antigravity",
            driverKind = "antigravity",
            snapshot = ProviderSnapshot(state = "available"),
            models = ModelCatalog(
                defaultModel = "gemini-4-hydrogen",
                options = listOf(
                    ModelOption("gemini-4-hydrogen", "Gemini 4 Hydrogen", variants = listOf(ModelVariant("xhigh", "X-High"))),
                ),
            ),
            capabilities = InstanceCapabilities(modelVariants = true),
        )
        // Mutual exclusivity
        assertFalse(
            ModelRules.canApply(
                loaded = true,
                botBusy = false,
                instance = codex,
                draft = ModelSelection("codex", "gpt-5", effort = "high", variant = "xhigh"),
                saved = saved,
            ),
        )
        // Per-model effort validation
        assertTrue(ModelRules.canApply(true, false, perModel, ModelSelection("codex", "gpt-5", effort = "high"), ModelSelection("codex", "gpt-5")))
        assertFalse(ModelRules.canApply(true, false, perModel, ModelSelection("codex", "gpt-5-nano", effort = "low"), ModelSelection("codex", "gpt-5-nano")))
        // Variant validation
        assertFalse(ModelRules.canApply(true, false, codex, ModelSelection("codex", "gpt-5", variant = "high"), saved))
        assertFalse(ModelRules.canApply(true, false, antigravity, ModelSelection("antigravity", "gemini-4-hydrogen", effort = "high"), ModelSelection("antigravity", "gemini-4-hydrogen")))
        assertFalse(ModelRules.canApply(true, false, antigravity, ModelSelection("antigravity", "gemini-4-hydrogen", variant = "unknown"), ModelSelection("antigravity", "gemini-4-hydrogen")))
        assertTrue(ModelRules.canApply(true, false, antigravity, ModelSelection("antigravity", "gemini-4-hydrogen", variant = "xhigh"), ModelSelection("antigravity", "gemini-4-hydrogen")))
        assertTrue(ModelRules.canApply(true, false, antigravity, ModelSelection("antigravity", "gemini-4-hydrogen", variant = null), ModelSelection("antigravity", "gemini-4-hydrogen", variant = "xhigh")))
    }

    @Test
    fun `selectionForModel clears variant, drops unsupported effort, and keeps supported effort`() {
        val perModel = Instance(
            instanceId = "codex",
            driverKind = "codex",
            snapshot = ProviderSnapshot(state = "available"),
            models = ModelCatalog(
                defaultModel = "gpt-5",
                options = listOf(
                    ModelOption("gpt-5", "GPT-5", effortLevels = listOf("low", "medium", "high")),
                    ModelOption("gpt-5-mini", "GPT-5 mini", effortLevels = listOf("low", "medium")),
                    ModelOption("gpt-5-nano", "GPT-5 nano", effortLevels = emptyList()),
                ),
            ),
        )
        assertEquals(
            ModelSelection("codex", "gpt-5-mini", effort = "medium"),
            ModelRules.selectionForModel(perModel, "gpt-5-mini", ModelSelection("codex", "gpt-5", effort = "medium")),
        )
        assertEquals(
            ModelSelection("codex", "gpt-5-mini", effort = null),
            ModelRules.selectionForModel(perModel, "gpt-5-mini", ModelSelection("codex", "gpt-5", effort = "high")),
        )
        assertEquals(
            ModelSelection("codex", "gpt-5-nano", effort = null),
            ModelRules.selectionForModel(perModel, "gpt-5-nano", ModelSelection("codex", "gpt-5", effort = "low")),
        )

        val antigravity = Instance(
            instanceId = "antigravity",
            driverKind = "antigravity",
            snapshot = ProviderSnapshot(state = "available"),
            models = ModelCatalog(
                defaultModel = "g1",
                options = listOf(
                    ModelOption("g1", "G1", variants = listOf(ModelVariant("xhigh", "X-High"))),
                    ModelOption("g2", "G2", variants = listOf(ModelVariant("xhigh", "X-High"))),
                ),
            ),
            capabilities = InstanceCapabilities(modelVariants = true),
        )
        val agSaved = ModelSelection("antigravity", "g1", variant = "xhigh")
        assertEquals(agSaved, ModelRules.selectionForModel(antigravity, "g1", agSaved))
        assertEquals(ModelSelection("antigravity", "g2"), ModelRules.selectionForModel(antigravity, "g2", agSaved))
        assertEquals(ModelSelection("codex", "gpt-5"), ModelRules.selectionForModel(perModel, "gpt-5", agSaved))
    }

    @Test
    fun `reasoningDisplayLabel returns Default when unset and keeps extended labels`() {
        val unset = ModelSelection("codex", "gpt-5")
        assertEquals("Default", ModelRules.reasoningDisplayLabel(codex, unset, isJa = false))
        assertEquals("デフォルト", ModelRules.reasoningDisplayLabel(codex, unset, isJa = true))
        assertEquals("deep", ModelRules.reasoningDisplayLabel(null, ModelSelection("x", "m", variant = "deep"), isJa = true))

        // Unsupported model with no saved reasoning returns empty; with saved reasoning keeps clearable Default.
        assertEquals(emptyList(), ModelRules.reasoningChoices(claude, ModelSelection("claude", "opus"), isJa = false))
        assertEquals(
            listOf(ReasoningChoice(null, "Default", isVariant = false)),
            ModelRules.reasoningChoices(claude, ModelSelection("claude", "opus", effort = "high"), isJa = false),
        )
        assertEquals(
            listOf(ReasoningChoice(null, "デフォルト", isVariant = false)),
            ModelRules.reasoningChoices(claude, ModelSelection("claude", "opus", variant = "xhigh"), isJa = true),
        )

        val expectedEn = mapOf(
            "none" to "None",
            "off" to "Off",
            "on" to "On",
            "low" to "Low",
            "medium" to "Medium",
            "high" to "High",
            "xhigh" to "X-High",
            "max" to "Max",
            "ultra" to "Ultra",
            "persistent" to "Persistent",
            "quick" to "Quick",
            "balanced" to "Balanced",
            "deep" to "Deep",
            "deeper" to "Deeper",
            "custom" to "Custom",
        )
        expectedEn.forEach { (raw, label) ->
            assertEquals(label, ModelRules.effortLabel(raw, isJa = false))
        }
        assertEquals("なし (None)", ModelRules.effortLabel("none", isJa = true))
        assertEquals("オフ (Off)", ModelRules.effortLabel("off", isJa = true))
        assertEquals("X-High", ModelRules.effortLabel("xhigh", isJa = true))
        assertEquals("最大 (Max)", ModelRules.effortLabel("max", isJa = true))
        assertEquals("ウルトラ (Ultra)", ModelRules.effortLabel("ultra", isJa = true))
        assertEquals("継続 (Persistent)", ModelRules.effortLabel("persistent", isJa = true))
        assertEquals("速い (Quick)", ModelRules.effortLabel("quick", isJa = true))
        assertEquals("バランス (Balanced)", ModelRules.effortLabel("balanced", isJa = true))
        assertEquals("深い (Deep)", ModelRules.effortLabel("deep", isJa = true))
        assertEquals("より深い (Deeper)", ModelRules.effortLabel("deeper", isJa = true))
    }

    @Test
    fun `fallbackSummary formats empty, single, and multiple chains`() {
        assertEquals("なし", ModelRules.fallbackSummary(emptyList(), listOf(codex), isJa = true))
        assertEquals("None", ModelRules.fallbackSummary(emptyList(), listOf(codex), isJa = false))

        val one = listOf(ModelSelection("openai", "openai/gpt-6-luna"))
        assertEquals("1 件（gpt-6-luna）", ModelRules.fallbackSummary(one, listOf(codex), isJa = true))
        assertEquals("1 (gpt-6-luna)", ModelRules.fallbackSummary(one, listOf(codex), isJa = false))

        val two = listOf(
            ModelSelection("openai", "gpt-6-luna"),
            ModelSelection("claude", "sonnet"),
        )
        assertEquals("2 件（gpt-6-luna）", ModelRules.fallbackSummary(two, listOf(codex, claude), isJa = true))
        assertEquals("2 (gpt-6-luna)", ModelRules.fallbackSummary(two, listOf(codex, claude), isJa = false))

        // Trailing slash falls back to raw model id.
        val trailingSlash = listOf(ModelSelection("deepseek", "deepseek/"))
        assertEquals("1 件（deepseek/）", ModelRules.fallbackSummary(trailingSlash, listOf(codex), isJa = true))
    }

    @Test
    fun `canAddFallback enforces max size, non-blank ids, exclusivity, and deduplication`() {
        val primary = ModelSelection("codex", "gpt-5")
        val candidate = ModelSelection("claude", "sonnet", effort = "high")
        assertTrue(ModelRules.canAddFallback(emptyList(), primary, candidate))

        // Primary duplicate
        assertFalse(ModelRules.canAddFallback(emptyList(), primary, ModelSelection("codex", "gpt-5", effort = "low")))
        // Existing duplicate (same instanceId + model regardless of reasoning)
        assertFalse(
            ModelRules.canAddFallback(
                listOf(ModelSelection("claude", "sonnet", effort = "low")),
                primary,
                candidate,
            ),
        )
        // Blank instanceId or model
        assertFalse(ModelRules.canAddFallback(emptyList(), primary, ModelSelection("", "sonnet")))
        assertFalse(ModelRules.canAddFallback(emptyList(), primary, ModelSelection("claude", "   ")))
        // Mutual exclusivity violation
        assertFalse(
            ModelRules.canAddFallback(
                emptyList(),
                primary,
                ModelSelection("claude", "sonnet", effort = "low", variant = "xhigh"),
            ),
        )
        // Max 5 entries
        val full = (1..ModelRules.MAX_FALLBACK_MODELS).map { ModelSelection("claude", "model-$it") }
        assertFalse(ModelRules.canAddFallback(full, primary, ModelSelection("claude", "model-6")))
        assertTrue(ModelRules.canAddFallback(full.dropLast(1), primary, ModelSelection("claude", "model-6")))
    }

    @Test
    fun `moveFallback swaps in bounds and leaves out-of-bounds unchanged`() {
        val a = ModelSelection("codex", "a")
        val b = ModelSelection("codex", "b")
        val c = ModelSelection("codex", "c")
        val chain = listOf(a, b, c)

        assertEquals(listOf(b, a, c), ModelRules.moveFallback(chain, 1, -1))
        assertEquals(listOf(a, c, b), ModelRules.moveFallback(chain, 1, 1))
        assertEquals(listOf(c, b, a), ModelRules.moveFallback(chain, 0, 2))
        assertEquals(chain, ModelRules.moveFallback(chain, 0, -1))
        assertEquals(chain, ModelRules.moveFallback(chain, 2, 1))
        assertEquals(chain, ModelRules.moveFallback(chain, -1, 1))
        assertEquals(chain, ModelRules.moveFallback(chain, 3, -1))
        assertEquals(chain, ModelRules.moveFallback(chain, 1, 0))
    }

    @Test
    fun `filterInstanceModels excludes keys and drops providers whose models are all excluded`() {
        val excluded = setOf(
            ModelRules.fallbackKey(ModelSelection("codex", "gpt-5")),
            ModelRules.fallbackKey(ModelSelection("claude", "opus")),
            ModelRules.fallbackKey(ModelSelection("claude", "sonnet")),
        )
        val result = ModelRules.filterInstanceModels(listOf(codex, claude), saved, "", excluded)
        assertEquals(
            listOf(FilteredInstanceModels(codex, listOf(ModelChoice("gpt-5-mini", "GPT-5 mini")))),
            result,
        )
    }

    private fun instance(
        id: String,
        default: String,
        options: List<Pair<String, String>>,
        efforts: List<String>? = null,
        available: Boolean = true,
    ) = Instance(
        instanceId = id,
        driverKind = id,
        snapshot = ProviderSnapshot(state = if (available) "available" else "unavailable"),
        models = ModelCatalog(defaultModel = default, options = options.map { ModelOption(it.first, it.second) }),
        capabilities = efforts?.let { InstanceCapabilities(effortLevels = it) },
    )
}
