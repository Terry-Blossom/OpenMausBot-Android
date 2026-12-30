package com.openmausbot.companion.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmausbot.companion.core.Bot
import com.openmausbot.companion.core.HandoffCopy
import com.openmausbot.companion.core.HandoffState
import com.openmausbot.companion.core.HandoffStatus
import com.openmausbot.companion.core.TeammatePopupState
import com.openmausbot.companion.core.isActive

/**
 * Lightweight bidirectional horizontal arrow icon (`⇄`) built with
 * [ImageVector.Builder] so `material-icons-extended` is never added.
 */
internal val ExchangeArrowsIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "ExchangeArrows",
        defaultWidth = 16.dp,
        defaultHeight = 16.dp,
        viewportWidth = 16f,
        viewportHeight = 16f,
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.4f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(2.5f, 5.25f)
            lineTo(13.5f, 5.25f)
            moveTo(10.9f, 2.65f)
            lineTo(13.5f, 5.25f)
            lineTo(10.9f, 7.85f)
        }
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.4f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(13.5f, 10.75f)
            lineTo(2.5f, 10.75f)
            moveTo(5.1f, 8.15f)
            lineTo(2.5f, 10.75f)
            lineTo(5.1f, 13.35f)
        }
    }.build()
}

internal fun resolveExchangeBot(bots: List<Bot>, botId: String?, name: String): Bot? =
    botId?.trim()?.takeIf { it.isNotEmpty() }?.let { id -> bots.firstOrNull { it.id == id } }
        ?: bots.firstOrNull { it.name.trim().equals(name.trim(), ignoreCase = true) }

@Composable
internal fun ExchangeAvatar(
    bot: Bot?,
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
) {
    if (bot != null) {
        BotAvatar(
            bot = bot,
            size = size,
            animated = false,
            modifier = modifier,
        )
    } else {
        val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
        val fontSize = (size.value * 0.5f).coerceAtLeast(9f).sp
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = initial,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = fontSize,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = fontSize,
                ),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
            )
        }
    }
}

/**
 * The hand-off state line on a peer request row: `作業中`, `{name} 待ち`,
 * `完了`, `失敗：{why}`, with the PC `for {name}` suffix when the line names
 * the person it serves.
 */
@Composable
fun HandoffStatusBadge(
    handoff: HandoffStatus,
    modifier: Modifier = Modifier,
    isJa: Boolean = LocalAppStrings.current.isJa,
) {
    val text = remember(handoff, isJa) { HandoffCopy.transcriptBadge(handoff, isJa) } ?: return
    val dot = when (handoff.state) {
        HandoffState.CLAIMED, HandoffState.WORKING -> AppColors.status.success
        HandoffState.WAITING -> AppColors.status.warning
        HandoffState.DONE -> AppColors.status.success
        HandoffState.FAILED -> MaterialTheme.colorScheme.error
        HandoffState.UNKNOWN -> secondaryTint
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(Dp.Hairline, AppColors.hairline, RoundedCornerShape(8.dp))
            .testTag("handoff-badge")
            .padding(horizontal = 8.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dot),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp),
            color = secondaryTint,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Bottom-center teammate exchange pill matching the desktop `BotExchangeLine`:
 * `[Bot A] ⇄ [Bot B] · 作業中…` (or a compact active status label when only one
 * end is known). Settled (`done`/`failed`/`unknown`) and generic states stay
 * hidden so idle waiting lives solely in the bottom-left `WorkingBubble`.
 */
@Composable
fun TeammateWorkingPill(
    state: TeammatePopupState,
    isJa: Boolean,
    modifier: Modifier = Modifier,
    bots: List<Bot> = emptyList(),
    onClick: (() -> Unit)? = null,
) {
    val handoff = state.handoff
    if (state.generic || handoff == null || !handoff.state.isActive) return
    val statusLabel = remember(state, isJa) { state.statusLabel(isJa) } ?: return
    val waitingOn = handoff.waitingOn
    val needsAttention = handoff.state == HandoffState.WAITING &&
        waitingOn?.isPerson == true &&
        waitingOn.name.isBlank()
    val statusColor = if (needsAttention) AppColors.status.warning else secondaryTint

    var expanded by remember(handoff.id, handoff.state, state.doneWhen) {
        mutableStateOf(false)
    }
    val details = remember(state, isJa) { state.details(isJa) }
    val hasDetails = remember(state, isJa) { state.hasDetails(isJa) }
    val canExpand = onClick == null && hasDetails && details.isNotEmpty()
    val isClickable = onClick != null || canExpand

    val requesterName = state.requester?.trim().orEmpty()
    val targetName = state.target?.trim().orEmpty()
    val hasPair = state.hasPair && requesterName.isNotEmpty() && targetName.isNotEmpty()
    val requesterBot = remember(bots, state.requesterBotId, requesterName, hasPair) {
        if (hasPair) resolveExchangeBot(bots, state.requesterBotId, requesterName) else null
    }
    val targetBot = remember(bots, state.targetBotId, targetName, hasPair) {
        if (hasPair) resolveExchangeBot(bots, state.targetBotId, targetName) else null
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (onClick == null && expanded && details.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .widthIn(max = 340.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(Dp.Hairline, AppColors.hairline, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = if (isJa) "チームメイトの作業" else "Teammate hand-off",
                    style = MaterialTheme.typography.labelMedium,
                    color = secondaryTint,
                )
                details.forEach { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 16.sp),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        Surface(
            modifier = Modifier
                .height(32.dp)
                .then(
                    if (isClickable) {
                        Modifier.clickable(role = Role.Button) {
                            if (onClick != null) {
                                onClick()
                            } else {
                                expanded = !expanded
                            }
                        }
                    } else {
                        Modifier
                    },
                )
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .testTag("teammate-working-pill"),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(Dp.Hairline, AppColors.status.hairline),
            shadowElevation = 1.dp,
        ) {
            Row(
                modifier = Modifier.padding(start = 6.dp, end = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (hasPair) {
                    ExchangeAvatar(
                        bot = requesterBot,
                        name = requesterName,
                        modifier = Modifier.testTag("teammate-requester-avatar"),
                    )
                    Text(
                        text = requesterName,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .widthIn(max = 120.dp)
                            .testTag("teammate-requester-name"),
                    )
                    Icon(
                        imageVector = ExchangeArrowsIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(14.dp)
                            .testTag("teammate-exchange-arrow"),
                    )
                    ExchangeAvatar(
                        bot = targetBot,
                        name = targetName,
                        modifier = Modifier.testTag("teammate-target-avatar"),
                    )
                    Text(
                        text = targetName,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .widthIn(max = 120.dp)
                            .testTag("teammate-target-name"),
                    )
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        ),
                        color = statusColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .widthIn(max = 140.dp)
                            .testTag("teammate-exchange-status"),
                    )
                } else {
                    if (needsAttention) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(AppColors.status.warning),
                        )
                    } else {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.5.dp,
                            color = AppColors.status.success,
                        )
                    }
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        ),
                        color = statusColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .widthIn(max = 240.dp)
                            .testTag("teammate-exchange-status"),
                    )
                }
                if (canExpand) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = if (expanded) {
                            if (isJa) "チームメイトの作業の詳細を閉じる" else "Hide teammate hand-off details"
                        } else {
                            if (isJa) "チームメイトの作業の詳細を表示" else "Show teammate hand-off details"
                        },
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(14.dp)
                            .rotate(if (expanded) 180f else 0f),
                    )
                }
            }
        }
    }
}
