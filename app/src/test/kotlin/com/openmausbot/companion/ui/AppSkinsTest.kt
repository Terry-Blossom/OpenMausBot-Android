package com.openmausbot.companion.ui

import androidx.compose.ui.graphics.Color
import com.openmausbot.companion.storage.AppSkin
import com.openmausbot.companion.storage.AppThemeMode
import com.openmausbot.companion.storage.BubbleAccent
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Issue #49 Tier 2-7: the four Android skin presets are pinned to the PC
 * app's `[data-skin=…]` token sets and `src/lib/skins.ts` names/taglines, and
 * the mapping from those tokens onto Android's Material/Status roles (plus the
 * bubble-accent tint rule from PC's `.user-bubble-colored`) is checked as pure
 * policy — no Compose runtime, no Android framework.
 */
class AppSkinsTest {

    private fun assertColor(expectedArgb: Long, actual: Color, message: String = "") {
        assertEquals(Color(expectedArgb), actual, message)
    }

    private fun assertColor(expected: Color, actual: Color, message: String = "") {
        assertEquals(expected, actual, message)
    }

    @Test
    fun `presets use the PC skin ids, names and taglines`() {
        assertEquals("midnight", AppSkin.MIDNIGHT.wireValue)
        assertEquals("Midnight", AppSkin.MIDNIGHT.displayName)
        assertEquals("The original. Cool and dark.", AppSkin.MIDNIGHT.tagline)

        assertEquals("daylight", AppSkin.DAYLIGHT.wireValue)
        assertEquals("Daylight", AppSkin.DAYLIGHT.displayName)
        assertEquals("Midnight in reverse. Near-white, ink-black bubbles.", AppSkin.DAYLIGHT.tagline)

        assertEquals("graphite", AppSkin.GRAPHITE.wireValue)
        assertEquals("Graphite", AppSkin.GRAPHITE.displayName)
        assertEquals("Quiet charcoal and softened steel blue.", AppSkin.GRAPHITE.tagline)

        assertEquals("linen", AppSkin.LINEN.wireValue)
        assertEquals("Linen", AppSkin.LINEN.displayName)
        assertEquals("Clean daylight with a restrained navy accent.", AppSkin.LINEN.tagline)

        assertEquals(
            listOf(AppSkin.MIDNIGHT, AppSkin.DAYLIGHT, AppSkin.GRAPHITE, AppSkin.LINEN),
            AppSkins.presets,
        )
        assertNull(AppSkins.palette(AppSkin.DEFAULT), "Default is the existing neutral triple, not a palette")
    }

    @Test
    fun `midnight palette carries the PC CSS tokens`() {
        val p = assertNotNull(AppSkins.palette(AppSkin.MIDNIGHT))
        assertColor(0xFF171717, p.app)
        assertColor(0xFF0E0E0E, p.panel)
        assertColor(0xFF1F1F1F, p.card)
        assertColor(0xFF202020, p.raised)
        assertColor(0xFF2C2C2C, p.raisedHover)
        assertColor(0xFF1F1F1F, p.composer)
        assertColor(0xFF282828, p.control)
        assertColor(0xFF1B1B1B, p.inset)
        assertColor(0xFF383838, p.hairline)
        assertColor(0xFFF5F5F5, p.ink)
        assertColor(0xA8F5F5F5, p.inkSecondary)
        assertColor(0x91F5F5F5, p.inkTertiary)
        assertColor(0xFF1084FE, p.accent)
        assertColor(0xFF459FFE, p.accentBorder)
        assertColor(0xFF7FC0FF, p.accentText)
        assertColor(0xFFFFFFFF, p.accentInk)
        assertColor(0xFF5A5A5A, p.bubbleUser)
        assertColor(0xFFF5F5F5, p.bubbleUserInk)
        assertColor(0xFF38D591, p.success)
        assertColor(0xFF072114, p.successInk)
        assertColor(0xFFFF9800, p.warning)
        assertColor(0xFF171717, p.warningInk)
        assertColor(0xFFFF5667, p.danger)
        assertColor(0xFFFFFFFF, p.dangerInk)
        assertFalse(p.usesAccentPrimary, "Midnight keeps PC's neutral ink primary pill")
    }

    @Test
    fun `daylight palette carries the PC CSS tokens`() {
        val p = assertNotNull(AppSkins.palette(AppSkin.DAYLIGHT))
        assertColor(0xFFFFFFFF, p.app)
        assertColor(0xFFF2F1EE, p.panel)
        assertColor(0xFFEEEDE9, p.card)
        assertColor(0xFFE1E0DB, p.raised)
        assertColor(0xFFD6D5CF, p.raisedHover)
        assertColor(0xFFFFFFFF, p.composer)
        assertColor(0xFFE0DFDA, p.control)
        assertColor(0xFFE6E5E1, p.inset)
        assertColor(0x3D0B0B0C, p.hairline)
        assertColor(0xFF0B0B0C, p.ink)
        assertColor(0xA30B0B0C, p.inkSecondary)
        assertColor(0x990B0B0C, p.inkTertiary)
        assertColor(0xFF126FD4, p.accent)
        assertColor(0xFF1680F3, p.accentBorder)
        assertColor(0xFF0B69CC, p.accentText)
        assertColor(0xFFFFFFFF, p.accentInk)
        assertColor(0xFF0B0B0C, p.bubbleUser)
        assertColor(0xFFFFFFFF, p.bubbleUserInk)
        assertColor(0xFF007A44, p.success)
        assertColor(0xFFFFFFFF, p.successInk)
        assertColor(0xFF9C5B00, p.warning)
        assertColor(0xFFFFFFFF, p.warningInk)
        assertColor(0xFFCD2834, p.danger)
        assertColor(0xFFFFFFFF, p.dangerInk)
        assertFalse(p.usesAccentPrimary, "Daylight keeps PC's neutral ink primary pill")
    }

    @Test
    fun `graphite palette carries the PC CSS tokens`() {
        val p = assertNotNull(AppSkins.palette(AppSkin.GRAPHITE))
        assertColor(0xFF111214, p.app)
        assertColor(0xFF181A1D, p.panel)
        assertColor(0xFF22252A, p.card)
        assertColor(0xFF2A2D32, p.raised)
        assertColor(0xFF353941, p.raisedHover)
        assertColor(0xFF2A2D32, p.composer)
        assertColor(0xFF2A2D32, p.control)
        assertColor(0xFF0D0E10, p.inset)
        assertColor(0xFF3B4048, p.hairline)
        assertColor(0xFFF2F4F7, p.ink)
        assertColor(0xFFB3B8C2, p.inkSecondary)
        assertColor(0xFF9FA4AD, p.inkTertiary)
        assertColor(0xFF4F75A2, p.accent)
        assertColor(0xFF698FBB, p.accentBorder)
        assertColor(0xFF8FB4DF, p.accentText)
        assertColor(0xFFFFFFFF, p.accentInk)
        assertColor(0xFF30343A, p.bubbleUser)
        assertColor(0xFFF2F4F7, p.bubbleUserInk)
        assertColor(0xFF63B58A, p.success)
        assertColor(0xFF101A14, p.successInk)
        assertColor(0xFFD3A150, p.warning)
        assertColor(0xFF111214, p.warningInk)
        assertColor(0xFFDD6B73, p.danger)
        assertColor(0xFF1E0B0E, p.dangerInk)
        assertTrue(p.usesAccentPrimary)
    }

    @Test
    fun `linen palette carries the PC CSS tokens`() {
        val p = assertNotNull(AppSkins.palette(AppSkin.LINEN))
        assertColor(0xFFECEFF3, p.app)
        assertColor(0xFFF5F6F8, p.panel)
        assertColor(0xFFFFFFFF, p.card)
        assertColor(0xFFFFFFFF, p.raised)
        assertColor(0xFFE1E6ED, p.raisedHover)
        assertColor(0xFFFFFFFF, p.composer)
        assertColor(0xFFD3D9E1, p.control)
        assertColor(0xFFE6E9EE, p.inset)
        assertColor(0xFFB4BBC5, p.hairline)
        assertColor(0xFF1D2229, p.ink)
        assertColor(0xFF59616C, p.inkSecondary)
        assertColor(0xFF5F6671, p.inkTertiary)
        assertColor(0xFF355F8A, p.accent)
        assertColor(0xFF4978A6, p.accentBorder)
        assertColor(0xFF2C5680, p.accentText)
        assertColor(0xFFFFFFFF, p.accentInk)
        assertColor(0xFFE1E6ED, p.bubbleUser)
        assertColor(0xFF1D2229, p.bubbleUserInk)
        assertColor(0xFF2F704F, p.success)
        assertColor(0xFFFFFFFF, p.successInk)
        assertColor(0xFF765B2B, p.warning)
        assertColor(0xFFFFFFFF, p.warningInk)
        assertColor(0xFFA83D48, p.danger)
        assertColor(0xFFFFFFFF, p.dangerInk)
        assertTrue(p.usesAccentPrimary)
    }

    @Test
    fun `default skin and theme mode keep the existing three-mode behaviour`() {
        // Existing AppThemeMode semantics, untouched.
        assertFalse(AppSkins.isDark(AppThemeMode.SYSTEM, AppSkin.DEFAULT, systemDark = false))
        assertTrue(AppSkins.isDark(AppThemeMode.SYSTEM, AppSkin.DEFAULT, systemDark = true))
        assertFalse(AppSkins.isDark(AppThemeMode.LIGHT, AppSkin.DEFAULT, systemDark = true))
        assertTrue(AppSkins.isDark(AppThemeMode.DARK, AppSkin.DEFAULT, systemDark = false))

        // A chosen skin pins its own light/dark ground regardless of the mode.
        for (mode in AppThemeMode.entries) {
            for (systemDark in listOf(false, true)) {
                assertTrue(AppSkins.isDark(mode, AppSkin.MIDNIGHT, systemDark))
                assertTrue(AppSkins.isDark(mode, AppSkin.GRAPHITE, systemDark))
                assertFalse(AppSkins.isDark(mode, AppSkin.DAYLIGHT, systemDark))
                assertFalse(AppSkins.isDark(mode, AppSkin.LINEN, systemDark))
            }
        }
        assertNull(AppSkins.pinsDark(AppSkin.DEFAULT))
        assertEquals(true, AppSkins.pinsDark(AppSkin.MIDNIGHT))
        assertEquals(false, AppSkins.pinsDark(AppSkin.DAYLIGHT))
    }

    @Test
    fun `default skin resolves to the untouched neutral scheme and status colours`() {
        val dark = AppSkins.colorScheme(AppSkin.DEFAULT, fallbackDark = true)
        assertColor(0xFF121212, dark.background)
        assertColor(0xFFFFFFFF, dark.primary)
        assertColor(0xFF242424, dark.surfaceContainerHigh)
        assertColor(0xFFA8A8AD, dark.onSurfaceVariant)
        assertColor(0xFF1F1F1F, AppSkins.statusColors(AppSkin.DEFAULT, true).bubbleTheirs)
        assertColor(0xFF5A5A5A, AppSkins.statusColors(AppSkin.DEFAULT, true).bubbleMine)
        assertColor(0xFF38D591, AppSkins.statusColors(AppSkin.DEFAULT, true).success)

        val light = AppSkins.colorScheme(AppSkin.DEFAULT, fallbackDark = false)
        assertColor(0xFFFCFCFC, light.background)
        assertColor(0xFF1C1C1C, light.primary)
        assertColor(0xFFEFEFEF, AppSkins.statusColors(AppSkin.DEFAULT, false).bubbleTheirs)
        assertColor(0xFF1C1C1C, AppSkins.statusColors(AppSkin.DEFAULT, false).bubbleMine)
        assertColor(0xFFFCFCFC, AppSkins.statusColors(AppSkin.DEFAULT, false).bubbleMineText)
        assertColor(0xFF007A44, AppSkins.statusColors(AppSkin.DEFAULT, false).success)
    }

    @Test
    fun `skin tokens map onto the Material roles the app draws from`() {
        for (skin in AppSkins.presets) {
            val p = assertNotNull(AppSkins.palette(skin), "palette for $skin")
            val dark = assertNotNull(AppSkins.pinsDark(skin), "skin pins a mode: $skin")
            // Deliberately pass the opposite fallback: the pinned skin must win.
            val scheme = AppSkins.colorScheme(skin, fallbackDark = !dark)
            val status = AppSkins.statusColors(skin, fallbackDark = !dark)

            assertColor(p.app, scheme.background, "$skin background")
            assertColor(p.app, scheme.surface, "$skin surface")
            assertColor(p.ink, scheme.onBackground, "$skin onBackground")
            assertColor(p.ink, scheme.onSurface, "$skin onSurface")
            assertColor(p.panel, scheme.surfaceContainerLow, "$skin surfaceContainerLow")
            assertColor(p.card, scheme.surfaceContainer, "$skin surfaceContainer")
            assertColor(p.composer, scheme.surfaceContainerHigh, "$skin surfaceContainerHigh")
            assertColor(p.control, scheme.surfaceContainerHighest, "$skin surfaceContainerHighest")
            assertColor(p.inset, scheme.surfaceContainerLowest, "$skin surfaceContainerLowest")
            assertColor(p.inset, scheme.surfaceVariant, "$skin surfaceVariant")
            assertColor(p.inkSecondary, scheme.onSurfaceVariant, "$skin onSurfaceVariant")
            assertColor(p.inkTertiary, scheme.outline, "$skin outline")
            assertColor(p.hairline, scheme.outlineVariant, "$skin outlineVariant")
            assertColor(p.app, scheme.surfaceTint, "$skin surfaceTint")
            assertColor(p.composer, scheme.surfaceBright, "$skin surfaceBright")
            assertColor(p.panel, scheme.surfaceDim, "$skin surfaceDim")
            assertColor(p.danger, scheme.error, "$skin error")
            assertColor(p.dangerInk, scheme.onError, "$skin onError")
            assertColor(p.accentText, scheme.tertiary, "$skin tertiary")

            val expectedPrimary = if (p.usesAccentPrimary) p.accentText else p.ink
            val expectedPrimaryContainer = if (p.usesAccentPrimary) p.accent else p.control
            val expectedOnPrimaryContainer = if (p.usesAccentPrimary) p.accentInk else p.ink
            assertColor(expectedPrimary, scheme.primary, "$skin primary")
            assertColor(expectedPrimaryContainer, scheme.primaryContainer, "$skin primaryContainer")
            assertColor(expectedOnPrimaryContainer, scheme.onPrimaryContainer, "$skin onPrimaryContainer")

            assertColor(p.success, status.success, "$skin success")
            assertColor(p.successInk, status.onSuccess, "$skin onSuccess")
            assertColor(p.warning, status.warning, "$skin warning")
            assertColor(p.warningInk, status.onWarning, "$skin onWarning")
            assertColor(p.accentText, status.info, "$skin info")
            assertColor(p.hairline, status.hairline, "$skin hairline")
            assertColor(p.bubbleUser, status.bubbleMine, "$skin bubbleMine")
            assertColor(p.bubbleUserInk, status.bubbleMineText, "$skin bubbleMineText")
            assertColor(p.card, status.bubbleTheirs, "$skin bubbleTheirs")
        }
    }

    @Test
    fun `every skin keeps body text, bubbles and primary actions at AA`() {
        for (skin in AppSkins.presets) {
            val p = assertNotNull(AppSkins.palette(skin))
            val scheme = AppSkins.colorScheme(skin, fallbackDark = false)
            val label = "skin=$skin"
            assertTrue(AppSkins.contrast(p.ink, p.app) >= 4.5f, "$label text on app")
            assertTrue(AppSkins.contrast(p.ink, p.panel) >= 4.5f, "$label text on panel")
            assertTrue(AppSkins.contrast(p.ink, p.card) >= 4.5f, "$label text on card")
            assertTrue(AppSkins.contrast(p.ink, p.composer) >= 4.5f, "$label text on composer")
            assertTrue(AppSkins.contrast(p.ink, p.control) >= 4.5f, "$label text on control")
            assertTrue(AppSkins.contrast(p.bubbleUserInk, p.bubbleUser) >= 4.5f, "$label user bubble text")
            assertTrue(AppSkins.contrast(p.accentText, p.app) >= 4.5f, "$label accent text")
            assertTrue(AppSkins.contrast(scheme.onPrimary, scheme.primary) >= 4.5f, "$label primary button")
            assertTrue(
                AppSkins.contrast(scheme.onPrimaryContainer, scheme.primaryContainer) >= 4.5f,
                "$label selected chip",
            )
            assertTrue(AppSkins.contrast(p.warningInk, p.warning) >= 4.5f, "$label warning ink")
            if (skin == AppSkin.MIDNIGHT) {
                // PC styles.css documents Midnight's upstream gap: white on the
                // #ff5667 danger fill measures ~3.3:1 and is preserved so the
                // original skin stays the original. Everything else clears AA.
                assertTrue(AppSkins.contrast(p.dangerInk, p.danger) >= 3f, "$label documented danger gap")
            } else {
                assertTrue(AppSkins.contrast(p.dangerInk, p.danger) >= 4.5f, "$label danger ink")
            }
            assertTrue(AppSkins.contrast(p.successInk, p.success) >= 4.5f, "$label success ink")
        }
    }

    @Test
    fun `bubble accent is the PC tint of the hue over the thread surface`() {
        assertEquals(0.20f, BubbleAccents.LIGHT_TINT)
        assertEquals(0.26f, BubbleAccents.DARK_TINT)
        assertNull(BubbleAccents.hue(BubbleAccent.DEFAULT))
        assertNull(BubbleAccents.fill(BubbleAccent.DEFAULT, Color.White, dark = false))

        // PC: color-mix(in srgb, var(--bubble-hue) 20%, var(--color-app)) on light.
        // Daylight ground #ffffff + identity-blue #377fe6 at 20%:
        //   R 255+(55-255)*0.2 = 215, G 255+(127-255)*0.2 = 229.4, B 255+(230-255)*0.2 = 250.
        val blueOnDaylight = assertNotNull(
            BubbleAccents.fill(BubbleAccent.BLUE, Color(0xFFFFFFFF), dark = false),
        )
        assertTrue(abs(blueOnDaylight.red - 215f / 255f) < 0.005f, "R=${blueOnDaylight.red}")
        assertTrue(abs(blueOnDaylight.green - 229.4f / 255f) < 0.005f, "G=${blueOnDaylight.green}")
        assertTrue(abs(blueOnDaylight.blue - 250f / 255f) < 0.005f, "B=${blueOnDaylight.blue}")

        // PC dark: 26% of the hue over Midnight's #171717, green #009957:
        //   R 23*.74 = 17.02, G 23*.74 + 153*.26 = 56.8, B 23*.74 + 87*.26 = 39.64.
        val greenOnMidnight = assertNotNull(
            BubbleAccents.fill(BubbleAccent.GREEN, Color(0xFF171717), dark = true),
        )
        assertTrue(abs(greenOnMidnight.red - 17.02f / 255f) < 0.01f, "R=${greenOnMidnight.red}")
        assertTrue(abs(greenOnMidnight.green - 56.8f / 255f) < 0.01f, "G=${greenOnMidnight.green}")
        assertTrue(abs(greenOnMidnight.blue - 39.64f / 255f) < 0.01f, "B=${greenOnMidnight.blue}")

        assertEquals(
            listOf(
                BubbleAccent.DEFAULT,
                BubbleAccent.BLUE,
                BubbleAccent.GREEN,
                BubbleAccent.PURPLE,
                BubbleAccent.ORANGE,
                BubbleAccent.PINK,
            ),
            BubbleAccent.entries,
        )
        assertEquals(
            listOf(
                Color(0xFF377FE6),
                Color(0xFF009957),
                Color(0xFF8057C8),
                Color(0xFFE78531),
                Color(0xFFD84F8B),
            ),
            listOf(
                BubbleAccent.BLUE,
                BubbleAccent.GREEN,
                BubbleAccent.PURPLE,
                BubbleAccent.ORANGE,
                BubbleAccent.PINK,
            ).map { assertNotNull(BubbleAccents.hue(it)) },
        )
    }

    @Test
    fun `bubble accents clear AA on every skin and leave bot bubbles alone`() {
        val cases: List<Pair<AppSkin, Boolean>> = buildList {
            add(AppSkin.DEFAULT to false)
            add(AppSkin.DEFAULT to true)
            for (skin in AppSkins.presets) add(skin to assertNotNull(AppSkins.pinsDark(skin)))
        }
        for ((skin, fallbackDark) in cases) {
            val dark = AppSkins.resolveDark(fallbackDark, skin)
            val scheme = AppSkins.colorScheme(skin, fallbackDark)
            val base = AppSkins.statusColors(skin, fallbackDark)
            val label = "skin=$skin dark=$dark"

            val untouched = BubbleAccents.apply(
                base, BubbleAccent.DEFAULT, scheme.background, scheme.onSurface, dark,
            )
            assertEquals(base, untouched, "$label default accent must not alter bubbles")

            for (accent in BubbleAccent.entries.filter { it != BubbleAccent.DEFAULT }) {
                val expectedFill = AppSkins.mix(
                    scheme.background,
                    assertNotNull(BubbleAccents.hue(accent)),
                    BubbleAccents.tintFor(dark),
                )
                val fill = assertNotNull(BubbleAccents.fill(accent, scheme.background, dark))
                assertEquals(expectedFill, fill, "$label $accent fill")
                assertNotEquals(scheme.background, fill, "$label $accent must stand off the page")
                assertNotEquals(base.bubbleTheirs, fill, "$label $accent must differ from the bot bubble")
                assertTrue(
                    AppSkins.contrast(fill, scheme.onSurface) >= 4.5f,
                    "$label $accent contrast=${AppSkins.contrast(fill, scheme.onSurface)}",
                )
                val applied = BubbleAccents.apply(base, accent, scheme.background, scheme.onSurface, dark)
                assertEquals(fill, applied.bubbleMine, "$label $accent bubbleMine")
                assertEquals(scheme.onSurface, applied.bubbleMineText, "$label $accent bubble ink")
                assertEquals(base.bubbleTheirs, applied.bubbleTheirs, "$label $accent must not tint bot bubbles")
            }
        }
    }
}
