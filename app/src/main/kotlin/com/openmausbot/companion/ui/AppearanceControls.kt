package com.openmausbot.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.openmausbot.companion.storage.AppSkin
import com.openmausbot.companion.storage.BubbleAccent

/**
 * The Appearance controls for issue #49's Tier 2-7: the four PC skin presets
 * plus the user-bubble accent hue. Kept in their own file so the parallel
 * Settings work on the About section does not collide with them.
 *
 * Both rows are radio groups: the active option carries the `selected`
 * semantics and a visible check/ring, and the whole row/swatch is the touch
 * target (44 dp for the colour swatches).
 */

/** Localized skin name; proper names (Midnight, …) stay as the PC spells them. */
internal fun skinName(skin: AppSkin, isJa: Boolean): String = when (skin) {
    AppSkin.DEFAULT -> if (isJa) "デフォルト" else "Default"
    else -> skin.displayName
}

/** Tagline for the selected skin, translated where it is descriptive. */
internal fun skinTagline(skin: AppSkin, isJa: Boolean): String = when (skin) {
    AppSkin.DEFAULT -> if (isJa) "テーマの設定に従います" else "Follows your theme"
    AppSkin.MIDNIGHT -> if (isJa) "定番のクールなダーク" else skin.tagline
    AppSkin.DAYLIGHT -> if (isJa) "明るく、反転した配色" else skin.tagline
    AppSkin.GRAPHITE -> if (isJa) "落ち着いたチャコールとスチールブルー" else skin.tagline
    AppSkin.LINEN -> if (isJa) "端正なデイライトとネイビーのアクセント" else skin.tagline
}

internal fun bubbleAccentName(accent: BubbleAccent, isJa: Boolean): String = when (accent) {
    BubbleAccent.DEFAULT -> if (isJa) "デフォルト" else "Default"
    BubbleAccent.BLUE -> if (isJa) "ブルー" else "Blue"
    BubbleAccent.GREEN -> if (isJa) "グリーン" else "Green"
    BubbleAccent.PURPLE -> if (isJa) "パープル" else "Purple"
    BubbleAccent.ORANGE -> if (isJa) "オレンジ" else "Orange"
    BubbleAccent.PINK -> if (isJa) "ピンク" else "Pink"
}

@Composable
internal fun SkinSelectorRow(
    skin: AppSkin,
    isJa: Boolean,
    onSelect: (AppSkin) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = if (isJa) "スキン" else "Skin",
            style = MaterialTheme.typography.bodyMedium,
            color = secondaryTint,
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // Default first: the untouched System/Light/Dark look, then the PC
            // quartet in the same order as src/lib/skins.ts.
            (listOf(AppSkin.DEFAULT) + AppSkins.presets).forEach { option ->
                val selected = option == skin
                val shape = RoundedCornerShape(12.dp)
                val contentColor = MaterialTheme.colorScheme.onSurface
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                            else Color.Transparent,
                        )
                        .border(
                            width = if (selected) 1.dp else Dp.Hairline,
                            color = if (selected) MaterialTheme.colorScheme.primary else AppColors.hairline,
                            shape = shape,
                        )
                        .selectable(
                            selected = selected,
                            role = Role.RadioButton,
                            onClick = { onSelect(option) },
                        )
                        .testTag("skin-option-${option.wireValue}")
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SkinSwatch(option)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = skinName(option, isJa),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = contentColor,
                        )
                        if (selected) {
                            Text(
                                text = skinTagline(option, isJa),
                                style = MaterialTheme.typography.bodySmall,
                                color = secondaryTint,
                            )
                        }
                    }
                    if (selected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

/** A tiny window into the preset: its ground, a user-bubble pill and an accent dot. */
@Composable
private fun SkinSwatch(skin: AppSkin) {
    val scheme = MaterialTheme.colorScheme
    val palette = AppSkins.palette(skin)
    val ground: Color = palette?.app ?: scheme.background
    val bubble: Color = palette?.bubbleUser ?: scheme.surfaceContainer
    val accent: Color = palette?.accent ?: scheme.primary
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(shape)
            .background(ground)
            .border(Dp.Hairline, AppColors.hairline, shape),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 16.dp, height = 9.dp)
                    .background(bubble, RoundedCornerShape(5.dp)),
            )
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(accent, CircleShape),
            )
        }
    }
}

@Composable
internal fun BubbleAccentSelectorRow(
    selected: BubbleAccent,
    skin: AppSkin,
    isJa: Boolean,
    onSelect: (BubbleAccent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val background = scheme.background
    // Default preview reflects the skin's own bubble pair, not whatever accent
    // is currently applied — the row is inside that theme, so read it from the
    // palette policy rather than from AppColors.status.bubbleMine.
    val defaultFill = AppSkins.statusColors(skin, dark).bubbleMine
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (isJa) "吹き出しのアクセント色" else "Bubble accent",
                style = MaterialTheme.typography.bodyMedium,
                color = secondaryTint,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = bubbleAccentName(selected, isJa),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurface,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BubbleAccent.entries.forEach { accent ->
                val isSelected = accent == selected
                val fill = BubbleAccents.fill(accent, background, dark) ?: defaultFill
                val label = bubbleAccentName(accent, isJa)
                Box(
                    modifier = Modifier
                        // Share the row evenly so six swatches never overflow a
                        // narrow phone; each keeps a 44 dp touch height.
                        .weight(1f)
                        .height(44.dp)
                        .clip(CircleShape)
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { onSelect(accent) },
                        )
                        .semantics { contentDescription = label }
                        .testTag("bubble-accent-${accent.wireValue}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(fill)
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) scheme.primary else AppColors.hairline,
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = AppSkins.readableInk(fill),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
