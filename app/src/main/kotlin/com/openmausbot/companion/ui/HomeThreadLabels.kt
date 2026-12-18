package com.openmausbot.companion.ui

import com.openmausbot.companion.core.Bot
import com.openmausbot.companion.core.BotTask
import com.openmausbot.companion.core.listStamp
import com.openmausbot.companion.core.localizedTitle
import com.openmausbot.companion.core.visibleTasks

enum class HomeThreadStatus { WORKING, WAITING, TEAMMATE, QUEUED, UNREAD, PINNED, IDLE }

data class HomeThreadLabel(
    val task: BotTask,
    val title: String,
    val status: HomeThreadStatus,
)

data class HomeThreadLabelsResult(
    /** Everything to draw beneath the bot row, in order: pinned, running, then recent. */
    val labels: List<HomeThreadLabel>,
    /** Pinned rows, always shown. */
    val pinned: List<HomeThreadLabel>,
    /** Attention rows (working / waiting / teammate / queued / unread), capped at [HomeThreadLabels.RUNNING_LIMIT]. */
    val running: List<HomeThreadLabel>,
    /** Extra attention threads beyond the running cap (`+N running`). */
    val runningMore: Int,
    /** Recent idle threads added when the bot is unfolded (capped at [HomeThreadLabels.ACTIVE_LIMIT]). */
    val recent: List<HomeThreadLabel>,
    /** Extra idle threads beyond the active cap (`N more`). */
    val activeMore: Int,
)

/**
 * The desktop `sidebar-thread-labels.ts` rules, for Android's home roster.
 *
 * Collapsed bots still show pinned threads and anything that needs attention;
 * unfolding adds the most recent idle threads. Running/attention threads are
 * capped at three with a `+N running` remainder, and the recent bucket at four
 * with a `N more` remainder.
 */
object HomeThreadLabels {
    const val RUNNING_LIMIT = 3
    const val ACTIVE_LIMIT = 4

    private val priority = mapOf(
        HomeThreadStatus.WORKING to 0,
        HomeThreadStatus.WAITING to 1,
        HomeThreadStatus.TEAMMATE to 2,
        HomeThreadStatus.QUEUED to 3,
        HomeThreadStatus.UNREAD to 4,
    )

    fun baseStatus(task: BotTask, queuedThreadIds: Set<String>): HomeThreadStatus = when {
        task.busy == true -> HomeThreadStatus.WORKING
        task.activity == "waiting-on-you" -> HomeThreadStatus.WAITING
        task.waitingOnTeammate == true || task.waitingForTeammates == true -> HomeThreadStatus.TEAMMATE
        task.threadId in queuedThreadIds -> HomeThreadStatus.QUEUED
        task.unread == true -> HomeThreadStatus.UNREAD
        else -> HomeThreadStatus.IDLE
    }

    fun extract(
        bot: Bot,
        expanded: Boolean,
        queuedThreadIds: Set<String>,
        isJa: Boolean = false,
    ): HomeThreadLabelsResult {
        val tasks = bot.visibleTasks.filter { it.archivedAt == null }
        fun label(task: BotTask, status: HomeThreadStatus): HomeThreadLabel {
            val title = task.localizedTitle(isJa).trim().ifBlank {
                if (task.threadId == bot.threadId) {
                    if (isJa) "メイン" else "Main"
                } else {
                    if (isJa) "無題のスレッド" else "Untitled thread"
                }
            }
            return HomeThreadLabel(task = task, title = title, status = status)
        }

        val pinned = tasks
            .filter { it.pinned == true }
            .sortedByDescending(BotTask::listStamp)
            .map { task ->
                val base = baseStatus(task, queuedThreadIds)
                label(task, if (base == HomeThreadStatus.IDLE) HomeThreadStatus.PINNED else base)
            }
        val pinnedIds = pinned.mapTo(mutableSetOf()) { it.task.threadId }

        val attention = tasks
            .filter { it.threadId !in pinnedIds }
            .mapNotNull { task ->
                val status = baseStatus(task, queuedThreadIds)
                if (status == HomeThreadStatus.IDLE) return@mapNotNull null
                // The bot row itself opens the main thread, so only a main thread
                // that is actually working earns a label; other states wait for
                // the row or a non-main thread.
                if (task.threadId == bot.threadId && status != HomeThreadStatus.WORKING) {
                    return@mapNotNull null
                }
                label(task, status)
            }
            .sortedWith(
                compareBy<HomeThreadLabel> { priority[it.status] ?: Int.MAX_VALUE }
                    .thenByDescending { it.task.listStamp },
            )
        val running = attention.take(RUNNING_LIMIT)
        val runningMore = (attention.size - running.size).coerceAtLeast(0)

        val attentionIds = attention.mapTo(mutableSetOf()) { it.task.threadId }
        val idle = tasks
            .filter { it.threadId !in pinnedIds && it.threadId !in attentionIds }
            .sortedByDescending(BotTask::listStamp)
        val recentShown = if (expanded) idle.take(ACTIVE_LIMIT) else emptyList()
        val activeMore = if (expanded) (idle.size - recentShown.size).coerceAtLeast(0) else 0
        val recent = recentShown.map { label(it, HomeThreadStatus.IDLE) }

        val labels = buildList {
            addAll(pinned)
            addAll(running)
            addAll(recent)
        }
        return HomeThreadLabelsResult(
            labels = labels,
            pinned = pinned,
            running = running,
            runningMore = runningMore,
            recent = recent,
            activeMore = activeMore,
        )
    }

    /** `+3 running` / `+3 件実行中`. */
    fun runningMoreLabel(count: Int, isJa: Boolean): String =
        if (isJa) "+${count} 件実行中" else "+${count} running"

    /** `他 2 件` / `2 more`. */
    fun activeMoreLabel(count: Int, isJa: Boolean): String =
        if (isJa) "他 ${count} 件" else "$count more"

    fun statusLabel(status: HomeThreadStatus, isJa: Boolean): String? = when (status) {
        HomeThreadStatus.WORKING -> if (isJa) "作業中" else "Working"
        HomeThreadStatus.WAITING -> if (isJa) "対応待ち" else "Waiting on you"
        HomeThreadStatus.TEAMMATE -> if (isJa) "チーム待ち" else "With team"
        HomeThreadStatus.QUEUED -> if (isJa) "キュー中" else "Queued"
        HomeThreadStatus.PINNED -> if (isJa) "ピン留め" else "Pinned"
        HomeThreadStatus.UNREAD, HomeThreadStatus.IDLE -> null
    }
}
