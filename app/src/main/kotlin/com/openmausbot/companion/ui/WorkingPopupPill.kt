package com.openmausbot.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** When the working popup block above the composer is worth showing. */
object WorkingPopupPolicy {
    fun shouldShow(busy: Boolean, details: WorkingDetails): Boolean {
        if (details.steps.isEmpty() && details.tailLines.isEmpty()) return false
        return busy || details.steps.any { it.state == WorkingStepState.RUNNING }
    }
}

/**
 * The small floating block directly above the composer, the counterpart of
 * the desktop `BurgerPill` + `NowCard`: a pill with the current step, up to
 * four state dots and the step count, expanding upward into a compact step
 * list (✓ / ● / ✕) plus the monospace tail.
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
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(Dp.Hairline, AppColors.hairline, RoundedCornerShape(14.dp))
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
                details.steps.forEach { step ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                            when (step.state) {
                                WorkingStepState.RUNNING -> CircularProgressIndicator(
                                    modifier = Modifier.size(11.dp),
                                    strokeWidth = 1.5.dp,
                                )
                                WorkingStepState.DONE -> Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = AppColors.status.success,
                                    modifier = Modifier.size(13.dp),
                                )
                                WorkingStepState.FAILED -> Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = step.label,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 16.sp),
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
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 14.sp),
                                    color = secondaryTint.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                if (details.tailLines.isNotEmpty()) {
                    Text(
                        text = details.tailLines.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp,
                            fontFamily = FontFamily.Monospace,
                        ),
                        color = secondaryTint,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                            .padding(8.dp),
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
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.5.dp,
                )
            }
            details.steps.takeLast(4).forEach { step ->
                val dot = when (step.state) {
                    WorkingStepState.RUNNING -> MaterialTheme.colorScheme.primary
                    WorkingStepState.DONE -> AppColors.status.success
                    WorkingStepState.FAILED -> MaterialTheme.colorScheme.error
                }
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dot),
                )
            }
            if (currentLabel.isNotBlank()) {
                Text(
                    text = currentLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 150.dp),
                )
            }
            if (stepCount > 0) {
                Text(
                    text = WorkingPresence.stepCountLabel(stepCount, isJa),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = secondaryTint,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.widthIn(max = 0.dp))
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = if (expanded) {
                    if (isJa) "作業の詳細を閉じる" else "Hide working details"
                } else {
                    if (isJa) "作業の詳細を表示" else "Show working details"
                },
                tint = secondaryTint,
                modifier = Modifier
                    .size(16.dp)
                    .rotate(if (expanded) 180f else 0f),
            )
        }
    }
}
