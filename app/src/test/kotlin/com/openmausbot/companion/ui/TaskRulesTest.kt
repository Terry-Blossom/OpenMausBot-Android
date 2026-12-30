package com.openmausbot.companion.ui

import com.openmausbot.companion.core.Bot
import com.openmausbot.companion.core.BotProject
import com.openmausbot.companion.core.BotTask
import com.openmausbot.companion.core.Chat
import com.openmausbot.companion.core.ThreadCloser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The task rules from `ios/App/TaskManagerView.swift` and §10: a bot cannot lose
 * its last task, and a running bot refuses task changes underneath it.
 */
class TaskRulesTest {

    private fun task(id: String, title: String = "Research") =
        BotTask(threadId = id, title = title, createdAt = 0.0)

    private fun bot(
        tasks: List<BotTask>,
        current: String = "t1",
        busy: Boolean? = null,
    ): Bot = bot(id = "bot-1", busy = busy).copy(threadId = current, tasks = tasks)

    @Test
    fun `an empty title reads as untitled rather than blank`() {
        assertEquals("Untitled thread", TaskRules.title(task("t1", "")))
        assertEquals("Research", TaskRules.title(task("t1", "Research")))
    }

    @Test
    fun `threads a bot closed list after every open thread, unless something is live there`() {
        val closer = ThreadCloser(botId = "pm", name = "Parker", at = 9.0)
        val helpers = (0 until 3).map { task("helper-$it", "Helper $it").copy(closedBy = closer) }
        val own = listOf(task("t1", "Plan the launch"), task("t2", "Draft release notes"))
        // newest first from the server: the closed pile sits on top of the person's own
        assertEquals(
            listOf("t1", "t2", "helper-0", "helper-1", "helper-2"),
            TaskRules.tasks(bot(helpers + own)).map { it.threadId },
        )
        // running, unread, or current closed threads are treated as open and keep their place
        val live = listOf(helpers[0].copy(busy = true), helpers[1].copy(unread = true), helpers[2]) + own
        assertEquals(listOf("helper-0", "helper-1", "t1", "t2", "helper-2"), TaskRules.tasks(bot(live)).map { it.threadId })
        assertEquals(
            listOf("helper-0", "t1", "t2", "helper-1", "helper-2"),
            TaskRules.tasks(bot(helpers + own, current = "helper-0")).map { it.threadId },
        )
        // a held send keeps a closed thread in the open pile — ordering, never filtering
        assertEquals(
            listOf("helper-0", "t1", "t2", "helper-1", "helper-2"),
            TaskRules.tasks(bot(helpers + own), queuedThreadIds = setOf("helper-0")).map { it.threadId },
        )
        assertTrue(TaskRules.demandsAttention(task("t1").copy(activity = "waiting-on-you")))
        assertFalse(TaskRules.demandsAttention(task("t1").copy(activity = "idle")))
        // the wire value still counts, as on main; the client flag covers the
        // queues the harness reports out-of-band
        assertTrue(TaskRules.demandsAttention(task("t1").copy(activity = "queued")))
        assertTrue(TaskRules.demandsAttention(task("t1"), queued = true))
        // main's teammate wait rides along through the shared core rule
        assertTrue(TaskRules.demandsAttention(task("t1").copy(waitingOnTeammate = true)))
    }

    @Test
    fun `equal stamps keep stored order inside the open threads and the closed tail`() {
        val closer = ThreadCloser(botId = "pm", name = "Parker", at = 9.0)
        val subject = bot(
            listOf(
                task("idle"), task("t1"), task("unread").copy(unread = true),
                task("queued").copy(activity = "queued"), task("waiting").copy(activity = "waiting-on-you"),
                task("busy").copy(busy = true), task("helper").copy(closedBy = closer),
            ),
        )

        assertEquals(
            listOf("idle", "t1", "unread", "queued", "waiting", "busy", "helper"),
            TaskRules.tasks(subject).map { it.threadId },
        )
    }

    @Test
    fun `a pin leads and a newer update rises above an older waiting thread`() {
        val closer = ThreadCloser(botId = "pm", name = "Parker", at = 9.0)
        val subject = bot(
            listOf(
                task("waiting").copy(activity = "waiting-on-you", updatedAt = 10.0),
                task("pinned").copy(pinned = true, updatedAt = 5.0, closedBy = closer),
                task("fresh").copy(updatedAt = 30.0),
            ),
            current = "fresh",
        )

        assertEquals(listOf("pinned", "fresh", "waiting"), TaskRules.tasks(subject).map { it.threadId })
    }

    @Test
    fun `archived threads fold to the tail unless they demand attention`() {
        val tasks = listOf(
            task("live", "Live"),
            task("later", "Later").copy(archivedAt = 0.0),
            task("held", "Held").copy(archivedAt = 5.0, unread = true),
        )
        // "held" is archived but unread, so it stays in the open band. Equal
        // stamps keep stored order, so it does not jump ahead of "live".
        // Only the quiet "later" folds to the tail.
        assertEquals(
            listOf("live", "held", "later"),
            TaskRules.tasks(bot(tasks)).map { it.threadId },
        )
    }

    @Test
    fun `archiving waits for work to settle`() {
        // A modern bot paints per-task busy, so the task alone decides.
        val modern = bot(listOf(task("run").copy(busy = false)))
        assertFalse(TaskRules.canArchive(task("run").copy(activity = "working"), modern))
        assertFalse(TaskRules.canArchive(task("run").copy(activity = "running"), modern))
        assertFalse(TaskRules.canArchive(task("run").copy(busy = true), modern))
        assertTrue(TaskRules.canArchive(task("run").copy(activity = "waiting-on-you"), modern))
        assertTrue(TaskRules.canArchive(task("run"), modern))
    }

    @Test
    fun `the current task is the one the bot's thread points at`() {
        val subject = bot(listOf(task("t1"), task("t2")), current = "t2")
        assertFalse(TaskRules.isCurrent(task("t1"), subject))
        assertTrue(TaskRules.isCurrent(task("t2"), subject))
    }

    @Test
    fun `the last task cannot be deleted`() {
        val only = task("t1")
        assertFalse(TaskRules.canDelete(only, bot(listOf(only))))
        assertTrue(TaskRules.canDelete(only, bot(listOf(only, task("t2")))))
    }

    @Test
    fun `a busy legacy bot refuses mutations but permits local navigation`() {
        val tasks = listOf(task("t1"), task("t2"))
        val busy = bot(tasks, current = "t1", busy = true)
        assertFalse(TaskRules.canCreate(busy))
        assertFalse(TaskRules.canDelete(task("t2"), busy))
        assertFalse(TaskRules.canArchive(task("t2"), busy))
        assertTrue(TaskRules.canSwitch(task("t2"), busy))
    }

    @Test
    fun `independent tasks allow navigation while only the running task refuses deletion`() {
        val running = task("t1").copy(busy = true)
        val idle = task("t2").copy(busy = false)
        val subject = bot(listOf(running, idle), busy = true)
        assertTrue(TaskRules.canCreate(subject))
        assertTrue(TaskDialogRules.createEnabled(Chat.BotChat(subject)))
        assertTrue(ChatActions.sheet(Chat.BotChat(subject), hasPendingApproval = true, canAddAttachment = true)
            .single { it.id == ChatActionId.NEW_TASK }.enabled)
        assertTrue(TaskRules.canSwitch(idle, subject))
        assertTrue(TaskRules.canDelete(idle, subject))
        assertFalse(TaskRules.canDelete(running, subject))
        assertTrue(TaskRules.canArchive(idle, subject))
        assertFalse(TaskRules.canArchive(running, subject))
    }

    @Test
    fun `an idle bot allows all three`() {
        val tasks = listOf(task("t1"), task("t2"))
        val idle = bot(tasks, current = "t1", busy = false)
        assertTrue(TaskRules.canCreate(idle))
        assertTrue(TaskRules.canDelete(task("t2"), idle))
        assertTrue(TaskRules.canArchive(task("t2"), idle))
        assertTrue(TaskRules.canSwitch(task("t2"), idle))
    }

    @Test
    fun `a null busy flag counts as idle`() {
        val tasks = listOf(task("t1"), task("t2"))
        val unknown = bot(tasks, current = "t1", busy = null)
        assertTrue(TaskRules.canCreate(unknown))
        assertTrue(TaskRules.canSwitch(task("t2"), unknown))
    }

    @Test
    fun `switching to the task already open is not a switch`() {
        val tasks = listOf(task("t1"), task("t2"))
        assertFalse(TaskRules.canSwitch(task("t1"), bot(tasks, current = "t1")))
    }

    @Test
    fun `a task the bot no longer lists cannot be deleted`() {
        val subject = bot(listOf(task("t1"), task("t2")))
        assertFalse(TaskRules.canDelete(task("gone"), subject))
    }

    @Test
    fun `renaming is allowed even while busy — it touches the label, not the thread`() {
        assertTrue(TaskRules.canRename(bot(listOf(task("t1")), busy = true)))
    }

    @Test
    fun `a legacy bot keeps its current thread but an empty catalog stays empty`() {
        val legacy = bot(id = "bot-1")
        assertEquals(listOf(legacy.threadId), TaskRules.tasks(legacy).map { it.threadId })
        assertEquals(emptyList(), TaskRules.tasks(legacy.copy(tasks = emptyList())))
    }

    @Test
    fun `thread pickers hide only marked bot executions and preserve direct switching`() {
        val legacy = task("legacy", "Routine: old run")
        val results = task("results", "Brief results")
        val execution = task("run-thread").copy(routineRunId = "run-1", busy = true)
        val subject = bot(listOf(legacy, results, execution), current = "results", busy = true)

        // Equal stamps keep stored order. The open thread does not float.
        assertEquals(listOf(legacy, results), TaskRules.tasks(subject))
        assertEquals(listOf(legacy, results), TaskRules.tasks(Chat.BotChat(subject)))
        assertEquals(3, subject.tasks?.size)
        assertTrue(TaskRules.canCreate(subject))
        assertFalse(TaskRules.canSwitch(execution, subject))
        assertFalse(TaskRules.canDelete(results, subject.copy(tasks = listOf(results, execution))))

        // The wire type is shared, but routine execution markers are bot-only.
        val group = Chat.RoomChat(room().copy(tasks = listOf(legacy, execution)))
        assertEquals(listOf(legacy, execution), TaskRules.tasks(group))
    }

    @Test
    fun `splitBotThreads separates closed and archived threads into completed while keeping attention pinned and current open`() {
        val closer = ThreadCloser(botId = "pm", name = "Parker", at = 9.0)

        // Open only -> hasCompletedThreads is false
        val openOnly = bot(listOf(task("t1", "Active"), task("t2", "Other")))
        assertFalse(TaskRules.hasCompletedThreads(openOnly))
        assertEquals(emptyList(), TaskRules.splitBotThreads(openOnly).completedTasks)

        // Closed only
        val closedOnly = bot(
            listOf(
                task("t1", "Active"),
                task("c1", "Done 1").copy(closedBy = closer, updatedAt = 10.0),
            ),
        )
        assertTrue(TaskRules.hasCompletedThreads(closedOnly))
        val closedSplit = TaskRules.splitBotThreads(closedOnly)
        assertEquals(listOf("t1"), closedSplit.openGroups.flatMap { it.tasks }.map { it.threadId })
        assertEquals(listOf("c1"), closedSplit.completedTasks.map { it.threadId })

        // Archived only
        val archivedOnly = bot(
            listOf(
                task("t1", "Active"),
                task("a1", "Old 1").copy(archivedAt = 1.0, updatedAt = 20.0),
            ),
        )
        assertTrue(TaskRules.hasCompletedThreads(archivedOnly))
        val archivedSplit = TaskRules.splitBotThreads(archivedOnly)
        assertEquals(listOf("t1"), archivedSplit.openGroups.flatMap { it.tasks }.map { it.threadId })
        assertEquals(listOf("a1"), archivedSplit.completedTasks.map { it.threadId })

        // Mixed: closed precedes archived; both-closed-and-archived lands in archived band;
        // empty project groups are omitted from openGroups;
        // attention, pinned, and current threads stay in openGroups.
        val mixed = bot(
            listOf(
                task("t1", "Current closed").copy(closedBy = closer, projectId = "proj-open"),
                task("c-old", "Closed older").copy(closedBy = closer, updatedAt = 10.0, projectId = "proj-empty"),
                task("c-new", "Closed newer").copy(closedBy = closer, updatedAt = 30.0),
                task("a-old", "Archived older").copy(archivedAt = 1.0, updatedAt = 5.0),
                task("a-both", "Closed and archived").copy(closedBy = closer, archivedAt = 2.0, updatedAt = 50.0),
                task("pinned", "Pinned closed").copy(pinned = true, closedBy = closer),
                task("unread", "Unread archived").copy(unread = true, archivedAt = 3.0),
                task("busy", "Busy closed").copy(busy = true, closedBy = closer),
                task("waiting", "Waiting closed").copy(activity = "waiting-on-you", closedBy = closer),
                task("queued-wire", "Queued wire archived").copy(activity = "queued", archivedAt = 4.0),
                task("queued-local", "Queued local closed").copy(closedBy = closer),
                task("teammate", "Teammate wait archived").copy(waitingOnTeammate = true, archivedAt = 5.0),
            ),
            current = "t1",
        ).copy(
            projects = listOf(
                BotProject(id = "proj-open", name = "Open group"),
                BotProject(id = "proj-empty", name = "Empty group"),
            ),
        )
        val mixedSplit = TaskRules.splitBotThreads(mixed, queuedThreadIds = setOf("queued-local"))
        assertTrue(TaskRules.hasCompletedThreads(mixed, queuedThreadIds = setOf("queued-local")))
        assertEquals(
            setOf("t1", "pinned", "unread", "busy", "waiting", "queued-wire", "queued-local", "teammate"),
            mixedSplit.openGroups.flatMap { it.tasks }.map { it.threadId }.toSet(),
        )
        assertTrue(mixedSplit.openGroups.none { it.project?.id == "proj-empty" })
        assertEquals(
            listOf("c-new", "c-old", "a-both", "a-old"),
            mixedSplit.completedTasks.map { it.threadId },
        )
    }

    @Test
    fun `shouldOpenThreadPopup requires more than one open thread and at least one completed thread`() {
        val closer = ThreadCloser(botId = "pm", name = "Parker", at = 9.0)

        // Single Main thread only -> false
        assertFalse(TaskRules.shouldOpenThreadPopup(bot(listOf(task("main", "Main")), current = "main")))

        // Main + open2 (no completed) -> false
        assertFalse(
            TaskRules.shouldOpenThreadPopup(
                bot(listOf(task("main", "Main"), task("open2", "Second")), current = "main"),
            ),
        )

        // Main + closed/archived only (1 open thread) -> false
        assertFalse(
            TaskRules.shouldOpenThreadPopup(
                bot(
                    listOf(
                        task("main", "Main"),
                        task("closed-1", "Closed").copy(closedBy = closer),
                        task("archived-1", "Archived").copy(archivedAt = 1.0),
                    ),
                    current = "main",
                ),
            ),
        )

        // Main + open2 + closed/archived -> true
        assertTrue(
            TaskRules.shouldOpenThreadPopup(
                bot(
                    listOf(
                        task("main", "Main"),
                        task("open2", "Second"),
                        task("closed-1", "Closed").copy(closedBy = closer),
                    ),
                    current = "main",
                ),
            ),
        )
        assertTrue(
            TaskRules.shouldOpenThreadPopup(
                bot(
                    listOf(
                        task("main", "Main"),
                        task("open2", "Second"),
                        task("archived-1", "Archived").copy(archivedAt = 1.0),
                    ),
                    current = "main",
                ),
            ),
        )
    }

    @Test
    fun `room tasks use the same navigation rules as bot tasks`() {
        val tasks = listOf(task("t1"), task("t2"))
        val room = Chat.RoomChat(room().copy(threadId = "t1", tasks = tasks))
        assertEquals(tasks, TaskRules.tasks(room))
        assertTrue(TaskRules.isCurrent(task("t1"), room))
        assertTrue(TaskRules.canSwitch(task("t2"), room))
        assertTrue(TaskRules.canDelete(task("t2"), room))
        assertEquals("Group threads", TaskRules.subtitle(room))
    }
}

/**
 * The dialogs keep following the bot after they are on screen, and the rename
 * field is allowed to be empty.
 */
class TaskDialogRulesTest {

    private fun subject(busy: Boolean?) =
        bot(id = "bot-1", busy = busy).copy(
            tasks = listOf(BotTask("t1", "First", 0.0), BotTask("t2", "Second", 1.0)),
        )

    @Test
    fun `a bot that starts running while the create dialog is open disables Create`() {
        assertTrue(TaskDialogRules.createEnabled(subject(busy = false)))
        assertFalse(
            TaskDialogRules.createEnabled(subject(busy = true)),
            "Create must not stay lit to collect a 409",
        )
    }

    @Test
    fun `an empty rename is allowed, as iOS allows it`() {
        val idle = subject(busy = false)
        assertTrue(TaskDialogRules.renameEnabled(idle, ""))
        assertTrue(TaskDialogRules.renameEnabled(idle, "   "))
        assertTrue(TaskDialogRules.renameEnabled(idle, "Research"))
    }

    @Test
    fun `renaming is not gated on busy either`() {
        assertTrue(TaskDialogRules.renameEnabled(subject(busy = true), "Research"))
    }

    @Test
    fun `create trims, and an empty title lets the harness name the task`() {
        assertEquals("Research", TaskDialogRules.createTitle("  Research  "))
        assertNull(TaskDialogRules.createTitle(""))
        assertNull(TaskDialogRules.createTitle("   "))
    }

    @Test
    fun `rename sends the field as typed`() {
        assertEquals("", TaskDialogRules.renameTitle(""))
        assertEquals("  spaced  ", TaskDialogRules.renameTitle("  spaced  "))
    }
}
