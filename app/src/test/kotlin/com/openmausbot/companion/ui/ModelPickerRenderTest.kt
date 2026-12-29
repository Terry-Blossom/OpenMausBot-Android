package com.openmausbot.companion.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.openmausbot.companion.core.Instance
import com.openmausbot.companion.core.InstanceCapabilities
import com.openmausbot.companion.core.ModelCatalog
import com.openmausbot.companion.core.ModelOption
import com.openmausbot.companion.core.ModelSelection
import com.openmausbot.companion.core.ModelVariant
import com.openmausbot.companion.core.PlanUsageProvider
import com.openmausbot.companion.core.PlanUsageReport
import com.openmausbot.companion.core.PlanUsageSlot
import com.openmausbot.companion.core.ProviderSnapshot
import com.openmausbot.companion.storage.AppLanguage
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ModelPickerRenderTest {
    @get:Rule
    val compose = createComposeRule()

    private val deepseek = Instance(
        instanceId = "deepseek",
        driverKind = "deepseek",
        displayName = "DeepSeek",
        snapshot = ProviderSnapshot(state = "available"),
        models = ModelCatalog(
            defaultModel = "deepseek/deepseek-v4.1",
            options = listOf(
                ModelOption("deepseek/deepseek-v4.1", "DeepSeek V4.1"),
                ModelOption("deepseek/deepseek-r2", "DeepSeek R2"),
            ),
        ),
    )

    @Test
    fun `the model field keeps its label separate from the selected model`() {
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                ChoicePicker(
                    label = "Model",
                    choices = listOf(VoiceChoice("test-model", "Test Model", null, true)),
                    selected = "test-model",
                    onSelect = {},
                )
            }
        }
        compose.onNodeWithText("Model").assertIsDisplayed()
        compose.onNodeWithText("Test Model").assertIsDisplayed()
    }

    @Test
    fun `the picker lists full model ids with provider header`() {
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                ModelPickerBody(
                    botBusy = false,
                    savedSelection = ModelSelection("deepseek", "deepseek/deepseek-v4.1"),
                    instances = listOf(deepseek),
                    modelsLoaded = true,
                    isJa = false,
                    strings = AppStrings.forLanguage(AppLanguage.EN),
                    onSelect = { _, _ -> },
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithTag("model-picker-header-deepseek").assertIsDisplayed()
        compose.onNodeWithText("DeepSeek").assertIsDisplayed()
        compose.onNode(
            hasText("deepseek/deepseek-v4.1") and hasAnyAncestor(hasTestTag("model-picker-list")),
        ).assertIsDisplayed()
        compose.onNode(
            hasText("deepseek/deepseek-r2") and hasAnyAncestor(hasTestTag("model-picker-list")),
        ).assertIsDisplayed()
        // The alias is not what the row shows while a picker is open.
        assertTrue(compose.onAllNodesWithText("DeepSeek V4.1").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("DeepSeek R2").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `shows provider usage bars remaining percentages and reset hint when planUsage is provided`() {
        val resetInstant = Instant.parse("2026-12-30T15:30:00Z")
        val codex = Instance(
            instanceId = "codex",
            driverKind = "codex",
            displayName = "Codex",
            snapshot = ProviderSnapshot(state = "available"),
            models = ModelCatalog(
                defaultModel = "gpt-5",
                options = listOf(ModelOption("gpt-5", "GPT-5")),
            ),
        )
        val usage = PlanUsageReport(
            providers = listOf(
                PlanUsageProvider(
                    id = "codex",
                    name = "Codex",
                    driver = "codex",
                    ok = true,
                    fiveHour = PlanUsageSlot(
                        available = true,
                        usedPercent = 28.0,
                        remainingPercent = 72.0,
                        resetsAt = resetInstant.toString(),
                    ),
                    weekly = PlanUsageSlot(
                        available = true,
                        usedPercent = 85.0,
                        remainingPercent = 15.0,
                    ),
                ),
            ),
        )
        val expectedReset = formatUsageResetHint(resetInstant.toString(), isJa = true)!!
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                ModelPickerBody(
                    botBusy = false,
                    savedSelection = ModelSelection("codex", "gpt-5"),
                    instances = listOf(codex),
                    modelsLoaded = true,
                    isJa = true,
                    strings = AppStrings.forLanguage(AppLanguage.JA),
                    onSelect = { _, _ -> },
                    onDismiss = {},
                    planUsage = usage,
                )
            }
        }
        compose.onNodeWithTag("model-picker-current-usage").assertIsDisplayed()
        compose.onNodeWithTag("model-picker-usage-codex").assertIsDisplayed()
        compose.onNode(
            hasText("5時間枠") and hasAnyAncestor(hasTestTag("model-picker-current-usage")),
        ).assertIsDisplayed()
        compose.onNode(
            hasText("残 72%") and hasAnyAncestor(hasTestTag("model-picker-current-usage")),
        ).assertIsDisplayed()
        compose.onNode(
            hasText(expectedReset) and hasAnyAncestor(hasTestTag("model-picker-current-usage")),
        ).assertIsDisplayed()
        compose.onNode(
            hasText("週間枠") and hasAnyAncestor(hasTestTag("model-picker-usage-codex")),
        ).assertIsDisplayed()
        compose.onNode(
            hasText("残 15%") and hasAnyAncestor(hasTestTag("model-picker-usage-codex")),
        ).assertIsDisplayed()
    }

    @Test
    fun `the chat header pill shows the trailing model name and keeps its provider icon`() {
        val scene = WiringScene(language = AppLanguage.EN)
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides scene.environment) {
                CompanionTheme(darkTheme = false) {
                    ModelPickerPill(
                        bot = bot().copy(
                            modelSelection = ModelSelection("deepseek", "deepseek/deepseek-v4.1"),
                        ),
                        onClick = {},
                    )
                }
            }
        }
        compose.onNodeWithText("deepseek-v4.1").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("deepseek/deepseek-v4.1").fetchSemanticsNodes().isEmpty())
        // DeepSeek now renders ic_provider_deepseek.xml instead of the fallback "D" initial.
        assertTrue(compose.onAllNodesWithText("D").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `the chat header pill shows fallback initial for an unknown provider`() {
        val scene = WiringScene(language = AppLanguage.EN)
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides scene.environment) {
                CompanionTheme(darkTheme = false) {
                    ModelPickerPill(
                        bot = bot().copy(
                            modelSelection = ModelSelection("unknown-provider", "unknown/model-x"),
                        ),
                        onClick = {},
                    )
                }
            }
        }
        compose.onNodeWithText("model-x").assertIsDisplayed()
        compose.onNodeWithText("U").assertIsDisplayed()
    }

    @Test
    fun `the chat header pill falls back to Model when the model name is blank`() {
        val scene = WiringScene(language = AppLanguage.EN)
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides scene.environment) {
                CompanionTheme(darkTheme = false) {
                    ModelPickerPill(
                        bot = bot().copy(modelSelection = ModelSelection("deepseek", "")),
                        onClick = {},
                    )
                }
            }
        }
        compose.onNodeWithText("Model").assertIsDisplayed()
    }

    @Test
    fun `the model list scrolls inside a LazyColumn while the header stays fixed`() {
        val manyOptions = (0 until 30).map { i ->
            ModelOption("acme/model-$i", "Model $i")
        }
        val provider = Instance(
            instanceId = "acme",
            driverKind = "acme",
            displayName = "Acme",
            snapshot = ProviderSnapshot(state = "available"),
            models = ModelCatalog(
                defaultModel = "acme/model-0",
                options = manyOptions,
            ),
        )
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                Box(modifier = Modifier.height(360.dp)) {
                    ModelPickerBody(
                        botBusy = false,
                        savedSelection = ModelSelection("acme", "acme/model-0"),
                        instances = listOf(provider),
                        modelsLoaded = true,
                        isJa = false,
                        strings = AppStrings.forLanguage(AppLanguage.EN),
                        onSelect = { _, _ -> },
                        onDismiss = {},
                    )
                }
            }
        }
        compose.onNodeWithText("Model").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).assertIsDisplayed()
        compose.onNode(
            hasText("acme/model-0") and hasAnyAncestor(hasTestTag("model-picker-list")),
        ).assertHeightIsAtLeast(MIN_TOUCH_TARGET)

        compose.onNodeWithTag("model-picker-list").performScrollToNode(hasText("acme/model-29"))
        compose.onNodeWithText("acme/model-29").assertIsDisplayed()
        compose.onNodeWithText("Model").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).assertIsDisplayed()
        compose.onNodeWithTag("model-picker-current-summary").assertIsDisplayed()

        compose.onNode(hasSetTextAction()).performTextInput("model-17")
        compose.onNodeWithText("acme/model-17").assertIsDisplayed()
        assertTrue(
            compose.onAllNodes(
                hasText("acme/model-0") and hasAnyAncestor(hasTestTag("model-picker-list")),
            ).fetchSemanticsNodes().isEmpty(),
        )
        compose.onNode(
            hasText("acme/model-0") and hasAnyAncestor(hasTestTag("model-picker-current-summary")),
        ).assertIsDisplayed()
    }

    @Test
    fun `per-model effort levels show chips and emit effort selection without variant`() {
        val perModel = Instance(
            instanceId = "codex",
            driverKind = "codex",
            displayName = "Codex",
            snapshot = ProviderSnapshot(state = "available"),
            models = ModelCatalog(
                defaultModel = "gpt-5",
                options = listOf(
                    ModelOption("gpt-5", "GPT-5", effortLevels = listOf("low", "medium", "high")),
                    ModelOption("gpt-5-mini", "GPT-5 mini", effortLevels = listOf("low", "medium")),
                ),
            ),
        )
        val emitted = mutableListOf<Pair<ModelSelection, Boolean>>()
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                ModelPickerBody(
                    botBusy = false,
                    savedSelection = ModelSelection("codex", "gpt-5", effort = "medium"),
                    instances = listOf(perModel),
                    modelsLoaded = true,
                    isJa = false,
                    strings = AppStrings.forLanguage(AppLanguage.EN),
                    onSelect = { sel, close -> emitted += sel to close },
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithTag("reasoning-option-high").assertIsDisplayed().performClick()
        assertEquals(listOf(ModelSelection("codex", "gpt-5", effort = "high", variant = null) to false), emitted)

        // Switching to a model that still supports "medium" preserves effort.
        compose.onNodeWithTag("model-picker-list").performScrollToNode(hasText("gpt-5-mini"))
        compose.onNodeWithText("gpt-5-mini").performClick()
        assertEquals(ModelSelection("codex", "gpt-5-mini", effort = "medium", variant = null) to true, emitted.last())
    }

    @Test
    fun `modelVariants provider shows variant chips, emits variant only, and clears variant on model switch`() {
        val antigravity = Instance(
            instanceId = "antigravity",
            driverKind = "antigravity",
            displayName = "Gemini (Antigravity)",
            snapshot = ProviderSnapshot(state = "available"),
            models = ModelCatalog(
                defaultModel = "gemini-4-hydrogen",
                options = listOf(
                    ModelOption(
                        "gemini-4-hydrogen",
                        "Gemini 4 Hydrogen",
                        variants = listOf(ModelVariant("low", "Low"), ModelVariant("xhigh", "X-High")),
                    ),
                    ModelOption(
                        "gemini-3-flash",
                        "Gemini 3 Flash",
                        variants = listOf(ModelVariant("low", "Low"), ModelVariant("xhigh", "X-High")),
                    ),
                ),
            ),
            capabilities = InstanceCapabilities(modelVariants = true),
        )
        val emitted = mutableListOf<Pair<ModelSelection, Boolean>>()
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                ModelPickerBody(
                    botBusy = false,
                    savedSelection = ModelSelection("antigravity", "gemini-4-hydrogen", variant = "low"),
                    instances = listOf(antigravity),
                    modelsLoaded = true,
                    isJa = false,
                    strings = AppStrings.forLanguage(AppLanguage.EN),
                    onSelect = { sel, close -> emitted += sel to close },
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithTag("reasoning-option-xhigh").assertIsDisplayed().performClick()
        val picked = emitted.single()
        assertEquals(ModelSelection("antigravity", "gemini-4-hydrogen", effort = null, variant = "xhigh"), picked.first)
        assertNull(picked.first.effort)
        assertEquals(false, picked.second)

        compose.onNodeWithTag("model-picker-list").performScrollToNode(hasText("gemini-3-flash"))
        compose.onNodeWithText("gemini-3-flash").performClick()
        val switched = emitted.last()
        assertEquals(ModelSelection("antigravity", "gemini-3-flash", effort = null, variant = null), switched.first)
        assertEquals(true, switched.second)
    }

    @Test
    fun `current summary stays visible with model and reasoning when search matches nothing`() {
        val codex = Instance(
            instanceId = "codex",
            driverKind = "codex",
            displayName = "Codex",
            snapshot = ProviderSnapshot(state = "available"),
            models = ModelCatalog(
                defaultModel = "gpt-5",
                options = listOf(ModelOption("gpt-5", "GPT-5", effortLevels = listOf("low", "high"))),
            ),
        )
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                ModelPickerBody(
                    botBusy = false,
                    savedSelection = ModelSelection("codex", "gpt-5", effort = "high"),
                    instances = listOf(codex),
                    modelsLoaded = true,
                    isJa = false,
                    strings = AppStrings.forLanguage(AppLanguage.EN),
                    onSelect = { _, _ -> },
                    onDismiss = {},
                )
            }
        }
        compose.onNode(hasSetTextAction()).performTextInput("no-such-model-xyz")
        compose.onNodeWithText("No matching models").assertIsDisplayed()
        compose.onNodeWithTag("model-picker-current-summary").assertIsDisplayed()
        compose.onNode(
            hasText("gpt-5") and hasAnyAncestor(hasTestTag("model-picker-current-summary")),
        ).assertIsDisplayed()
        compose.onNode(
            hasText("Codex · High") and hasAnyAncestor(hasTestTag("model-picker-current-summary")),
        ).assertIsDisplayed()
    }

    @Test
    fun `excludedKeys omits matching models from the picker list`() {
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                ModelPickerBody(
                    botBusy = false,
                    savedSelection = ModelSelection(),
                    instances = listOf(deepseek),
                    modelsLoaded = true,
                    isJa = false,
                    strings = AppStrings.forLanguage(AppLanguage.EN),
                    onSelect = { _, _ -> },
                    onDismiss = {},
                    title = "Add backup model",
                    showCurrentSummary = false,
                    excludedKeys = setOf(
                        ModelRules.fallbackKey(ModelSelection("deepseek", "deepseek/deepseek-v4.1")),
                    ),
                    allowReasoningOnly = false,
                )
            }
        }
        compose.onNodeWithText("Add backup model").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("deepseek/deepseek-v4.1").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("deepseek/deepseek-r2").assertIsDisplayed()
        assertTrue(compose.onAllNodes(hasTestTag("model-picker-current-summary")).fetchSemanticsNodes().isEmpty())
    }
}
