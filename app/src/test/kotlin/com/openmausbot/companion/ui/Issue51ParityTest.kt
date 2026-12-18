package com.openmausbot.companion.ui

import com.openmausbot.companion.core.Bot
import com.openmausbot.companion.core.BotTask
import com.openmausbot.companion.core.Chat
import com.openmausbot.companion.core.ChatTarget
import com.openmausbot.companion.core.CompanionState
import com.openmausbot.companion.core.GroupResponder
import com.openmausbot.companion.core.Message
import com.openmausbot.companion.core.Room
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Issue51ThreadCloseTest {
    private fun task(id: String, createdAt: Double = 1.0) = BotTask(threadId = id, createdAt = createdAt)

    @Test
    fun `neighbour picks the right tab then the left, and nothing for one tab`() {
        val tabs = listOf(task("a"), task("b"), task("c"))
        assertEquals("c", ThreadTabPolicy.neighbourThreadId(tabs, "b"))
        assertEquals("b", ThreadTabPolicy.neighbourThreadId(tabs, "c"))
        assertEquals("b", ThreadTabPolicy.neighbourThreadId(tabs, "a"))
        assertNull(ThreadTabPolicy.neighbourThreadId(tabs, "missing"))
        assertNull(ThreadTabPolicy.neighbourThreadId(listOf(task("only")), "only"))
    }

    @Test
    fun `a gone bot thread destination redirects to a surviving thread instead of home`() {
        val bot = Bot(
            id = "b1",
            threadId = "main",
            tasks = listOf(BotTask(threadId = "main"), BotTask(threadId = "other")),
        )
        val state = CompanionState(bots = listOf(bot))
        val deleted = Destination.Chat(ChatTarget.Bot("b1", "deleted"))
        assertEquals(ChatTarget.Bot("b1", "main"), ThreadResolution.goneRedirect(state, deleted))
        // A deleted bot has no fallback; the caller goes back.
        assertNull(ThreadResolution.goneRedirect(state, Destination.Chat(ChatTarget.Bot("missing", "deleted"))))
        // A bot with no live threads cannot be redirected either.
        val noTasks = CompanionState(bots = listOf(bot.copy(tasks = emptyList())))
        assertNull(ThreadResolution.goneRedirect(noTasks, deleted))
        // Room destinations and Room targets are not bot threads.
        assertNull(ThreadResolution.goneRedirect(state, Destination.Chat(ChatTarget.Room("r1", "t1"))))
    }
}

class Issue51ChatWelcomeTest {
    private val bot = Bot(id = "b1", threadId = "t1", name = "Scout", description = "Research bot")
    private val chat = Chat.BotChat(bot)

    @Test
    fun `welcome shows for an empty idle bot thread only`() {
        assertTrue(ChatWelcomePolicy.shouldShowWelcome(chat, emptyList(), hasMore = false, queuedCount = 0))
        // A single bot reply is real content: the wire model has no seeded-greeting
        // flag to tell it apart from a seeded greeting, so it stays visible.
        val singleReply = Message("m1", Message.Role.BOT, Message.Kind.TEXT, 1.0, text = "Here is your answer")
        assertFalse(ChatWelcomePolicy.shouldShowWelcome(chat, listOf(singleReply), hasMore = false, queuedCount = 0))
        val user = Message("m2", Message.Role.USER, Message.Kind.TEXT, 1.0, text = "hello")
        assertFalse(ChatWelcomePolicy.shouldShowWelcome(chat, listOf(user), hasMore = false, queuedCount = 0))
        assertFalse(ChatWelcomePolicy.shouldShowWelcome(chat, listOf(singleReply, user), hasMore = false, queuedCount = 0))
        assertFalse(ChatWelcomePolicy.shouldShowWelcome(chat, emptyList(), hasMore = true, queuedCount = 0))
        assertFalse(ChatWelcomePolicy.shouldShowWelcome(chat, emptyList(), hasMore = false, queuedCount = 1))
        assertFalse(
            ChatWelcomePolicy.shouldShowWelcome(
                Chat.BotChat(bot.copy(busy = true)),
                emptyList(),
                hasMore = false,
                queuedCount = 0,
            ),
        )
        val room = Chat.RoomChat(Room(id = "r1", threadId = "t", name = "Room", memberIds = emptyList(), defaultResponder = GroupResponder("auto"), bulletin = "", unread = false, createdAt = 0.0))
        assertFalse(ChatWelcomePolicy.shouldShowWelcome(room, emptyList(), hasMore = false, queuedCount = 0))
        assertTrue(ChatWelcomePolicy.shouldShowEmptyRoom(room, emptyList(), hasMore = false, queuedCount = 0))
        assertFalse(
            ChatWelcomePolicy.shouldShowEmptyRoom(
                Chat.RoomChat(Room(id = "r2", threadId = "t", name = "DM", memberIds = emptyList(), defaultResponder = GroupResponder("auto"), bulletin = "", unread = false, createdAt = 0.0, dm = true)),
                emptyList(),
                hasMore = false,
                queuedCount = 0,
            ),
        )
    }

    @Test
    fun `a starter is inserted at the head, swaps another starter, and leaves the cursor at the end`() {
        val prefixes = ChatWelcomeCopy.starterPrefixes(isJa = false)
        assertTrue("Research " in prefixes)
        assertEquals("Research ", ChatWelcomePolicy.applyStarter("", "Research ", prefixes))
        assertEquals("Research check this", ChatWelcomePolicy.applyStarter("check this", "Research ", prefixes))
        assertEquals("Catch me up on ", ChatWelcomePolicy.applyStarter("Research ", "Catch me up on ", prefixes))
        assertEquals(
            "Catch me up on today's mail",
            ChatWelcomePolicy.applyStarter("Research today's mail", "Catch me up on ", prefixes),
        )
        val draft = ChatWelcomePolicy.starterDraft("", "Research ", prefixes)
        assertEquals("Research ", draft.text)
        assertEquals(draft.text.length, draft.selection.end)
        assertEquals(draft.text.length, draft.selection.start)
    }

    @Test
    fun `starters include the computer card only for a bot that has a computer`() {
        val plain = ChatWelcomeCopy.starters(isJa = false, computerAvailable = false).map { it.id }
        val withPc = ChatWelcomeCopy.starters(isJa = false, computerAvailable = true).map { it.id }
        assertEquals(listOf("research", "catchup", "automate"), plain)
        assertEquals(listOf("research", "computer", "catchup", "automate"), withPc)
        val ja = ChatWelcomeCopy.starters(isJa = true, computerAvailable = true)
        assertEquals("何でもお手伝いします。", ChatWelcomeCopy.heading(isJa = true))
        assertTrue(ja.any { it.title == "パソコンで作業する" && it.prefix == "パソコン上で、" })
    }
}

class Issue51HomeThreadLabelsTest {
    @Test
    fun `collapsed shows pinned plus attention capped at three with runningMore`() {
        val bot = Bot(
            id = "b1",
            threadId = "main",
            tasks = listOf(
                BotTask(threadId = "main", title = "Main", createdAt = 1.0, unread = true),
                BotTask(threadId = "pinned", title = "Pinned", createdAt = 2.0, pinned = true),
                BotTask(threadId = "working", title = "Working", createdAt = 3.0, busy = true),
                BotTask(threadId = "waiting", title = "Waiting", createdAt = 4.0, activity = "waiting-on-you"),
                BotTask(threadId = "queued", title = "Queued", createdAt = 5.0),
                BotTask(threadId = "unread", title = "Unread", createdAt = 6.0, unread = true),
            ),
        )
        val result = HomeThreadLabels.extract(
            bot = bot,
            expanded = false,
            queuedThreadIds = setOf("queued"),
            isJa = false,
        )
        assertEquals(listOf("Pinned", "Working", "Waiting", "Queued"), result.labels.map { it.title })
        assertEquals(HomeThreadStatus.PINNED, result.labels.first().status)
        assertEquals(HomeThreadStatus.WORKING, result.labels[1].status)
        assertEquals(1, result.runningMore)
        assertTrue(result.recent.isEmpty())
        assertEquals("+1 running", HomeThreadLabels.runningMoreLabel(result.runningMore, isJa = false))
    }

    @Test
    fun `unfolding adds up to four recent threads and the remainder count`() {
        val idle = (1..6).map { i ->
            BotTask(threadId = "t$i", title = "Thread $i", createdAt = 100.0 + i)
        }
        val bot = Bot(id = "b1", threadId = "main", tasks = idle)
        val result = HomeThreadLabels.extract(
            bot = bot,
            expanded = true,
            queuedThreadIds = emptySet(),
            isJa = true,
        )
        assertEquals(listOf("Thread 6", "Thread 5", "Thread 4", "Thread 3"), result.recent.map { it.title })
        assertEquals(2, result.activeMore)
        assertEquals("他 2 件", HomeThreadLabels.activeMoreLabel(result.activeMore, isJa = true))
        assertTrue(result.running.isEmpty())
    }

    @Test
    fun `a waiting main thread is not duplicated under the row, but a working main thread is`() {
        val bot = Bot(
            id = "b1",
            threadId = "main",
            tasks = listOf(BotTask(threadId = "main", title = "Main", activity = "waiting-on-you")),
        )
        assertTrue(HomeThreadLabels.extract(bot, expanded = false, queuedThreadIds = emptySet()).labels.isEmpty())
        val working = bot.copy(tasks = listOf(BotTask(threadId = "main", title = "Main", busy = true)))
        val result = HomeThreadLabels.extract(working, expanded = false, queuedThreadIds = emptySet())
        assertEquals(listOf("Main"), result.labels.map { it.title })
        assertEquals(HomeThreadStatus.WORKING, result.labels.single().status)
    }
}

class Issue51WorkingPresenceTest {
    @Test
    fun `working presence stays while streaming or reasoning is present`() {
        assertTrue(LiveTail.keepsWorkingPresence(streaming = "tok", reasoning = null, busy = true))
        assertTrue(LiveTail.keepsWorkingPresence(streaming = null, reasoning = "think", busy = true))
        assertFalse(LiveTail.keepsWorkingPresence(streaming = "tok", reasoning = null, busy = false))
        // The tail rule itself is unchanged.
        assertEquals(TranscriptTail.STREAM, LiveTail.of(streaming = "tok", reasoning = "think", busy = true))
    }

    @Test
    fun `elapsed and step labels format for both languages`() {
        assertEquals("1m 12s", WorkingPresence.formatElapsed(72_000L))
        assertEquals("1分12秒", WorkingPresence.formatElapsed(72_000L, isJa = true))
        assertEquals("5s", WorkingPresence.formatElapsed(5_000L))
        assertEquals("0s", WorkingPresence.formatElapsed(-10L))
        assertEquals("1 step", WorkingPresence.stepCountLabel(1))
        assertEquals("3 steps", WorkingPresence.stepCountLabel(3))
        assertEquals("3 ステップ", WorkingPresence.stepCountLabel(3, isJa = true))
        assertEquals("", WorkingPresence.stepCountLabel(0))
    }

    @Test
    fun `popup shows while busy or with a running step, and hides when settled empty`() {
        val running = WorkingStep("s1", "Reading", WorkingStepState.RUNNING)
        val done = WorkingStep("s2", "Done", WorkingStepState.DONE)
        assertTrue(WorkingPopupPolicy.shouldShow(busy = true, details = WorkingDetails(listOf(done), emptyList())))
        assertTrue(WorkingPopupPolicy.shouldShow(busy = false, details = WorkingDetails(listOf(running), emptyList())))
        assertTrue(WorkingPopupPolicy.shouldShow(busy = true, details = WorkingDetails(emptyList(), listOf("tail"))))
        assertFalse(WorkingPopupPolicy.shouldShow(busy = false, details = WorkingDetails(listOf(done), emptyList())))
        assertFalse(WorkingPopupPolicy.shouldShow(busy = true, details = WorkingDetails(emptyList(), emptyList())))
    }
}
