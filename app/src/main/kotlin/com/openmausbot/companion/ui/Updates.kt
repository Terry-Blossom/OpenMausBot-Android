package com.openmausbot.companion.ui

import androidx.compose.runtime.Immutable
import com.openmausbot.companion.core.Chat
import com.openmausbot.companion.core.CompanionState
import com.openmausbot.companion.core.Message
import com.openmausbot.companion.core.OptionCard
import com.openmausbot.companion.core.PendingApproval
import com.openmausbot.companion.core.ThreadRuntimeStatus
import com.openmausbot.companion.core.forTask
import com.openmausbot.companion.core.takeLastCharacters
import com.openmausbot.companion.core.visibleTasks

/**
 * What the Updates pill shows: only the chats doing something — the port of
 * `ios/App/Updates.swift`.
 *
 * Three kinds, in the order a person cares about them — a bot that has stopped
 * and needs an answer, a bot mid-turn, and a bot that finished with something you
 * have not read. A bot that is idle and read is not an update and never appears
 * here; that is what the roster below is for.
 */
internal enum class UpdateKind { NEEDS_YOU, WORKING, TO_REVIEW }

@Immutable
internal data class ChatUpdate(
    val chat: Chat,
    val kind: UpdateKind,
    /** One line under the name — the question, what it is doing, or what it said. */
    val line: String,
    /** The card to answer, when [kind] is [UpdateKind.NEEDS_YOU]. */
    val card: OptionCard? = null,
    /** The backing approval message, when [kind] is [UpdateKind.NEEDS_YOU]. */
    val message: Message? = null,
) {
    val id: String get() = chat.conversationId
}

internal val CompanionState.updates: List<ChatUpdate>
    get() = updates(pendingApprovals, isJa = false)

/**
 * The same derivation for a caller that already holds the pending approvals.
 * [CompanionState.pendingApprovals] walks every thread's visible transcript, and
 * the roster reads it for its own rows on the frame it draws the pill.
 */
internal fun CompanionState.updates(pending: List<PendingApproval>, isJa: Boolean = false): List<ChatUpdate> {
    val out = mutableListOf<ChatUpdate>()
    val seen = mutableSetOf<String>()

    // Newest approval first, one per conversation: the pill headlines the most recent
    // thing that stopped, and the sheet lists the rest.
    for (approval in pending) {
        val chat = ThreadResolution.chatOrNull(this, approval.threadId) ?: continue
        if (!seen.add(chat.conversationId)) continue
        val card = approval.message.card
        // iOS writes `card?.subtitle ?? card?.title ?? ""`, where `subtitle` is
        // not optional — so the title arm is reachable only for a null card, and
        // an empty subtitle stays empty rather than falling back to the title.
        out += ChatUpdate(chat, UpdateKind.NEEDS_YOU, card?.subtitle.orEmpty(), card, approval.message)
    }

    for (bot in bots) {
        if (bot.hidden == true) continue
        // Old desktops expose only the selected conversation. New desktops
        // expose each task's own runtime flags, including active siblings.
        val conversations = if (bot.tasks == null) listOf(bot)
            else bot.visibleTasks.mapNotNull { bot.forTask(it.threadId) }
        for (conversation in conversations) {
            val chat = Chat.BotChat(conversation)
            if (!seen.add(chat.conversationId)) continue
            val held = pendingQueued[conversation.threadId]?.size ?: 0
            when {
                conversation.activity == "waiting-on-you" ->
                    out += ChatUpdate(
                        chat,
                        UpdateKind.NEEDS_YOU,
                        if (isJa) "返信待ち" else "Waiting on you",
                    )
                held > 0 ->
                    out += ChatUpdate(
                        chat, UpdateKind.WORKING,
                        if (isJa) {
                            if (held == 1) "待機中 — 空き枠を待っています" else "${held} 件のメッセージが待機中"
                        } else {
                            if (held == 1) "Queued — waiting for an available slot" else "$held messages queued"
                        },
                    )
                conversation.busy == true -> {
                    val waitingOnTeammate = conversation.waitingOnTeammate == true ||
                        conversation.waitingForTeammates == true
                    out += ChatUpdate(
                        chat,
                        UpdateKind.WORKING,
                        workingLine(chat.threadId, conversation.activity, waitingOnTeammate, isJa),
                    )
                }
                conversation.unread ->
                    out += ChatUpdate(chat, UpdateKind.TO_REVIEW, lastLine(chat.threadId, isJa))
            }
        }
    }

        for (room in rooms) {
            val chat = Chat.RoomChat(room)
            if (chat.conversationId in seen) continue
            val held = pendingQueued[room.threadId]?.size ?: 0
            when {
                held > 0 -> {
                    seen += chat.conversationId
                    out += ChatUpdate(
                        chat, UpdateKind.WORKING,
                        if (isJa) {
                            if (held == 1) "待機中 — 空き枠を待っています" else "${held} 件のメッセージが待機中"
                        } else {
                            if (held == 1) "Queued — waiting for an available slot" else "$held messages queued"
                        },
                    )
                }
                room.busyBotId != null -> {
                seen += chat.conversationId
                val busyBot = bots.firstOrNull { it.id == room.busyBotId }
                val waitingOnTeammate = busyBot != null && (
                    busyBot.waitingOnTeammate == true || busyBot.waitingForTeammates == true
                    )
                out += ChatUpdate(
                    chat,
                    UpdateKind.WORKING,
                    workingLine(room.threadId, busyBot?.activity, waitingOnTeammate, isJa),
                )
            }
            room.unread -> {
                seen += chat.conversationId
                out += ChatUpdate(chat, UpdateKind.TO_REVIEW, lastLine(room.threadId, isJa))
            }
        }
    }

    // Stable, so what each pass appended survives the grouping: approvals newest
    // first, then bots and rooms in fleet order.
    return out.sortedBy(ChatUpdate::kind)
}

private fun CompanionState.workingLine(
    threadId: String,
    botActivity: String?,
    waitingOnTeammate: Boolean,
    isJa: Boolean,
): String {
    val live = streaming[threadId]
    if (!live.isNullOrEmpty()) return live.takeLastCharacters(STREAM_TAIL).replace('\n', ' ')
    val last = visibleTranscript(threadId).lastOrNull()
    val runtimeStatus = threadStatuses[threadId] ?: if (last?.kind == Message.Kind.ACTIVITY) {
        last.tool?.let { tool ->
            ThreadRuntimeStatus(
                activity = tool.step?.activity,
                tool = tool.name,
                file = tool.step?.file,
                target = tool.step?.target,
                detail = tool.step?.detail,
            )
        }
    } else {
        null
    }
    return WorkingSteps.formatLiveActivity(
        activity = botActivity,
        waitingOnTeammate = waitingOnTeammate,
        runtimeStatus = runtimeStatus,
        phraseIndex = 0,
        isJa = isJa,
    )
}

private fun CompanionState.lastLine(threadId: String, isJa: Boolean): String {
    val last = visibleTranscript(threadId).lastOrNull() ?: return ""
    return when (last.kind) {
        Message.Kind.TEXT, Message.Kind.UNKNOWN -> last.text.orEmpty()
        Message.Kind.OPTIONS -> last.card?.title.orEmpty()
        Message.Kind.ACTIVITY -> last.tool?.name.orEmpty()
        Message.Kind.SCREEN -> if (isJa) "スクリーンショット" else "Screenshot"
        Message.Kind.DIGEST -> ""
        Message.Kind.COMPACTION -> last.compaction?.chipText ?: last.text.orEmpty()
        Message.Kind.WIDGET -> last.text?.takeIf { it.isNotBlank() }
            ?: last.widget?.settled?.label?.takeIf { it.isNotBlank() }
            ?: if (isJa) "インタラクティブカード" else "Interactive card"
        Message.Kind.SECRET -> last.secret?.label?.takeIf { it.isNotBlank() }
            ?: last.text.orEmpty()
    }
}

/** How much of a streaming turn the working line carries. */
private const val STREAM_TAIL = 120

/**
 * The words the pill and the sheet put around a derivation, kept out of the
 * composables so they can be pinned without a device.
 */
internal object UpdatesSummary {
    /** At most this many faces stack in the pill. */
    const val MASCOTS = 3

    const val EMPTY_TITLE = "Nothing needs you"
    const val EMPTY_DESCRIPTION =
        "When a bot stops for an answer, is mid-task, or finishes something, it shows up here."

    /** The pill's first line: who, and what they are doing about it. */
    fun headline(updates: List<ChatUpdate>, isJa: Boolean = false): String {
        val first = updates.firstOrNull() ?: return if (isJa) "新着なし" else "All quiet"
        return when (first.kind) {
            UpdateKind.NEEDS_YOU -> if (isJa) "${first.chat.name} が確認待ち" else "${first.chat.name} needs you"
            UpdateKind.WORKING -> if (isJa) "${first.chat.name} が作業中" else "${first.chat.name} is working"
            UpdateKind.TO_REVIEW -> if (isJa) "${first.chat.name} に更新があります" else "${first.chat.name} has an update"
        }
    }

    /**
     * The pill's second line: the one update's own line while it is alone, and
     * how many others there are once it is not.
     */
    fun subline(updates: List<ChatUpdate>, isJa: Boolean = false): String {
        val first = updates.firstOrNull() ?: return if (isJa) "確認が必要な項目はありません" else "Nothing needs you"
        val rest = updates.size - 1
        if (rest == 0) return first.line.ifEmpty { " " }
        return if (isJa) "他 ${rest} 件の更新" else if (rest == 1) "1 more update" else "$rest more updates"
    }

    /** The sheet's header, beside the title. */
    fun count(updates: List<ChatUpdate>, isJa: Boolean = false): String =
        if (updates.isEmpty()) {
            if (isJa) "新着なし" else "All quiet"
        } else {
            if (isJa) "${updates.size} 件が稼働中" else "${updates.size} active"
        }

    fun section(kind: UpdateKind, isJa: Boolean = false): String = when (kind) {
        UpdateKind.NEEDS_YOU -> if (isJa) "要確認" else "Needs you"
        UpdateKind.WORKING -> if (isJa) "作業中" else "Working"
        UpdateKind.TO_REVIEW -> if (isJa) "確認待ち" else "To review"
    }

    /**
     * The heading as the sheet draws it. Uppercased by the invariant rules, which
     * is what Swift's `uppercased()` does — a reader in `tr-TR` must still read
     * WORKING and not WORKİNG.
     */
    fun sectionLabel(kind: UpdateKind): String = section(kind).uppercase()
}
