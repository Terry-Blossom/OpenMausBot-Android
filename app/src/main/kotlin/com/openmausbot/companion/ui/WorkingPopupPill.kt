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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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

private fun stepStateDescription(state: WorkingStepState, isJa: Boolean): String = when (state) {
    WorkingStepState.RUNNING -> if (isJa) "実行中" else "in progress"
    WorkingStepState.DONE -> if (isJa) "完了" else "done"
    WorkingStepState.FAILED -> if (isJa) "失敗" else "failed"
}

private fun singleLinePreview(raw: String): String =
    raw.replace(Regex("\\s+"), " ").trim()

private fun outcomeFirstLine(raw: String): String {
    val first = raw.lineSequence()
        .map { it.trim() }
        .firstOrNull { it.isNotEmpty() }
        .orEmpty()
    return first
        .replace(Regex("^#{1,6}\\s+"), "")
        .replace(Regex("^[-*+]\\s+"), "")
        .replace("**", "")
        .replace("`", "")
        .trim()
}

@Composable
private fun StepStateBadge(
    state: WorkingStepState,
    isJa: Boolean,
) {
    val stateLabel = stepStateDescription(state, isJa)
    Box(
        modifier = Modifier
            .size(18.dp)
            .semantics { contentDescription = stateLabel },
        contentAlignment = Alignment.Center,
    ) {
        when (state) {
            WorkingStepState.DONE -> {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
            WorkingStepState.RUNNING -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    strokeWidth = 1.8.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            WorkingStepState.FAILED -> {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

/**
 * Floating `SkillBurger` pill and expandable card stack directly above the
 * composer, matching the desktop design: overlapping tool-kind circles and a
 * concise `<N> ステップ` label that expand into a stacked card sheet with
 * header, optional input card, individual step cards, tail output, and
 * collapsible outcome preview.
 */
@Composable
fun WorkingPopupPill(
    details: WorkingDetails,
    busy: Boolean,
    isJa: Boolean,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    var expandedStepIds by remember { mutableStateOf(emptySet<String>()) }
    var outcomeExpanded by remember { mutableStateOf(false) }

    val stepCount = details.totalStepCount
    val countLabel = WorkingPresence.stepCountLabel(stepCount, isJa)
    val pillText = if (countLabel.isNotBlank()) countLabel else details.tailLines.lastOrNull().orEmpty()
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
            val headerTitle = details.inputSummary
                ?.let(::singleLinePreview)
                ?.takeIf { it.isNotEmpty() }
                ?: if (isJa) "作業の状況" else "Working steps"
            val subtitleText = if (countLabel.isNotBlank()) {
                countLabel
            } else {
                if (isJa) "作業中" else "In progress"
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 340.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(
                        width = 0.5.dp,
                        color = AppColors.status.hairline.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(20.dp),
                    )
                    .testTag("working-popup-card")
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Centered 3-dot grabber indicator
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 1.dp, bottom = 1.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(3) {
                        Box(
                            modifier = Modifier
                                .size(3.dp)
                                .clip(CircleShape)
                                .background(secondaryTint.copy(alpha = 0.45f)),
                        )
                    }
                }

                // Header row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = headerTitle,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                            ),
                            color = secondaryTint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(26.dp)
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

                // Input card
                val inputText = details.inputSummary?.let(::singleLinePreview)?.takeIf { it.isNotEmpty() }
                if (inputText != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                            .testTag("working-popup-input")
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = if (isJa) "入力" else "Input",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                            ),
                            color = secondaryTint,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .padding(horizontal = 6.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    text = "text",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        lineHeight = 13.sp,
                                    ),
                                    color = secondaryTint,
                                )
                            }
                            Text(
                                text = inputText,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                // Step cards
                if (details.steps.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        details.steps.forEach { step ->
                            val hasDetail = !step.detail.isNullOrBlank()
                            val isStepExpanded = hasDetail && step.id in expandedStepIds
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                    .then(
                                        if (hasDetail) {
                                            Modifier.clickable(role = Role.Button) {
                                                expandedStepIds = if (isStepExpanded) {
                                                    expandedStepIds - step.id
                                                } else {
                                                    expandedStepIds + step.id
                                                }
                                            }
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    StepStateBadge(state = step.state, isJa = isJa)
                                    Icon(
                                        painter = painterResource(workingStepKindIconRes(step.kind)),
                                        contentDescription = null,
                                        tint = secondaryTint,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = step.label,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 13.sp,
                                            lineHeight = 18.sp,
                                        ),
                                        color = if (step.state == WorkingStepState.FAILED) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (hasDetail) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = secondaryTint.copy(alpha = 0.7f),
                                            modifier = Modifier
                                                .size(16.dp)
                                                .rotate(if (isStepExpanded) 90f else 0f),
                                        )
                                    }
                                }
                                if (isStepExpanded && step.detail != null) {
                                    Text(
                                        text = step.detail,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 11.sp,
                                            lineHeight = 15.sp,
                                            fontFamily = FontFamily.Monospace,
                                        ),
                                        color = secondaryTint,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 26.dp, top = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Live monospace tail lines
                if (details.tailLines.isNotEmpty()) {
                    Text(
                        text = details.tailLines.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            fontFamily = FontFamily.Monospace,
                        ),
                        color = secondaryTint,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }

                // Collapsible outcome card
                val outcomeText = details.outcomeSummary?.takeIf { it.isNotBlank() }
                if (outcomeText != null) {
                    val previewLine = outcomeFirstLine(outcomeText)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                            .clickable(role = Role.Button) { outcomeExpanded = !outcomeExpanded }
                            .testTag("working-popup-outcome")
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = secondaryTint,
                                modifier = Modifier
                                    .size(15.dp)
                                    .rotate(if (outcomeExpanded) 90f else 0f),
                            )
                            Text(
                                text = if (outcomeExpanded) {
                                    if (isJa) "結果" else "Result"
                                } else {
                                    val prefix = if (isJa) "結果・" else "Result · "
                                    "$prefix$previewLine"
                                },
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (outcomeExpanded) {
                            Text(
                                text = outcomeText,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 19.dp, top = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        // Collapsed pill: overlapping circular icons + concise "<N> ステップ" label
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
                    contentDescription = if (pillText.isNotBlank()) {
                        "$toggleLabel: $pillText"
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
            if (pillText.isNotBlank()) {
                Text(
                    text = pillText,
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
        }
    }
}
