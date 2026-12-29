package com.openmausbot.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal enum class BotVisualStatus {
    WORKING,
    TEAMMATE,
    COMPLETED,
    NEEDS_ATTENTION,
    IDLE,
}

internal fun botVisualStatus(
    busy: Boolean,
    unread: Boolean,
    needsAttention: Boolean = false,
    waitingOnTeammate: Boolean = false,
): BotVisualStatus = when {
    waitingOnTeammate -> BotVisualStatus.TEAMMATE
    busy -> BotVisualStatus.WORKING
    needsAttention -> BotVisualStatus.NEEDS_ATTENTION
    unread -> BotVisualStatus.COMPLETED
    else -> BotVisualStatus.IDLE
}

@Composable
internal fun BotStatusBadge(
    status: BotVisualStatus,
    size: Dp = 12.dp,
    ringColor: Color? = null,
    modifier: Modifier = Modifier,
) {
    if (status == BotVisualStatus.IDLE) return

    val dotColor = when (status) {
        BotVisualStatus.WORKING -> AppColors.status.success
        BotVisualStatus.TEAMMATE -> AppColors.status.info
        BotVisualStatus.COMPLETED -> AppColors.status.info
        BotVisualStatus.NEEDS_ATTENTION -> AppColors.status.warning
        BotVisualStatus.IDLE -> Color.Transparent
    }

    val ringModifier = if (ringColor != null) {
        modifier
            .size(size)
            .background(ringColor, CircleShape)
            .padding(2.dp)
    } else {
        modifier.size(size)
    }

    Box(
        modifier = ringModifier.background(dotColor, CircleShape),
    )
}
