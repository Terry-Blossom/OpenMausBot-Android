package com.openmausbot.companion.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.openmausbot.companion.core.Instance
import com.openmausbot.companion.core.ModelCatalog
import com.openmausbot.companion.core.ModelOption
import com.openmausbot.companion.core.ModelSelection
import com.openmausbot.companion.core.ProviderSnapshot
import com.openmausbot.companion.storage.AppLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ModelPickerErrorRenderTest {
    @get:Rule
    val compose = createComposeRule()

    private val deepseek = Instance(
        instanceId = "deepseek",
        driverKind = "deepseek",
        displayName = "DeepSeek",
        snapshot = ProviderSnapshot(state = "available"),
        models = ModelCatalog(
            defaultModel = "deepseek/deepseek-v4.1",
            options = listOf(ModelOption("deepseek/deepseek-v4.1", "DeepSeek V4.1")),
        ),
    )

    @Test
    fun `first load failure ends the spinner and offers a retry`() {
        var retries = 0
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                ModelPickerBody(
                    botBusy = false,
                    savedSelection = ModelSelection("deepseek", "deepseek/deepseek-v4.1"),
                    instances = emptyList(),
                    modelsLoaded = false,
                    modelsError = "engine catalog unavailable",
                    onRetry = { retries += 1 },
                    isJa = false,
                    strings = AppStrings.forLanguage(AppLanguage.EN),
                    onSelect = { _, _ -> },
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithTag("model-picker-error").assertIsDisplayed()
        compose.onNodeWithText("Couldn't load the model list").assertIsDisplayed()
        compose.onNodeWithText("engine catalog unavailable").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithTag("model-picker-loading").fetchSemanticsNodes().isEmpty())

        compose.onNodeWithTag("model-picker-retry").assertIsDisplayed().performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `first load without an error still shows the spinner`() {
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                ModelPickerBody(
                    botBusy = false,
                    savedSelection = ModelSelection("deepseek", "deepseek/deepseek-v4.1"),
                    instances = emptyList(),
                    modelsLoaded = false,
                    isJa = false,
                    strings = AppStrings.forLanguage(AppLanguage.EN),
                    onSelect = { _, _ -> },
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithTag("model-picker-loading").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithTag("model-picker-error").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `a failed refresh keeps the cached list and shows a stale notice with retry`() {
        var retries = 0
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                ModelPickerBody(
                    botBusy = false,
                    savedSelection = ModelSelection("deepseek", "deepseek/deepseek-v4.1"),
                    instances = listOf(deepseek),
                    modelsLoaded = true,
                    modelsError = "engine catalog unavailable",
                    onRetry = { retries += 1 },
                    isJa = false,
                    strings = AppStrings.forLanguage(AppLanguage.EN),
                    onSelect = { _, _ -> },
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithTag("model-picker-list").assertIsDisplayed()
        compose.onNodeWithTag("model-picker-stale-error").assertIsDisplayed()
        compose.onNodeWithText("Couldn't refresh the model list").assertIsDisplayed()

        compose.onNodeWithTag("model-picker-retry").assertIsDisplayed().performClick()
        assertEquals(1, retries)
    }
}
