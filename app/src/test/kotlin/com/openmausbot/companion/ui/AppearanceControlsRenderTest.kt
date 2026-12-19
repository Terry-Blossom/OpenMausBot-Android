package com.openmausbot.companion.ui

import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.openmausbot.companion.storage.AppSkin
import com.openmausbot.companion.storage.BubbleAccent
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Issue #49 Tier 2-7: the Appearance rows render every choice and report picks. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppearanceControlsRenderTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `skin selector lists default and the four PC presets with the current one selected`() {
        var picked: AppSkin? = null
        compose.setContent {
            CompanionTheme(darkTheme = false, skin = AppSkin.DAYLIGHT) {
                SkinSelectorRow(
                    skin = AppSkin.DAYLIGHT,
                    isJa = false,
                    onSelect = { picked = it },
                )
            }
        }
        compose.waitForIdle()

        for (skin in listOf(AppSkin.DEFAULT) + AppSkins.presets) {
            compose.onNodeWithTag("skin-option-${skin.wireValue}").assertExists()
        }
        compose.onNodeWithTag("skin-option-default").assertIsNotSelected()
        compose.onNodeWithTag("skin-option-daylight").assertIsSelected()
        compose.onNodeWithTag("skin-option-midnight").assertIsNotSelected()
        compose.onNodeWithText("Skin").assertExists()
        compose.onNodeWithText("Default").assertExists()
        compose.onNodeWithText("Midnight").assertExists()
        compose.onNodeWithText("Graphite").assertExists()
        compose.onNodeWithText("Linen").assertExists()
        // The selected preset shows its PC tagline under the name.
        compose.onNodeWithText("Midnight in reverse. Near-white, ink-black bubbles.").assertExists()

        compose.onNodeWithTag("skin-option-graphite").performClick()
        assertEquals(AppSkin.GRAPHITE, picked)
    }

    @Test
    fun `skin selector translates its surrounding labels in Japanese`() {
        var picked: AppSkin? = null
        compose.setContent {
            CompanionTheme(darkTheme = true, skin = AppSkin.MIDNIGHT) {
                SkinSelectorRow(skin = AppSkin.MIDNIGHT, isJa = true, onSelect = { picked = it })
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText("スキン").assertExists()
        compose.onNodeWithText("デフォルト").assertExists()
        compose.onNodeWithText("定番のクールなダーク").assertExists()
        compose.onNodeWithTag("skin-option-default").performClick()
        assertEquals(AppSkin.DEFAULT, picked)
    }

    @Test
    fun `bubble accent selector lists all six choices and reports the chosen hue`() {
        var picked: BubbleAccent? = null
        compose.setContent {
            CompanionTheme(darkTheme = false, skin = AppSkin.DAYLIGHT) {
                BubbleAccentSelectorRow(
                    selected = BubbleAccent.DEFAULT,
                    skin = AppSkin.DAYLIGHT,
                    isJa = false,
                    onSelect = { picked = it },
                )
            }
        }
        compose.waitForIdle()

        for (accent in BubbleAccent.entries) {
            compose.onNodeWithTag("bubble-accent-${accent.wireValue}").assertExists()
        }
        compose.onNodeWithTag("bubble-accent-default").assertIsSelected()
        compose.onNodeWithTag("bubble-accent-blue").assertIsNotSelected()
        compose.onNodeWithText("Bubble accent").assertExists()
        compose.onNodeWithText("Default").assertExists()
        compose.onNodeWithContentDescription("Blue").assertExists()
        compose.onNodeWithContentDescription("Pink").assertExists()

        compose.onNodeWithTag("bubble-accent-green").performClick()
        assertEquals(BubbleAccent.GREEN, picked)
    }

    @Test
    fun `bubble accent selector shows the Japanese label and current choice`() {
        var picked: BubbleAccent? = null
        compose.setContent {
            CompanionTheme(darkTheme = true, skin = AppSkin.DEFAULT) {
                BubbleAccentSelectorRow(
                    selected = BubbleAccent.PINK,
                    skin = AppSkin.DEFAULT,
                    isJa = true,
                    onSelect = { picked = it },
                )
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText("吹き出しのアクセント色").assertExists()
        compose.onNodeWithText("ピンク").assertExists()
        compose.onNodeWithTag("bubble-accent-pink").assertIsSelected()
        compose.onNodeWithContentDescription("オレンジ").assertExists()
        compose.onNodeWithTag("bubble-accent-orange").performClick()
        assertEquals(BubbleAccent.ORANGE, picked)
    }
}
