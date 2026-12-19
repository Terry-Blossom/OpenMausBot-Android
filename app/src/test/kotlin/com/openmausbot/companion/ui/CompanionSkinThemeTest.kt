package com.openmausbot.companion.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import com.openmausbot.companion.storage.AppSkin
import com.openmausbot.companion.storage.BubbleAccent
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Issue #49 Tier 2-7 wiring: CompanionTheme hands a skin's tokens to
 * MaterialTheme and AppColors, and a bubble accent only recolours the user's
 * own bubble. Pinned through the same composition read-back the neutral
 * CompanionThemeTest uses.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CompanionSkinThemeTest {
    @get:Rule
    val compose = createComposeRule()

    private class Seen {
        var background = Color.Unspecified
        var surface = Color.Unspecified
        var onSurface = Color.Unspecified
        var primary = Color.Unspecified
        var primaryContainer = Color.Unspecified
        var onPrimaryContainer = Color.Unspecified
        var surfaceContainer = Color.Unspecified
        var mine = Color.Unspecified
        var mineText = Color.Unspecified
        var theirs = Color.Unspecified
        var success = Color.Unspecified
        var hairline = Color.Unspecified
    }

    private fun render(
        darkTheme: Boolean,
        skin: AppSkin,
        bubbleAccent: BubbleAccent,
    ): Seen {
        val seen = Seen()
        compose.setContent {
            CompanionTheme(darkTheme = darkTheme, skin = skin, bubbleAccent = bubbleAccent) {
                val scheme = MaterialTheme.colorScheme
                seen.background = scheme.background
                seen.surface = scheme.surface
                seen.onSurface = scheme.onSurface
                seen.primary = scheme.primary
                seen.primaryContainer = scheme.primaryContainer
                seen.onPrimaryContainer = scheme.onPrimaryContainer
                seen.surfaceContainer = scheme.surfaceContainer
                seen.mine = BubbleColor.mine
                seen.mineText = BubbleColor.mineText
                seen.theirs = BubbleColor.theirs
                seen.success = AppColors.status.success
                seen.hairline = AppColors.status.hairline
            }
        }
        compose.waitForIdle()
        return seen
    }

    @Test
    fun `midnight supersedes a light theme mode with the PC dark tokens`() {
        val seen = render(darkTheme = false, skin = AppSkin.MIDNIGHT, bubbleAccent = BubbleAccent.DEFAULT)

        assertEquals(Color(0xFF171717), seen.background)
        assertEquals(Color(0xFF171717), seen.surface)
        assertEquals(Color(0xFFF5F5F5), seen.onSurface)
        assertEquals(Color(0xFFF5F5F5), seen.primary)
        assertEquals(Color(0xFF1F1F1F), seen.surfaceContainer)
        assertEquals(Color(0xFF1F1F1F), seen.theirs)
        assertEquals(Color(0xFF5A5A5A), seen.mine)
        assertEquals(Color(0xFFF5F5F5), seen.mineText)
        assertEquals(Color(0xFF38D591), seen.success)
        assertEquals(Color(0xFF383838), seen.hairline)
    }

    @Test
    fun `linen pins its light ground even when dark theme is passed`() {
        val seen = render(darkTheme = true, skin = AppSkin.LINEN, bubbleAccent = BubbleAccent.DEFAULT)

        assertEquals(Color(0xFFECEFF3), seen.background)
        assertEquals(Color(0xFF1D2229), seen.onSurface)
        // Linen leads with its accent; Android uses the readable accent-text tone.
        assertEquals(Color(0xFF2C5680), seen.primary)
        assertEquals(Color(0xFF355F8A), seen.primaryContainer)
        assertEquals(Color(0xFFFFFFFF), seen.onPrimaryContainer)
        assertEquals(Color(0xFFFFFFFF), seen.theirs)
        assertEquals(Color(0xFFE1E6ED), seen.mine)
        assertEquals(Color(0xFF1D2229), seen.mineText)
        assertEquals(Color(0xFF2F704F), seen.success)
        assertEquals(Color(0xFFB4BBC5), seen.hairline)
    }

    @Test
    fun `blue bubble accent tints only the user bubble on daylight`() {
        val seen = render(darkTheme = false, skin = AppSkin.DAYLIGHT, bubbleAccent = BubbleAccent.BLUE)

        val expected = AppSkins.mix(Color(0xFFFFFFFF), Color(0xFF377FE6), BubbleAccents.LIGHT_TINT)
        assertEquals(Color(0xFFFFFFFF), seen.background)
        assertEquals(Color(0xFFEEEDE9), seen.theirs, "the bot bubble stays on the skin card")
        assertEquals(expected, seen.mine)
        assertEquals(Color(0xFF0B0B0C), seen.mineText)
    }

    @Test
    fun `accent on the default skin keeps the neutral chrome and tints on the dark ground`() {
        val seen = render(darkTheme = true, skin = AppSkin.DEFAULT, bubbleAccent = BubbleAccent.GREEN)

        val expected = AppSkins.mix(Color(0xFF121212), Color(0xFF009957), BubbleAccents.DARK_TINT)
        assertEquals(Color(0xFF121212), seen.background)
        assertEquals(Color(0xFFFFFFFF), seen.primary)
        assertEquals(Color(0xFF1F1F1F), seen.theirs)
        assertEquals(expected, seen.mine)
        assertEquals(Color(0xFFF5F5F5), seen.mineText)
    }
}
