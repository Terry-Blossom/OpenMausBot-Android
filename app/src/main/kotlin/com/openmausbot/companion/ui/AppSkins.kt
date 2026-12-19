package com.openmausbot.companion.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.openmausbot.companion.storage.AppSkin
import com.openmausbot.companion.storage.AppThemeMode
import com.openmausbot.companion.storage.BubbleAccent
import kotlin.math.pow

/*
 * Skin presets ported from the PC app's `src/styles.css` token sets (`[data-skin=…]`)
 * and `src/lib/skins.ts` names/taglines. Android keeps the four reference presets
 * the issue asked for — Midnight, Daylight, Graphite, Linen — instead of all
 * fifteen, and maps their PC tokens onto the Material roles this app already
 * draws from:
 *
 *   --color-app            -> background / surface
 *   --color-panel          -> surfaceContainerLow (settings cards, sidebars)
 *   --color-card           -> surfaceContainer (bot bubble) + StatusColors.bubbleTheirs
 *   --color-composer       -> surfaceContainerHigh (pills, cards, composer)
 *   --color-control        -> surfaceContainerHighest (chips, segmented tracks)
 *   --color-inset          -> surfaceContainerLowest / surfaceVariant
 *   --color-ink            -> onBackground / onSurface
 *   --color-ink-secondary  -> onSurfaceVariant
 *   --color-ink-tertiary   -> outline
 *   --color-hairline       -> outlineVariant + StatusColors.hairline
 *   --color-accent(-text)  -> tertiary / primary on accent-led skins
 *   --color-bubble-user    -> StatusColors.bubbleMine
 *   --color-bubble-user-ink-> StatusColors.bubbleMineText
 *
 * `AppSkin.DEFAULT` is deliberately not a palette: it leaves the existing
 * neutral System/Dark/Light schemes byte-for-byte unchanged, so no stored
 * preference changes meaning for anyone upgrading.
 */

@Immutable
data class SkinPalette(
    val app: Color,
    val panel: Color,
    val card: Color,
    val raised: Color,
    val raisedHover: Color,
    val composer: Color,
    val control: Color,
    val inset: Color,
    val hairline: Color,
    val ink: Color,
    val inkSecondary: Color,
    val inkTertiary: Color,
    val accent: Color,
    val accentBorder: Color,
    val accentText: Color,
    val accentInk: Color,
    val bubbleUser: Color,
    val bubbleUserInk: Color,
    val success: Color,
    val successInk: Color,
    val warning: Color,
    val warningInk: Color,
    val danger: Color,
    val dangerInk: Color,
    /**
     * PC keeps Midnight and Daylight on a neutral ink primary pill
     * (`ui-button-primary` override in `styles.css`); Graphite and Linen lead
     * with their accent instead. Android's `primary` doubles as a text/icon
     * tint, so accent-led skins use the skin's `--color-accent-text` tone there
     * (readable on the ground) and keep the raw accent for `primaryContainer`.
     */
    val usesAccentPrimary: Boolean,
)

internal object AppSkins {
    private fun c(argb: Long): Color = Color(argb)

    /** PC `[data-skin="midnight"]` — the original cool dark skin. */
    private val MidnightPalette = SkinPalette(
        app = c(0xFF171717),
        panel = c(0xFF0E0E0E),
        card = c(0xFF1F1F1F),
        raised = c(0xFF202020),
        raisedHover = c(0xFF2C2C2C),
        composer = c(0xFF1F1F1F),
        control = c(0xFF282828),
        inset = c(0xFF1B1B1B),
        hairline = c(0xFF383838),
        ink = c(0xFFF5F5F5),
        inkSecondary = c(0xA8F5F5F5),
        inkTertiary = c(0x91F5F5F5),
        accent = c(0xFF1084FE),
        accentBorder = c(0xFF459FFE),
        accentText = c(0xFF7FC0FF),
        accentInk = c(0xFFFFFFFF),
        bubbleUser = c(0xFF5A5A5A),
        bubbleUserInk = c(0xFFF5F5F5),
        success = c(0xFF38D591),
        successInk = c(0xFF072114),
        warning = c(0xFFFF9800),
        warningInk = c(0xFF171717),
        danger = c(0xFFFF5667),
        dangerInk = c(0xFFFFFFFF),
        usesAccentPrimary = false,
    )

    /** PC `[data-skin="daylight"]` — Midnight in reverse, warm near-white ground. */
    private val DaylightPalette = SkinPalette(
        app = c(0xFFFFFFFF),
        panel = c(0xFFF2F1EE),
        card = c(0xFFEEEDE9),
        raised = c(0xFFE1E0DB),
        raisedHover = c(0xFFD6D5CF),
        composer = c(0xFFFFFFFF),
        control = c(0xFFE0DFDA),
        inset = c(0xFFE6E5E1),
        hairline = c(0x3D0B0B0C),
        ink = c(0xFF0B0B0C),
        inkSecondary = c(0xA30B0B0C),
        inkTertiary = c(0x990B0B0C),
        accent = c(0xFF126FD4),
        accentBorder = c(0xFF1680F3),
        accentText = c(0xFF0B69CC),
        accentInk = c(0xFFFFFFFF),
        bubbleUser = c(0xFF0B0B0C),
        bubbleUserInk = c(0xFFFFFFFF),
        success = c(0xFF007A44),
        successInk = c(0xFFFFFFFF),
        warning = c(0xFF9C5B00),
        warningInk = c(0xFFFFFFFF),
        danger = c(0xFFCD2834),
        dangerInk = c(0xFFFFFFFF),
        usesAccentPrimary = false,
    )

    /** PC `[data-skin="graphite"]` — quiet charcoal and softened steel blue. */
    private val GraphitePalette = SkinPalette(
        app = c(0xFF111214),
        panel = c(0xFF181A1D),
        card = c(0xFF22252A),
        raised = c(0xFF2A2D32),
        raisedHover = c(0xFF353941),
        composer = c(0xFF2A2D32),
        control = c(0xFF2A2D32),
        inset = c(0xFF0D0E10),
        hairline = c(0xFF3B4048),
        ink = c(0xFFF2F4F7),
        inkSecondary = c(0xFFB3B8C2),
        inkTertiary = c(0xFF9FA4AD),
        accent = c(0xFF4F75A2),
        accentBorder = c(0xFF698FBB),
        accentText = c(0xFF8FB4DF),
        accentInk = c(0xFFFFFFFF),
        bubbleUser = c(0xFF30343A),
        bubbleUserInk = c(0xFFF2F4F7),
        success = c(0xFF63B58A),
        successInk = c(0xFF101A14),
        warning = c(0xFFD3A150),
        warningInk = c(0xFF111214),
        danger = c(0xFFDD6B73),
        dangerInk = c(0xFF1E0B0E),
        usesAccentPrimary = true,
    )

    /** PC `[data-skin="linen"]` — clean daylight with a restrained navy accent. */
    private val LinenPalette = SkinPalette(
        app = c(0xFFECEFF3),
        panel = c(0xFFF5F6F8),
        card = c(0xFFFFFFFF),
        raised = c(0xFFFFFFFF),
        raisedHover = c(0xFFE1E6ED),
        composer = c(0xFFFFFFFF),
        control = c(0xFFD3D9E1),
        inset = c(0xFFE6E9EE),
        hairline = c(0xFFB4BBC5),
        ink = c(0xFF1D2229),
        inkSecondary = c(0xFF59616C),
        inkTertiary = c(0xFF5F6671),
        accent = c(0xFF355F8A),
        accentBorder = c(0xFF4978A6),
        accentText = c(0xFF2C5680),
        accentInk = c(0xFFFFFFFF),
        bubbleUser = c(0xFFE1E6ED),
        bubbleUserInk = c(0xFF1D2229),
        success = c(0xFF2F704F),
        successInk = c(0xFFFFFFFF),
        warning = c(0xFF765B2B),
        warningInk = c(0xFFFFFFFF),
        danger = c(0xFFA83D48),
        dangerInk = c(0xFFFFFFFF),
        usesAccentPrimary = true,
    )

    /** The four PC skin ids Android ships, in picker order. */
    val presets: List<AppSkin> = listOf(AppSkin.MIDNIGHT, AppSkin.DAYLIGHT, AppSkin.GRAPHITE, AppSkin.LINEN)

    fun palette(skin: AppSkin): SkinPalette? = when (skin) {
        AppSkin.DEFAULT -> null
        AppSkin.MIDNIGHT -> MidnightPalette
        AppSkin.DAYLIGHT -> DaylightPalette
        AppSkin.GRAPHITE -> GraphitePalette
        AppSkin.LINEN -> LinenPalette
    }

    /** Whether the skin itself pins dark (DEFAULT defers to the caller's theme). */
    fun pinsDark(skin: AppSkin): Boolean? = when (skin) {
        AppSkin.DEFAULT -> null
        AppSkin.MIDNIGHT, AppSkin.GRAPHITE -> true
        AppSkin.DAYLIGHT, AppSkin.LINEN -> false
    }

    /**
     * A chosen skin supersedes the System/Light/Dark setting; leaving the skin
     * on Default keeps the existing three-mode behaviour exactly.
     */
    fun resolveDark(fallbackDark: Boolean, skin: AppSkin): Boolean = pinsDark(skin) ?: fallbackDark

    /** Root-level resolution from the persisted theme mode + skin. */
    fun isDark(themeMode: AppThemeMode, skin: AppSkin, systemDark: Boolean): Boolean {
        val fallback = when (themeMode) {
            AppThemeMode.SYSTEM -> systemDark
            AppThemeMode.LIGHT -> false
            AppThemeMode.DARK -> true
        }
        return resolveDark(fallback, skin)
    }

    fun colorScheme(skin: AppSkin, fallbackDark: Boolean): ColorScheme {
        val dark = resolveDark(fallbackDark, skin)
        val base = if (dark) NeutralDarkColors else NeutralLightColors
        val palette = palette(skin) ?: return base
        return palette.colorScheme(base, dark)
    }

    fun statusColors(skin: AppSkin, fallbackDark: Boolean): StatusColors {
        val dark = resolveDark(fallbackDark, skin)
        val base = if (dark) DarkStatusColors else LightStatusColors
        val palette = palette(skin) ?: return base
        return palette.statusColors(base, dark)
    }

    fun contrast(a: Color, b: Color): Float {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        val lighter = maxOf(la, lb)
        val darker = minOf(la, lb)
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    /** sRGB relative luminance, 0..1, from a Compose colour's channels. */
    fun relativeLuminance(color: Color): Float {
        fun linear(channel: Float): Float =
            if (channel <= 0.03928f) channel / 12.92f
            else ((channel + 0.055f) / 1.055f).pow(2.4f)
        return 0.2126f * linear(color.red) + 0.7152f * linear(color.green) + 0.0722f * linear(color.blue)
    }

    /**
     * Mix in sRGB, the same space PC's `color-mix(in srgb, …)` uses.
     * [amount] is how much of [to] lands in [from].
     */
    fun mix(from: Color, to: Color, amount: Float): Color {
        val t = amount.coerceIn(0f, 1f)
        return Color(
            red = from.red + (to.red - from.red) * t,
            green = from.green + (to.green - from.green) * t,
            blue = from.blue + (to.blue - from.blue) * t,
            alpha = from.alpha + (to.alpha - from.alpha) * t,
        )
    }

    /** Ink (near-black or white) that clears AA on [fill] for body text. */
    fun readableInk(fill: Color): Color =
        if (relativeLuminance(fill) > 0.30f) Color(0xFF111111) else Color.White
}

private fun SkinPalette.colorScheme(base: ColorScheme, dark: Boolean): ColorScheme {
    val primary = if (usesAccentPrimary) accentText else ink
    val onPrimary = if (usesAccentPrimary) AppSkins.readableInk(accentText) else app
    val primaryContainerColor = if (usesAccentPrimary) accent else control
    val onPrimaryContainerColor = if (usesAccentPrimary) accentInk else ink
    val tertiaryColor = accentText
    val onTertiaryColor = AppSkins.readableInk(accentText)
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainerColor,
        onPrimaryContainer = onPrimaryContainerColor,
        inversePrimary = if (dark) Color.Black else Color.White,
        secondary = inkSecondary,
        onSecondary = if (dark) app else Color.White,
        secondaryContainer = raisedHover,
        onSecondaryContainer = ink,
        tertiary = tertiaryColor,
        onTertiary = onTertiaryColor,
        tertiaryContainer = AppSkins.mix(app, accent, if (dark) 0.30f else 0.15f),
        onTertiaryContainer = ink,
        background = app,
        onBackground = ink,
        surface = app,
        onSurface = ink,
        surfaceVariant = inset,
        onSurfaceVariant = inkSecondary,
        surfaceTint = app,
        inverseSurface = ink,
        inverseOnSurface = app,
        error = danger,
        onError = dangerInk,
        errorContainer = AppSkins.mix(app, danger, if (dark) 0.26f else 0.12f),
        onErrorContainer = ink,
        outline = inkTertiary,
        outlineVariant = hairline,
        scrim = base.scrim,
        surfaceBright = composer,
        surfaceDim = panel,
        surfaceContainerLowest = inset,
        surfaceContainerLow = panel,
        surfaceContainer = card,
        surfaceContainerHigh = composer,
        surfaceContainerHighest = control,
    )
}

private fun SkinPalette.statusColors(base: StatusColors, dark: Boolean): StatusColors {
    val softMix = if (dark) 0.22f else 0.14f
    return base.copy(
        success = success,
        onSuccess = successInk,
        successContainer = AppSkins.mix(app, success, softMix),
        onSuccessContainer = ink,
        warning = warning,
        onWarning = warningInk,
        warningContainer = AppSkins.mix(app, warning, softMix),
        onWarningContainer = ink,
        info = accentText,
        crown = warning,
        hairline = hairline,
        bubbleMine = bubbleUser,
        bubbleMineText = bubbleUserInk,
        bubbleTheirs = card,
    )
}

/**
 * The person's outgoing bubble accent, ported from PC's "color user bubbles"
 * (`src/lib/user-bubble-tone.ts` + `.user-bubble-colored` in `styles.css`):
 * a soft tint of the accent hue mixed into the thread's own surface — 20% on
 * light grounds, 26% on dark ones — under the skin's ordinary ink. The hue
 * values are the PC `identity-*` palette entries.
 *
 * `DEFAULT` leaves the bubble on the skin's `--color-bubble-user` / ink pair,
 * so an untouched install looks exactly as it did before this setting existed.
 */
internal object BubbleAccents {
    const val LIGHT_TINT: Float = 0.20f
    const val DARK_TINT: Float = 0.26f

    fun hue(accent: BubbleAccent): Color? = when (accent) {
        BubbleAccent.DEFAULT -> null
        BubbleAccent.BLUE -> Color(0xFF377FE6)
        BubbleAccent.GREEN -> Color(0xFF009957)
        BubbleAccent.PURPLE -> Color(0xFF8057C8)
        BubbleAccent.ORANGE -> Color(0xFFE78531)
        BubbleAccent.PINK -> Color(0xFFD84F8B)
    }

    fun tintFor(dark: Boolean): Float = if (dark) DARK_TINT else LIGHT_TINT

    /** Null for [BubbleAccent.DEFAULT] — that keeps the skin's own bubble pair. */
    fun fill(accent: BubbleAccent, background: Color, dark: Boolean): Color? =
        hue(accent)?.let { AppSkins.mix(background, it, tintFor(dark)) }

    /**
     * Apply the accent to a resolved set of status colours. Text on the tinted
     * bubble uses the scheme's ink (`onSurface`), which is what PC's
     * `--color-bubble-user-ink: var(--color-ink)` does.
     */
    fun apply(
        status: StatusColors,
        accent: BubbleAccent,
        background: Color,
        ink: Color,
        dark: Boolean,
    ): StatusColors {
        val tinted = fill(accent, background, dark) ?: return status
        return status.copy(bubbleMine = tinted, bubbleMineText = ink)
    }
}
