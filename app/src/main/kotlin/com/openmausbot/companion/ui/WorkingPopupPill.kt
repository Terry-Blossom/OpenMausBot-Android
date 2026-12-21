package com.openmausbot.companion.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.openmausbot.companion.R

/** When the working popup block above the composer is worth showing. */
object WorkingPopupPolicy {
    fun shouldShow(busy: Boolean, details: WorkingDetails): Boolean {
        if (details.steps.isEmpty() && details.tailLines.isEmpty()) return false
        return busy || details.steps.any { it.state == WorkingStepState.RUNNING }
    }
}

@DrawableRes
private fun workingStepKindIconRes(kind: WorkingStepKind): Int = when (kind) {
    WorkingStepKind.SHELL -> R.drawable.ic_terminal
    WorkingStepKind.FILE -> R.drawable.ic_file_text
    WorkingStepKind.BROWSER -> R.drawable.ic_globe
    WorkingStepKind.COMPUTER -> R.drawable.ic_display
    WorkingStepKind.DECIDE -> R.drawable.ic_signpost
    WorkingStepKind.DELEGATE -> R.drawable.ic_users
    WorkingStepKind.AI -> R.drawable.ic_sparkles
}

@Composable
private fun WorkingStepKindIcon(
    kind: WorkingStepKind,
    modifier: Modifier = Modifier,
) {
    val ringColor = MaterialTheme.colorScheme.background
    val fillColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val iconTint = if (kind == WorkingStepKind.AI) {
        MaterialTheme.colorScheme.primary
    } else {
        secondaryTint
    }
    Box(
        modifier = modifier
            .size(24.dp)
            .border(2.dp, ringColor, CircleShape)
            .padding(2.dp)
            .clip(CircleShape)
            .background(fillColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(workingStepKindIconRes(kind)),
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(14.dp),
        )
    }
}

private fun stepStateGlyph(state: WorkingStepState): String = when (state) {
    WorkingStepState.RUNNING -> "●"
    WorkingStepState.DONE -> "✓"
    WorkingStepState.FAILED -> "✕"
}

private fun stepStateDescription(state: WorkingStepState, isJa: Boolean): String = when (state) {
    WorkingStepState.RUNNING -> if (isJa) "実行中" else "in progress"
    WorkingStepState.DONE -> if (isJa) "完了" else "done"
    WorkingStepState.FAILED -> if (isJa) "失敗" else "failed"
}

/**
 * The small floating block directly above the composer, matching the desktop
 * `SkillBurger` pill (`data-burger-pill`) and `NowCard` (`data-now-card`):
 * a flat transparent row with overlapping tool-kind icons, quiet secondary
 * text and the step count, expanding upward into a compact step list
 * (`✓` / `●` / `✕`) plus the monospace tail.
 */
@Composable
fun WorkingPopupPill(
    details: WorkingDetails,
    busy: Boolean,
    isJa: Boolean,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val currentStep = details.steps.lastOrNull { it.state == WorkingStepState.RUNNING }
        ?: details.steps.lastOrNull()
    val currentLabel = currentStep?.label ?: details.tailLines.lastOrNull().orEmpty()
    val stepCount = details.steps.size
    val distinctKinds = remember(details.steps) {
        WorkingSteps.recentDistinctKinds(details.steps, maxCount = 4)
    }
    val hasFailed = !busy && details.steps.any { it.state == WorkingStepState.FAILED }
    val labelColor = if (hasFailed) MaterialTheme.colorScheme.error else secondaryTint
    val pillBackground = if (expanded) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)
    } else {
        Color.Transparent
    }
    val toggleLabel = if (expanded) {
        if (isJa) "作業の詳細を閉じる" else "Hide working details"
    } else {
        if (isJa) "作業の詳細を表示" else "Show working details"
    }
    val pillStateLabel = if (expanded) {
        if (isJa) "展開中" else "Expanded"
    } else {
        if (isJa) "折りたたみ中" else "Collapsed"
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (expanded) {
            Column(
                modifier = Modifier
                    .widthIn(max = 340.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(
                        width = 0.5.dp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                        shape = RoundedCornerShape(14.dp),
                    )
                    .testTag("working-popup-card")
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (isJa) "作業の状況" else "Working steps",
                        style = MaterialTheme.typography.labelMedium,
                        color = secondaryTint,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { expanded = false },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = if (isJa) "閉じる" else "Close",
                            tint = secondaryTint,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    details.steps.forEach { step ->
                        val stateLabel = stepStateDescription(step.state, isJa)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(14.dp)
                                    .height(20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stepStateGlyph(step.state),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 11.sp,
                                        lineHeight = 20.sp,
                                    ),
                                    color = secondaryTint,
                                    modifier = Modifier.semantics {
                                        contentDescription = stateLabel
                                    },
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = step.label,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 13.sp,
                                        lineHeight = 20.sp,
                                    ),
                                    color = if (step.state == WorkingStepState.RUNNING) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        secondaryTint
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                step.detail?.let { detail ->
                                    Text(
                                        text = detail,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 11.sp,
                                            lineHeight = 14.sp,
                                        ),
                                        color = secondaryTint.copy(alpha = 0.8f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
                if (details.tailLines.isNotEmpty()) {
                    Text(
                        text = details.tailLines.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            fontFamily = FontFamily.Monospace,
                        ),
                        color = secondaryTint,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .height(36.dp)
                .clip(CircleShape)
                .background(pillBackground)
                .clickable(
                    role = Role.Button,
                    onClickLabel = toggleLabel,
                ) { expanded = !expanded }
                .semantics {
                    stateDescription = pillStateLabel
                    contentDescription = if (currentLabel.isNotBlank()) {
                        "$toggleLabel: $currentLabel"
                    } else {
                        toggleLabel
                    }
                }
                .testTag("working-popup-pill")
                .padding(start = 10.dp, end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (distinctKinds.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy((-8).dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testTag("working-popup-icons"),
                ) {
                    distinctKinds.forEachIndexed { index, kind ->
                        WorkingStepKindIcon(
                            kind = kind,
                            modifier = Modifier
                                .zIndex(index.toFloat())
                                .testTag("working-popup-icon-${kind.name.lowercase()}"),
                        )
                    }
                }
            }
            if (currentLabel.isNotBlank() || stepCount > 0) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (currentLabel.isNotBlank()) {
                        Text(
                            text = currentLabel,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                            ),
                            color = labelColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 180.dp),
                        )
                    }
                    if (stepCount > 0) {
                        Text(
                            text = WorkingPresence.stepCountLabel(stepCount, isJa),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                            ),
                            color = labelColor,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
