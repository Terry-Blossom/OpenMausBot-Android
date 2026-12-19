package com.openmausbot.companion.ui

import com.openmausbot.companion.core.Chat
import com.openmausbot.companion.core.Message
import com.openmausbot.companion.core.TranscriptRow
import com.openmausbot.companion.core.isUserAuthored

/**
 * Pure rules for the "New messages" divider, ported from PC
 * `src/lib/unread-divider.ts` / `NewMessagesDivider.tsx`.
 */
object UnreadDividerPolicy {
    /** PC `fromPerson`: the person's own line, not a peer-ask incident report. */
    fun fromPerson(message: Message): Boolean = message.isUserAuthored

    /**
     * PC `firstUnreadMessageId`: the first message after the last person line,
     * moved forward to the thread's read cursor when that cursor is newer.
     */
    fun firstUnreadMessageId(messages: List<Message>, lastReadMessageId: String? = null): String? {
        var seen = -1
        for (i in messages.lastIndex downTo 0) {
            if (fromPerson(messages[i])) {
                seen = i
                break
            }
        }
        if (lastReadMessageId != null) {
            val cursor = messages.indexOfFirst { it.id == lastReadMessageId }
            if (cursor > seen) seen = cursor
        }
        return messages.getOrNull(seen + 1)?.id
    }

    /** PC `threadReadCursor`: the active thread's read cursor, if the computer sent one. */
    fun readCursor(chat: Chat): String? = when (chat) {
        is Chat.BotChat -> chat.bot.tasks?.firstOrNull { it.threadId == chat.threadId }?.lastReadMessageId
            ?: chat.bot.lastReadMessageId
        is Chat.RoomChat -> chat.room.tasks?.firstOrNull { it.threadId == chat.threadId }?.lastReadMessageId
            ?: chat.room.lastReadMessageId
    }

    /**
     * PC `threadOpensUnread`: unread on the thread's own task (or the owner record
     * for older payloads), except routine-run executions which never show it.
     */
    fun opensUnread(chat: Chat): Boolean = when (chat) {
        is Chat.BotChat -> {
            val task = chat.bot.tasks?.firstOrNull { it.threadId == chat.threadId }
            if (task?.routineRunId != null) false else task?.unread ?: chat.bot.unread
        }
        is Chat.RoomChat -> {
            val task = chat.room.tasks?.firstOrNull { it.threadId == chat.room.threadId }
            if (task?.routineRunId != null) false else task?.unread ?: chat.room.unread
        }
    }

    /**
     * The transcript row the divider sits before, or null when there is no
     * boundary in what this phone holds. A boundary inside a folded row (an
     * activity run or an assistant turn) puts the divider before that row;
     * hidden receipts that carry the boundary are skipped to the next visible row.
     */
    fun dividerBeforeRow(
        rows: List<TranscriptRow>,
        messages: List<Message>,
        lastReadMessageId: String?,
    ): Int? {
        val boundaryId = firstUnreadMessageId(messages, lastReadMessageId) ?: return null
        val boundaryAt = messages.indexOfFirst { it.id == boundaryId }
        if (boundaryAt < 0) return null
        val positions = messages.withIndex().associate { (i, message) -> message.id to i }
        for ((rowIndex, row) in rows.withIndex()) {
            val covered = when (row) {
                is TranscriptRow.Single -> listOf(row.message.id)
                is TranscriptRow.ActivityRun -> row.items.map { it.id }
                is TranscriptRow.AssistantTurn -> row.items.map { it.id }
            }.mapNotNull { positions[it] }
            if (covered.isNotEmpty() && covered.max() >= boundaryAt) return rowIndex
        }
        return null
    }

    /** The divider row for this chat and transcript, or null when it stays hidden. */
    fun dividerRow(chat: Chat, rows: List<TranscriptRow>, messages: List<Message>): Int? {
        if (!opensUnread(chat)) return null
        return dividerBeforeRow(rows, messages, readCursor(chat))
    }
}

/** LazyColumn item-index arithmetic once an optional divider row joins the transcript. */
object ChatTranscriptIndex {
    fun itemCount(
        transcriptSize: Int,
        headerCount: Int,
        dmEmptyCount: Int,
        hasDivider: Boolean,
        liveCount: Int,
    ): Int = headerCount + dmEmptyCount + transcriptSize + (if (hasDivider) 1 else 0) + liveCount

    /** The LazyColumn index of transcript row [transcriptIndex]. */
    fun itemIndex(
        transcriptIndex: Int,
        headerCount: Int,
        dmEmptyCount: Int,
        dividerIndex: Int?,
    ): Int = headerCount + dmEmptyCount + transcriptIndex +
        (if (dividerIndex != null && dividerIndex <= transcriptIndex) 1 else 0)
}
