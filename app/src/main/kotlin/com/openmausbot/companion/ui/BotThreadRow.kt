package com.openmausbot.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmausbot.companion.core.BotTask
import com.openmausbot.companion.core.bylineLabel
import com.openmausbot.companion.core.localizedTitle
import com.openmausbot.companion.core.isClosed
import com.openmausbot.companion.core.isArchived
import com.openmausbot.companion.core.isSnoozed
import com.openmausbot.companion.core.isWaitingOnTeammate
import com.openmausbot.companion.core.isWorking
import com.openmausbot.companion.core.listStamp

/** The quiet status under a title: waiting states are never painted as work.
 * The queued flag is client state the harness reports out-of-band. */
internal fun BotTask.runtimeLabel(queued: Boolean = false, isJa: Boolean = false): String? = when {
    activity == "waiting-on-you" -> if (isJa) "あなたの対応待ち" else "Waiting on you"
    isWaitingOnTeammate -> if (isJa) "チームメイトの対応待ち" else "Waiting on teammate"
    isWorking -> if (isJa) "作業中" else "Working"
    activity == "queued" || queued -> if (isJa) "送信待ち" else "Queued"
    else -> null
}

/** Shared by Home and the thread picker, with status taken from this thread alone. */
@Composable
internal fun BotThreadRow(
    task: BotTask,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    now: Long = System.currentTimeMillis(),
    /** The thread is holding a queued send, from the client's queue state.
     * The harness reports this out-of-band; the activity string never says
     * it, so the row derives it here rather than parsing activity. */
    queued: Boolean = false,
    isJa: Boolean = false,
    hideArchivedByline: Boolean = false,
) {
    val runtime = task.runtimeLabel(queued, isJa)
    val snoozed = task.isSnoozed(now)
    val dimmed = (task.isClosed || task.isArchived || snoozed) && runtime == null && task.unread != true
    val foldedState = when {
        task.isClosed -> if (isJa) "終了" else "Closed"
        task.isArchived -> if (isJa) "アーカイブ" else "Archived"
        snoozed -> if (isJa) "スヌーズ中" else "Snoozed"
        else -> null
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                this.selected = selected
                if (dimmed) foldedState?.let { stateDescription = it }
            }
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val resolvedTitle = if (task.title.isBlank()) {
            if (isJa) "無題" else "Untitled"
        } else {
            task.localizedTitle(isJa)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                text = resolvedTitle,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (task.unread == true) FontWeight.SemiBold else FontWeight.Normal,
                color = if (dimmed) secondaryTint else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (runtime != null || task.unread == true) {
                val showWorkingSpinner = task.isWorking &&
                    task.activity != "waiting-on-you" &&
                    !task.isWaitingOnTeammate
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (runtime != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (showWorkingSpinner) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.6.dp,
                                    color = AppColors.status.success,
                                )
                            }
                            Text(
                                text = runtime,
                                style = MaterialTheme.typography.labelMedium,
                                color = when {
                                    task.activity == "waiting-on-you" -> MaterialTheme.colorScheme.error
                                    task.isWaitingOnTeammate -> secondaryTint
                                    task.activity == "queued" || queued -> secondaryTint
                                    showWorkingSpinner -> AppColors.status.success
                                    else -> MaterialTheme.colorScheme.primary
                                },
                            )
                        }
                    }
                    if (task.unread == true) {
                        Text(
                            if (isJa) "未読" else "Unread",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            val byline = listOfNotNull(
                RelativeStamp.updated(task.listStamp).takeIf { it.isNotEmpty() },
                (if (isJa) "ピン留め" else "Pinned").takeIf { task.pinned == true },
                task.bylineLabel(now, isJa = isJa).takeUnless {
                    hideArchivedByline && it == (if (isJa) "アーカイブ" else "Archived")
                },
            ).joinToString(" · ")
            if (byline.isNotEmpty()) {
                Text(
                    byline,
                    style = MaterialTheme.typography.bodySmall,
                    color = secondaryTint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
