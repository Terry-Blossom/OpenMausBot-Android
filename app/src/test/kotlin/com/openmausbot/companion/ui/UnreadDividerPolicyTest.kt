package com.openmausbot.companion.ui

import com.openmausbot.companion.core.BotTask
import com.openmausbot.companion.core.Chat
import com.openmausbot.companion.core.Message
import com.openmausbot.companion.core.PeerAsk
import com.openmausbot.companion.core.TranscriptRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UnreadDividerPolicyTest {

    @Test
    fun `the boundary follows the last person line and never moves back behind the cursor`() {
        val conversation = listOf(
            user("m1"),
            bot("m2"),
            user("m3"),
            bot("m4"),
            bot("m5"),
        )
        // Last person line is m3, so the first unread reply is m4.
        assertEquals("m4", UnreadDividerPolicy.firstUnreadMessageId(conversation))
        // An older cursor cannot pull the boundary back before the last person line.
        assertEquals("m4", UnreadDividerPolicy.firstUnreadMessageId(conversation, lastReadMessageId = "m2"))
        // A cursor newer than the last person line moves the boundary past what was read.
        assertEquals("m5", UnreadDividerPolicy.firstUnreadMessageId(conversation, lastReadMessageId = "m4"))
        assertNull(UnreadDividerPolicy.firstUnreadMessageId(conversation, lastReadMessageId = "m5"))
        // The last message is the person's own: everything after it is already read.
        assertNull(UnreadDividerPolicy.firstUnreadMessageId(conversation.take(3)))
    }

    @Test
    fun `without a person line the divider starts at the first message unless the cursor says otherwise`() {
        val messages = listOf(bot("m1"), bot("m2"), bot("m3"))
        assertEquals("m1", UnreadDividerPolicy.firstUnreadMessageId(messages))
        assertEquals("m2", UnreadDividerPolicy.firstUnreadMessageId(messages, lastReadMessageId = "m1"))
        assertEquals("m3", UnreadDividerPolicy.firstUnreadMessageId(messages, lastReadMessageId = "m2"))
        assertNull(UnreadDividerPolicy.firstUnreadMessageId(messages, lastReadMessageId = "m3"))
        assertNull(UnreadDividerPolicy.firstUnreadMessageId(emptyList()))
    }

    @Test
    fun `a peer ask is another bot's voice and never counts as the person's own line`() {
        val peer = Message(
            "peer",
            Message.Role.USER,
            Message.Kind.TEXT,
            1.0,
            text = "incident",
            peerAsk = PeerAsk(botId = "bot-2", name = "Rio"),
        )
        val messages = listOf(user("m1"), peer, bot("m4"))
        assertFalse(UnreadDividerPolicy.fromPerson(peer))
        assertTrue(UnreadDividerPolicy.fromPerson(user("m1")))
        assertFalse(UnreadDividerPolicy.fromPerson(bot("m4")))
        // If the peer ask counted as a person line the boundary would move to m4.
        assertEquals("peer", UnreadDividerPolicy.firstUnreadMessageId(messages))
    }

    @Test
    fun `an unread task opens the boundary while routine runs never do`() {
        val bot = bot()
        val unreadTask = BotTask(threadId = bot.threadId, unread = true)
        val readTask = BotTask(threadId = bot.threadId, unread = false)
        val routineTask = BotTask(threadId = bot.threadId, unread = true, routineRunId = "run-1")
        assertTrue(UnreadDividerPolicy.opensUnread(Chat.BotChat(bot.copy(unread = true))))
        assertTrue(UnreadDividerPolicy.opensUnread(Chat.BotChat(bot.copy(unread = false, tasks = listOf(unreadTask)))))
        assertFalse(UnreadDividerPolicy.opensUnread(Chat.BotChat(bot.copy(unread = true, tasks = listOf(readTask)))))
        assertFalse(UnreadDividerPolicy.opensUnread(Chat.BotChat(bot.copy(unread = true, tasks = listOf(routineTask)))))
        // Legacy computers omit task unread entirely; the bot flag is the fallback.
        assertTrue(UnreadDividerPolicy.opensUnread(Chat.BotChat(bot.copy(unread = true, tasks = listOf(BotTask(threadId = bot.threadId))))))
    }

    @Test
    fun `room tasks and the room flag follow the same unread rule`() {
        val room = room()
        assertTrue(UnreadDividerPolicy.opensUnread(Chat.RoomChat(room.copy(unread = true))))
        assertTrue(
            UnreadDividerPolicy.opensUnread(
                Chat.RoomChat(room.copy(unread = false, tasks = listOf(BotTask(threadId = room.threadId, unread = true)))),
            ),
        )
        assertFalse(
            UnreadDividerPolicy.opensUnread(
                Chat.RoomChat(
                    room.copy(
                        unread = true,
                        tasks = listOf(BotTask(threadId = room.threadId, unread = true, routineRunId = "run-1")),
                    ),
                ),
            ),
        )
    }

    @Test
    fun `the read cursor comes from the active task and falls back to the owner record`() {
        val bot = bot()
        assertEquals(
            "m4",
            UnreadDividerPolicy.readCursor(
                Chat.BotChat(
                    bot.copy(
                        lastReadMessageId = "m9",
                        tasks = listOf(
                            BotTask(threadId = "other", lastReadMessageId = "m1"),
                            BotTask(threadId = bot.threadId, lastReadMessageId = "m4"),
                        ),
                    ),
                ),
            ),
        )
        assertEquals("m9", UnreadDividerPolicy.readCursor(Chat.BotChat(bot.copy(lastReadMessageId = "m9"))))

        val room = room()
        assertEquals(
            "m5",
            UnreadDividerPolicy.readCursor(
                Chat.RoomChat(
                    room.copy(
                        lastReadMessageId = "m4",
                        tasks = listOf(BotTask(threadId = room.threadId, lastReadMessageId = "m5")),
                    ),
                ),
            ),
        )
        assertEquals("m4", UnreadDividerPolicy.readCursor(Chat.RoomChat(room.copy(lastReadMessageId = "m4"))))
    }

    @Test
    fun `the divider sits before the row holding the boundary, including folded rows`() {
        val messages = listOf(user("m1"), bot("m2"), bot("m3"), bot("m4"))
        val singleRows = messages.map { TranscriptRow.Single(it) }
        assertEquals(1, UnreadDividerPolicy.dividerBeforeRow(singleRows, messages, lastReadMessageId = null))
        assertEquals(3, UnreadDividerPolicy.dividerBeforeRow(singleRows, messages, lastReadMessageId = "m3"))
        assertNull(UnreadDividerPolicy.dividerBeforeRow(singleRows, messages, lastReadMessageId = "m4"))

        // Boundary inside a folded assistant turn puts the divider before that turn.
        val turn = TranscriptRow.AssistantTurn("turn-1", listOf(messages[1], messages[2]), 100.0)
        val folded = listOf(TranscriptRow.Single(messages[0]), turn, TranscriptRow.Single(messages[3]))
        assertEquals(1, UnreadDividerPolicy.dividerBeforeRow(folded, messages, lastReadMessageId = null))
        assertEquals(1, UnreadDividerPolicy.dividerBeforeRow(folded, messages, lastReadMessageId = "m2"))
        assertEquals(2, UnreadDividerPolicy.dividerBeforeRow(folded, messages, lastReadMessageId = "m3"))
    }

    @Test
    fun `a hidden receipt at the boundary hands the divider to the next visible row`() {
        val userMessage = user("m1")
        val hiddenActivity = Message("m2", Message.Role.BOT, Message.Kind.ACTIVITY, 2.0)
        val reply = bot("m3")
        val messages = listOf(userMessage, hiddenActivity, reply)
        // The reduced/hidden transcript fold drops m2; the boundary m2 has no row.
        val visibleRows = listOf(TranscriptRow.Single(userMessage), TranscriptRow.Single(reply))
        assertEquals(1, UnreadDividerPolicy.dividerBeforeRow(visibleRows, messages, lastReadMessageId = null))
    }

    @Test
    fun `dividerRow requires an unread thread with a boundary`() {
        val chat = Chat.BotChat(
            bot().copy(
                unread = true,
                tasks = listOf(BotTask(threadId = bot().threadId, unread = true)),
            ),
        )
        val messages = listOf(user("m1"), bot("m2"))
        val rows = messages.map { TranscriptRow.Single(it) }
        assertEquals(1, UnreadDividerPolicy.dividerRow(chat, rows, messages))
        assertNull(UnreadDividerPolicy.dividerRow(Chat.BotChat(bot()), rows, messages))
        assertNull(UnreadDividerPolicy.dividerRow(chat, rows, listOf(user("m1"))))
    }

    @Test
    fun `lazy item indexes shift only for rows at or after the divider`() {
        // Header slot + three transcript rows + divider before row 1 + live row.
        assertEquals(6, ChatTranscriptIndex.itemCount(transcriptSize = 3, headerCount = 1, dmEmptyCount = 0, hasDivider = true, liveCount = 1))
        assertEquals(5, ChatTranscriptIndex.itemCount(transcriptSize = 3, headerCount = 1, dmEmptyCount = 0, hasDivider = false, liveCount = 1))
        assertEquals(1, ChatTranscriptIndex.itemIndex(0, headerCount = 1, dmEmptyCount = 0, dividerIndex = 1))
        assertEquals(3, ChatTranscriptIndex.itemIndex(1, headerCount = 1, dmEmptyCount = 0, dividerIndex = 1))
        assertEquals(4, ChatTranscriptIndex.itemIndex(2, headerCount = 1, dmEmptyCount = 0, dividerIndex = 1))
        // Divider at the very top pushes every row down; no divider leaves the old mapping.
        assertEquals(2, ChatTranscriptIndex.itemIndex(0, headerCount = 1, dmEmptyCount = 0, dividerIndex = 0))
        assertEquals(1, ChatTranscriptIndex.itemIndex(0, headerCount = 1, dmEmptyCount = 0, dividerIndex = null))
        assertEquals(2, ChatTranscriptIndex.itemIndex(1, headerCount = 1, dmEmptyCount = 0, dividerIndex = null))
        // A DM hint occupies the same top slot the old count gave it.
        assertEquals(2, ChatTranscriptIndex.itemCount(transcriptSize = 0, headerCount = 1, dmEmptyCount = 1, hasDivider = false, liveCount = 0))
    }

    private fun user(id: String) = Message(id, Message.Role.USER, Message.Kind.TEXT, 1.0, text = id)

    private fun bot(id: String) = Message(id, Message.Role.BOT, Message.Kind.TEXT, 1.0, text = id)
}
