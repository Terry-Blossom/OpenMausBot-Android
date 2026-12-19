package com.openmausbot.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.openmausbot.companion.R
import com.openmausbot.companion.core.PlanCard
import com.openmausbot.companion.core.PlanProgress
import com.openmausbot.companion.core.PlanState
import com.openmausbot.companion.core.PlanStepState
import kotlin.math.roundToInt

private const val PLAN_SHOWN_STEPS = 8

internal fun taskPlanTitle(name: String, isJa: Boolean): String =
    if (isJa) "$name のプラン" else "$name's plan"

internal fun taskPlanChipLabel(state: PlanState, isJa: Boolean): String = when (state) {
    PlanState.RUNNING -> if (isJa) "実行中" else "Running"
    PlanState.COMPLETED -> if (isJa) "完了" else "Done"
    PlanState.FAILED -> if (isJa) "失敗" else "Failed"
    PlanState.STOPPED -> if (isJa) "停止" else "Stopped"
}

internal fun taskPlanStepLabel(state: PlanStepState, isJa: Boolean): String = when (state) {
    PlanStepState.PENDING -> if (isJa) "未着手" else "To do"
    PlanStepState.RUNNING -> if (isJa) "進行中" else "In progress"
    PlanStepState.COMPLETED -> if (isJa) "完了" else "Done"
    PlanStepState.FAILED -> if (isJa) "失敗" else "Failed"
    PlanStepState.STOPPED -> if (isJa) "未完了" else "Not finished"
}

internal fun taskPlanCount(done: Int, total: Int, isJa: Boolean): String =
    if (isJa) "$total ステップ中 $done" else "$done of $total steps"

internal fun taskPlanCompleted(done: Int, total: Int, isJa: Boolean): String =
    if (isJa) "$total ステップ中 $done 完了" else "$done of $total steps completed"

internal fun taskPlanShowAll(total: Int, isJa: Boolean): String =
    if (isJa) "$total ステップをすべて表示" else "Show all $total steps"

internal fun taskPlanShowStepsLabel(isJa: Boolean): String =
    if (isJa) "すべてのステップを表示" else "Show every step"

private enum class MarkKind { PENDING, RUNNING, COMPLETED, FAILED, STOPPED }

@Composable
private fun StateMark(state: MarkKind, size: Dp, label: String? = null) {
    Box(
        modifier = Modifier
            .size(size)
            .then(
                if (label != null) {
                    Modifier.clearAndSetSemantics { contentDescription = label }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        when (state) {
            MarkKind.RUNNING -> CircularProgressIndicator(
                modifier = Modifier.size(size - 2.dp),
                strokeWidth = 1.5.dp,
                color = secondaryTint,
            )
            MarkKind.COMPLETED -> Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = AppColors.status.success,
                modifier = Modifier.size(size),
            )
            MarkKind.FAILED -> Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(size),
            )
            MarkKind.STOPPED -> Icon(
                painter = painterResource(R.drawable.ic_block),
                contentDescription = null,
                tint = secondaryTint,
                modifier = Modifier.size(size),
            )
            MarkKind.PENDING -> Box(
                modifier = Modifier
                    .size(size * 0.78f)
                    .border(1.5.dp, secondaryTint, CircleShape),
            )
        }
    }
}

@Composable
private fun PlanStateChip(state: PlanState, isJa: Boolean) {
    val tint = when (state) {
        PlanState.RUNNING -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f)
        PlanState.STOPPED -> secondaryTint.copy(alpha = 0.10f)
        PlanState.FAILED -> MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
        PlanState.COMPLETED -> AppColors.status.success.copy(alpha = 0.12f)
    }
    val mark = when (state) {
        PlanState.RUNNING -> MarkKind.RUNNING
        PlanState.COMPLETED -> MarkKind.COMPLETED
        PlanState.FAILED -> MarkKind.FAILED
        PlanState.STOPPED -> MarkKind.STOPPED
    }
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(tint)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StateMark(mark, 12.dp)
        Text(
            text = taskPlanChipLabel(state, isJa),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun PlanProgressBar(card: PlanCard, isJa: Boolean) {
    val label = if (isJa) "プランの進捗" else "Plan progress"
    val fraction = if (card.total > 0) (card.done.toFloat() / card.total).coerceIn(0f, 1f) else 0f
    val shape = RoundedCornerShape(2.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .height(4.dp)
            .clip(shape)
            .background(secondaryTint.copy(alpha = 0.14f))
            .semantics {
                contentDescription = label
                progressBarRangeInfo = if (card.progress == PlanProgress.DETERMINATE) {
                    ProgressBarRangeInfo(card.done.toFloat(), 0f..card.total.toFloat())
                } else {
                    ProgressBarRangeInfo.Indeterminate
                }
            },
    ) {
        when (card.progress) {
            PlanProgress.DETERMINATE -> Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(AppColors.status.success),
            )
            PlanProgress.INDETERMINATE -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .clip(shape)
                    .background(secondaryTint),
            )
            PlanProgress.NONE -> Unit
        }
    }
}

/**
 * The dedicated plan card, matching the desktop `TaskPlanView`: open while a
 * plan runs, resting as one line once completed (with a toggle to reopen), a
 * state chip, a progress bar with percentage, and the checklist steps.
 */
@Composable
fun TaskPlanCardView(
    title: String,
    card: PlanCard,
    isJa: Boolean,
    modifier: Modifier = Modifier,
) {
    var showAll by remember { mutableStateOf(false) }
    var toggled by remember { mutableStateOf<Boolean?>(null) }
    val done = card.state == PlanState.COMPLETED
    val open = toggled ?: !done
    val shown = if (showAll) card.steps else card.steps.take(PLAN_SHOWN_STEPS)
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 14.dp,
                    end = 8.dp,
                    top = 10.dp,
                    bottom = if (open) 6.dp else 10.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!open) {
                Text(
                    text = taskPlanCount(card.done, card.total, isJa),
                    style = MaterialTheme.typography.bodySmall,
                    color = secondaryTint,
                    maxLines = 1,
                )
            }
            PlanStateChip(card.state, isJa)
            if (done) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { toggled = !open }
                        .semantics {
                            contentDescription = taskPlanShowStepsLabel(isJa)
                            stateDescription = if (open) {
                                if (isJa) "展開済み" else "expanded"
                            } else {
                                if (isJa) "折りたたみ済み" else "collapsed"
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = null,
                        tint = secondaryTint,
                        modifier = Modifier
                            .size(16.dp)
                            .rotate(if (open) 180f else 0f),
                    )
                }
            }
        }
        if (open) {
            if (card.progress == PlanProgress.DETERMINATE && card.total > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = taskPlanCompleted(card.done, card.total, isJa),
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryTint,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${((card.done.toDouble() / card.total) * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryTint,
                    )
                }
            }
            if (card.progress != PlanProgress.NONE) {
                PlanProgressBar(card, isJa)
            }
            if (shown.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    shown.forEach { step ->
                        val label = taskPlanStepLabel(step.state, isJa)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                                StateMark(
                                    state = when (step.state) {
                                        PlanStepState.PENDING -> MarkKind.PENDING
                                        PlanStepState.RUNNING -> MarkKind.RUNNING
                                        PlanStepState.COMPLETED -> MarkKind.COMPLETED
                                        PlanStepState.FAILED -> MarkKind.FAILED
                                        PlanStepState.STOPPED -> MarkKind.STOPPED
                                    },
                                    size = 16.dp,
                                    label = label,
                                )
                            }
                            Text(
                                text = step.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (step.state == PlanStepState.PENDING) {
                                    secondaryTint
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.weight(1f),
                            )
                            if (step.state == PlanStepState.FAILED || step.state == PlanStepState.STOPPED) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = secondaryTint,
                                )
                            }
                        }
                    }
                }
            }
            if (card.steps.size > shown.size) {
                TextButton(
                    onClick = { showAll = true },
                    modifier = Modifier.padding(start = 6.dp, bottom = 2.dp),
                ) {
                    Text(taskPlanShowAll(card.total, isJa))
                }
            }
        }
    }
}
