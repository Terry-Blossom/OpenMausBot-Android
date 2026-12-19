package com.openmausbot.companion.ui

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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmausbot.companion.core.HandoffCopy
import com.openmausbot.companion.core.HandoffState
import com.openmausbot.companion.core.HandoffStatus
import com.openmausbot.companion.core.TeammatePopupState

/**
 * The desktop's `chat.teammatesWorking` header status: a quiet capsule under
 * the floating header while the bot's own turn is done and it waits on a
 * dispatched teammate. A chat that is itself busy keeps its working presence.
 */
@Composable
fun TeammatesWorkingChip(
    isJa: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(28.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(Dp.Hairline, AppColors.hairline, CircleShape)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .testTag("teammates-working-chip")
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(12.dp),
            strokeWidth = 1.5.dp,
        )
        Text(
            text = HandoffCopy.teammatesWorking(isJa),
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
            color = secondaryTint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
        HandoffState.CLAIMED, HandoffState.WORKING -> MaterialTheme.colorScheme.primary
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
 * The bottom popup block above the composer while a teammate hand-off is in
 * flight: `A ←→ B 作業中` (or `Waiting on {name}` / `Teammates working` when
 * only the wait is known). Tapping expands the full status plus the done-when
 * criteria when the computer sent them.
 */
@Composable
fun TeammateWorkingPill(
    state: TeammatePopupState,
    isJa: Boolean,
    modifier: Modifier = Modifier,
) {
    var expanded by remember(state.handoff?.id, state.handoff?.state, state.generic, state.doneWhen) {
        mutableStateOf(false)
    }
    val headline = remember(state, isJa) { state.headline(isJa) }
    val details = remember(state, isJa) { state.details(isJa) }
    val canExpand = remember(state, isJa) { state.hasDetails(isJa) } && details.isNotEmpty()

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (expanded && details.isNotEmpty()) {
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
        Row(
            modifier = Modifier
                .height(34.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(Dp.Hairline, AppColors.hairline, CircleShape)
                .then(
                    if (canExpand) {
                        Modifier.clickable(role = Role.Button) { expanded = !expanded }
                    } else {
                        Modifier
                    },
                )
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .testTag("teammate-working-pill")
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(12.dp),
                strokeWidth = 1.5.dp,
            )
            Text(
                text = headline,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 240.dp),
            )
            if (canExpand) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (expanded) {
                        if (isJa) "チームメイトの作業の詳細を閉じる" else "Hide teammate hand-off details"
                    } else {
                        if (isJa) "チームメイトの作業の詳細を表示" else "Show teammate hand-off details"
                    },
                    tint = secondaryTint,
                    modifier = Modifier
                        .size(16.dp)
                        .rotate(if (expanded) 180f else 0f),
                )
            }
        }
    }
}
