package com.openmausbot.companion.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotSelected
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import com.openmausbot.companion.core.Bot
import com.openmausbot.companion.core.BotTask
import com.openmausbot.companion.core.Chat
import com.openmausbot.companion.core.ChatTarget
import com.openmausbot.companion.core.CompanionJson
import com.openmausbot.companion.core.Connection
import com.openmausbot.companion.core.Fleet
import com.openmausbot.companion.core.Frame
import com.openmausbot.companion.core.Message
import com.openmausbot.companion.core.BotProject
import com.openmausbot.companion.core.SearchHit
import com.openmausbot.companion.core.StreamFrame
import com.openmausbot.companion.core.ThreadCloser
import com.openmausbot.companion.core.target
import java.util.Calendar
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Real Compose controls and Session requests, confined to an offline loopback fixture. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalTestApi::class)
class AndroidThreadNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>(
        // The header mascot normally requests frames continuously. Exercise
        // its native reduce-motion path so autoAdvance can reach idle without
        // generating an unbounded Robolectric trace queue.
        effectContext = object : MotionDurationScale { override val scaleFactor = 0f },
    )

    private lateinit var server: MockWebServer
    private lateinit var scene: WiringScene
    private val requests = ConcurrentLinkedQueue<RecordedRequest>()
    private var answerAction: (RecordedRequest) -> MockResponse = { MockResponse().setResponseCode(503) }
    private var answerHistory: () -> MockResponse = { json("""{"messages":[],"hasMore":false}""") }
    private var answerSearch: (RecordedRequest) -> MockResponse = { json("""{"hits":[]}""") }
    private val unavailable = "The computer answered with an error (503)."
    private val fixture = bot().copy(
        threadId = "first",
        messages = emptyList(),
        tasks = listOf(
            BotTask(threadId = "first", title = "First thread", createdAt = 0.0),
            BotTask(threadId = "second", title = "Second thread", createdAt = 0.0),
        ),
    )

    @Before
    fun startServer() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests.add(request)
                return when {
                    request.method != "GET" -> answerAction(request)
                    request.path == "/api/instances" -> json("""{"instances":[]}""")
                    request.path?.startsWith("/api/search") == true -> answerSearch(request)
                    request.path?.substringBefore('?')?.endsWith("/job") == true -> MockResponse().setResponseCode(404)
                    request.path?.startsWith("/api/threads/") == true -> answerHistory()
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @After
    fun stopServer() {
        if (::scene.isInitialized) scene.session.disconnect()
        server.shutdown()
    }

    @Test
    fun `the header switches exact threads and preserves each typed draft across Back`() {
        val initial = Destination.Chat(Chat.BotChat(fixture).target)
        val navigator = CompanionNavigator(listOf(Destination.Roster, initial))
        mount {
            when (val destination = navigator.current) {
                is Destination.Conversation -> ChatScreen(
                    destination = destination,
                    onResolved = { navigator.selectTask(destination, it) },
                    onBack = navigator::pop,
                    onOpenComputer = {},
                    onOpenOverview = {},
                    retainsDraft = navigator::retainsChatDraft,
                )
                else -> Text("Fixture Home")
            }
        }

        compose.onNode(hasSetTextAction()).performTextInput("Draft for the first thread")
        compose.onNodeWithText("First thread").performClick()
        compose.onNodeWithText("Second thread").performClick()
        compose.waitUntil(5_000) { (navigator.current as? Destination.Chat)?.target?.threadId == "second" }
        compose.onNode(hasSetTextAction()).assertTextEquals("")
        compose.onNode(hasSetTextAction()).performTextInput("Draft for the second thread")
        compose.onNodeWithText("Second thread").performClick()
        compose.onNodeWithText("First thread").performClick()
        compose.waitUntil(5_000) { (navigator.current as? Destination.Chat)?.target?.threadId == "first" }
        compose.onNode(hasSetTextAction()).assertTextEquals("Draft for the first thread")
        assertEquals("Draft for the second thread", scene.environment.chatDrafts.get("second")?.text)
        assertEquals("first", scene.session.state.value.bot(fixture.id)?.threadId)
        assertTrue(requests.none { it.method == "POST" && it.path?.contains("/tasks/") == true })

        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Fixture Home").assertIsDisplayed()
        assertEquals("Draft for the first thread", scene.environment.chatDrafts.get("first")?.text)
        assertEquals("Draft for the second thread", scene.environment.chatDrafts.get("second")?.text)
        assertEquals("Draft for the first thread", scene.environment.chatPreferences.threadDraft("first"))
        assertEquals("Draft for the second thread", scene.environment.chatPreferences.threadDraft("second"))
    }

    @Test
    fun `reopening a bot from the roster keeps the thread chosen on this phone`() {
        val navigator = CompanionNavigator()
        mount {
            when (val destination = navigator.current) {
                is Destination.Conversation -> ChatScreen(
                    destination, onResolved = { navigator.selectTask(destination, it) },
                    onBack = navigator::pop, onOpenComputer = {}, onOpenOverview = {},
                )
                else -> RosterScreen(navigator)
            }
        }
        compose.onNodeWithText(fixture.name).performClick()
        compose.onNodeWithText("First thread").performClick()
        compose.onNodeWithText("Second thread").performClick()
        compose.waitUntil(5_000) { (navigator.current as? Destination.Chat)?.target?.threadId == "second" }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText(fixture.name).performClick()
        compose.onNodeWithText("Second thread").assertIsDisplayed()
        assertEquals("first", scene.session.state.value.bot(fixture.id)?.threadId)
        assertTrue(requests.none { it.method == "POST" })
    }

    @Test
    fun `an open nonactive thread reloads its history after a full reconnect`() {
        val reads = AtomicInteger()
        answerHistory = {
            val text = if (reads.incrementAndGet() == 1) "Before reconnect" else "Recovered after reconnect"
            json("""{"messages":[{"id":"reply","role":"bot","kind":"text","at":1,"text":"$text"}],"hasMore":false}""")
        }
        val destination = Destination.Chat(ChatTarget.Bot(fixture.id, "second"))
        mount {
            ChatScreen(destination, onResolved = {}, onBack = {}, onOpenComputer = {}, onOpenOverview = {})
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Before reconnect").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Before reconnect").assertIsDisplayed()
        compose.runOnIdle {
            scene.session.disconnect()
            scene.session.connect()
        }
        // The new Hello cannot resume: fleet hydration only contains the
        // desktop-active first thread. Keep the second chat on screen throughout.
        compose.waitUntil(5_000) { scene.streamStarts.get() == 2 }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Recovered after reconnect").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Recovered after reconnect").assertIsDisplayed()
        assertEquals(2, reads.get())
        assertTrue(requests.filter { it.path?.startsWith("/api/threads/") == true }
            .all {
                it.path?.startsWith("/api/threads/second/messages") == true ||
                    it.path?.substringBefore('?') == "/api/threads/second/job"
            })
        assertEquals("first", scene.session.state.value.bot(fixture.id)?.threadId)
    }

    @Test
    fun `a busy bot can select another thread locally from the picker`() {
        val busy = fixture.copy(busy = true, tasks = fixture.tasks!!.map {
            if (it.threadId == "first") it.copy(busy = true, activity = "working") else it
        })
        var selected: ChatTarget? = null
        var dismissed = 0
        mount(busy) {
            TaskSheet(Chat.BotChat(busy), onDismiss = { dismissed++ }, onSelectTask = { selected = it })
        }
        compose.onNodeWithText("Second thread").performClick()
        compose.waitUntil(5_000) { selected != null }
        assertEquals(ChatTarget.Bot(fixture.id, "second"), selected)
        assertEquals(1, dismissed)
        assertEquals("first", scene.session.state.value.bot(fixture.id)?.threadId)
        assertTrue(requests.none { it.method == "POST" })
    }

    @Test
    fun `failed thread creation leaves the picker open with a retryable error`() {
        var dismissed = 0
        var selected: ChatTarget? = null
        mount {
            TaskSheet(Chat.BotChat(fixture), onDismiss = { dismissed++ }, onSelectTask = { selected = it })
        }
        compose.onNodeWithContentDescription("New thread").performClick()
        waitForError()
        compose.onNodeWithTag("task-sheet").assertIsDisplayed()
        compose.onNodeWithText(unavailable).assertIsDisplayed()
        assertEquals(0, dismissed)
        assertNull(selected)
        assertEquals(1, requests.count { it.method == "POST" && it.path == "/api/bots/${fixture.id}/tasks" })
    }

    @Test
    fun `a failed rename preserves the edited title in the dialog`() {
        mount { TaskSheet(Chat.BotChat(fixture), onDismiss = {}, onSelectTask = {}) }
        compose.onNodeWithText("Second thread").performTouchInput { longClick() }
        compose.onNodeWithText("Rename…").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("Keep these release notes")
        compose.onNodeWithText("Save").performClick()
        waitForError()
        compose.onNodeWithText("Rename thread").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).assertTextContains("Keep these release notes")
        val request = requests.single { it.method == "PATCH" }
        assertEquals("/api/bots/${fixture.id}/tasks/second", request.path)
        assertEquals("""{"title":"Keep these release notes"}""", request.body.readUtf8())
        assertEquals("Second thread", scene.session.state.value.bot(fixture.id)?.tasks?.get(1)?.title)
    }

    @Test
    fun `archiving a thread patches a timestamp and the sheet reports failure`() {
        mount { TaskSheet(Chat.BotChat(fixture), onDismiss = {}, onSelectTask = {}) }
        compose.onNodeWithText("First thread").performTouchInput { longClick() }
        compose.onNodeWithText("Archive").performClick()
        compose.waitUntil(5_000) {
            requests.any { it.method == "PATCH" && it.path == "/api/bots/${fixture.id}/tasks/first" }
        }
        val body = requests.single {
            it.method == "PATCH" && it.path == "/api/bots/${fixture.id}/tasks/first"
        }.body.readUtf8()
        assertTrue(Regex("""\{"archivedAt":\d+(\.\d+)?}""").matches(body), body)
        waitForError()
        compose.onNodeWithTag("task-sheet").assertIsDisplayed()
    }

    @Test
    fun `delete requires confirmation and a failed current deletion can be retried`() {
        val attempts = AtomicInteger()
        answerAction = { request ->
            if (request.method == "DELETE" && attempts.incrementAndGet() > 1) {
                val surviving = fixture.copy(threadId = "second", tasks = fixture.tasks!!.drop(1))
                json("""{"bot":${CompanionJson.encodeToString(Bot.serializer(), surviving)}}""")
            } else MockResponse().setResponseCode(503)
        }
        var dismissed = 0
        var deletedCurrent = 0
        var selected: ChatTarget? = null
        mount {
            TaskSheet(
                Chat.BotChat(fixture), onDismiss = { dismissed++ },
                onSelectTask = { selected = it }, onDeletedCurrent = { deletedCurrent++ },
            )
        }

        compose.onNodeWithText("First thread").performTouchInput { longClick() }
        compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("Delete First thread?").assertIsDisplayed()
        assertTrue(requests.none { it.method == "DELETE" })
        compose.onNodeWithText("Cancel").performClick()
        assertTrue(requests.none { it.method == "DELETE" })
        compose.onNodeWithText("First thread").performTouchInput { longClick() }
        compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("Delete", substring = false).performClick()
        waitForError()
        assertEquals(0, deletedCurrent)
        assertEquals(0, dismissed)
        compose.onNodeWithText("Delete First thread?").assertIsDisplayed()
        compose.onNodeWithText("Delete", substring = false).performClick()
        compose.waitUntil(5_000) { deletedCurrent == 1 }
        assertEquals(1, dismissed)
        assertNull(selected, "deleting the open bot conversation should leave it, not select a sibling")
        assertEquals(listOf("second"), scene.session.state.value.bot(fixture.id)?.tasks?.map { it.threadId })
        assertEquals(2, requests.count { it.method == "DELETE" && it.path == "/api/bots/${fixture.id}/tasks/first" })
    }

    @Test
    fun `snooze deadline uses the click time when its menu stays open across six pm`() {
        fun at(day: Int, hour: Int, minute: Int = 0) = Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.SEPTEMBER, day, hour, minute, 0)
        }.timeInMillis
        var clock = at(14, 17, 59)
        mount {
            TaskSheet(Chat.BotChat(fixture), onDismiss = {}, onSelectTask = {}, nowMillis = { clock })
        }
        compose.onNodeWithText("First thread").performTouchInput { longClick() }
        compose.onNodeWithText("Snooze…").performClick()
        compose.onNodeWithText(SnoozeRules.UNTIL_SIX_PM).assertIsDisplayed()
        // This is deliberately not Compose state: time passes without a
        // server event or recomposition while the dialog remains open.
        compose.runOnIdle { clock = at(14, 18, 1) }
        compose.onNodeWithText(SnoozeRules.UNTIL_SIX_PM).performClick()
        waitForError()
        val request = requests.single { it.method == "PATCH" }
        assertEquals("/api/bots/${fixture.id}/tasks/first", request.path)
        assertEquals("""{"snoozedUntil":${at(15, 18)}}""", request.body.readUtf8())
    }

    @Test
    fun `a task that starts working under an open snooze dialog loses its presets`() {
        // The tapped snapshot was idle; the SSE frame lands afterwards, and
        // the dialog must follow the live task rather than that snapshot.
        val frames = MutableSharedFlow<StreamFrame>(extraBufferCapacity = 8)
        mount(events = {
            flow {
                emit(StreamFrame(Frame.Hello(cursor = "fixture:1", resumed = false), seq = 1))
                emitAll(frames)
            }
        }) {
            TaskSheet(Chat.BotChat(fixture), onDismiss = {}, onSelectTask = {})
        }

        compose.onNodeWithText("First thread").performTouchInput { longClick() }
        compose.onNodeWithText("Snooze…").performClick()
        compose.onNodeWithText("Until new activity").assertIsDisplayed()

        val working = fixture.copy(tasks = fixture.tasks!!.map {
            if (it.threadId == "first") it.copy(busy = true, activity = "working") else it
        })
        compose.waitUntil(5_000) { frames.subscriptionCount.value > 0 }
        compose.runOnIdle { frames.tryEmit(StreamFrame(Frame.Bot(working), seq = 2)) }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Stop this thread before snoozing it.").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(compose.onAllNodesWithText("Until new activity").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Until 6 PM").fetchSemanticsNodes().isEmpty())
        assertTrue(requests.none { it.method == "PATCH" })
    }

    @Test
    fun `the snooze target resolves the live task, never a routine run or a deleted thread`() {
        val routine = BotTask(threadId = "run", title = "Run", createdAt = 0.0, routineRunId = "internal")
        val bot = fixture.copy(tasks = fixture.tasks!! + routine)
        assertEquals("first", snoozeTarget(bot, "first")?.threadId)
        assertNull(snoozeTarget(bot, "run"), "routine executions were never rows")
        assertNull(snoozeTarget(fixture.copy(tasks = listOf(fixture.tasks!![1])), "first"))
    }

    @Test
    fun `task sheet collapses archived threads by default and keeps header compact without chrome clutter`() {
        val workingWithArchived = fixture.copy(
            projects = listOf(BotProject(id = "proj-1", name = "Alpha", emoji = "📁")),
            tasks = listOf(
                BotTask(
                    threadId = "first",
                    title = "First thread",
                    createdAt = 0.0,
                    busy = true,
                    activity = "working",
                    projectId = "proj-1",
                ),
                BotTask(threadId = "old-1", title = "Archived thread", createdAt = 0.0, archivedAt = 1.0),
            ),
        )
        var openedProfile = 0
        mount(workingWithArchived) {
            TaskSheet(
                Chat.BotChat(workingWithArchived),
                onDismiss = {},
                onSelectTask = {},
                onOpenProfile = { openedProfile++ },
            )
        }

        // Compact header removes duplicate title, explanatory footer, and redundant Done button.
        assertTrue(compose.onAllNodesWithText("${fixture.name}'s threads").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText(TaskRules.CONTEXT_FOOTER).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Done").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("📁 Alpha").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Alpha").assertIsDisplayed()

        // Archived threads live behind the two-tab header showing counts.
        compose.onNodeWithTag("task-sheet-tab-open").assertIsDisplayed()
        compose.onNodeWithTag("task-sheet-tab-completed").assertIsDisplayed()
        compose.onNodeWithText("Threads (1)").assertIsDisplayed()
        compose.onNodeWithText("Archived (1)").assertIsDisplayed()
        compose.onNodeWithText("First thread").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("Archived thread").fetchSemanticsNodes().isEmpty())

        compose.onNodeWithTag("task-sheet-tab-completed").performClick()
        compose.onNodeWithTag("task-sheet-list").performScrollToNode(hasText("Archived thread"))
        compose.onNodeWithText("Archived thread").assertIsDisplayed()
        compose.onNodeWithText("Archived").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("First thread").fetchSemanticsNodes().isEmpty())

        // Switching back to Threads restores the active thread list.
        compose.onNodeWithTag("task-sheet-tab-open").performClick()
        compose.onNodeWithText("First thread").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("Archived thread").fetchSemanticsNodes().isEmpty())

        // Overflow menu opens on long-press and disables Snooze/Archive/Delete while the thread is working.
        compose.onNodeWithText("First thread").performTouchInput { longClick() }
        compose.onNodeWithText("Pin").assertIsDisplayed()
        compose.onNodeWithText("Rename…").assertIsDisplayed()
        compose.onNodeWithText("Snooze…").assertIsNotEnabled()
        compose.onNodeWithText("Archive").assertIsNotEnabled()
        compose.onNodeWithText("Delete").assertIsNotEnabled()
        compose.onNodeWithText("Rename…").performClick()
        compose.onNodeWithText("Cancel").performClick()

        // Profile shortcut in header invokes the callback.
        compose.onNodeWithContentDescription("Profile & settings").performClick()
        assertEquals(1, openedProfile)
    }

    @Test
    fun `task sheet hides tabs when there are no completed threads`() {
        mount(fixture) {
            TaskSheet(Chat.BotChat(fixture), onDismiss = {}, onSelectTask = {})
        }
        assertTrue(compose.onAllNodesWithTag("task-sheet-tab-open").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithTag("task-sheet-tab-completed").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Working (1)").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Done (2)").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `task sheet shows quiet empty state when no open threads exist`() {
        val emptyOpen = fixture.copy(
            threadId = "missing",
            tasks = listOf(
                BotTask(
                    threadId = "archived-1",
                    title = "Archived thread",
                    createdAt = 0.0,
                    archivedAt = 1_000.0,
                ),
            ),
        )
        mount(emptyOpen) {
            TaskSheet(Chat.BotChat(emptyOpen), onDismiss = {}, onSelectTask = {})
        }
        compose.onNodeWithText("Threads (0)").assertIsDisplayed()
        compose.onNodeWithText("No open threads").assertIsDisplayed()
        compose.onNodeWithText("New thread").assertIsDisplayed()
    }

    @Test
    fun `task sheet separates working unread and done threads with section headers`() {
        val mixed = fixture.copy(
            projects = listOf(BotProject(id = "proj-1", name = "Alpha", emoji = "📁")),
            tasks = listOf(
                BotTask(
                    threadId = "first",
                    title = "Active thread",
                    createdAt = 0.0,
                    busy = true,
                    activity = "working",
                    projectId = "proj-1",
                ),
                BotTask(
                    threadId = "unread-1",
                    title = "Unread thread",
                    createdAt = 0.0,
                    unread = true,
                ),
                BotTask(
                    threadId = "second",
                    title = "Idle thread",
                    createdAt = 0.0,
                    projectId = "proj-1",
                ),
                BotTask(
                    threadId = "third",
                    title = "Unfiled done thread",
                    createdAt = 0.0,
                ),
                BotTask(
                    threadId = "arch-1",
                    title = "Old archived thread",
                    createdAt = 0.0,
                    archivedAt = 1.0,
                ),
            ),
        )
        mount(mixed) {
            TaskSheet(Chat.BotChat(mixed), onDismiss = {}, onSelectTask = {})
        }
        compose.onNodeWithText("Threads (4)").assertIsDisplayed()
        compose.onNodeWithText("Archived (1)").assertIsDisplayed()
        compose.onNodeWithText("1 active").assertIsDisplayed()
        compose.onNodeWithText("Working (1)").assertIsDisplayed()
        compose.onNodeWithText("Unread (1)").assertIsDisplayed()

        val workingTop = compose.onNodeWithText("Working (1)").fetchSemanticsNode().boundsInRoot.top
        val unreadTop = compose.onNodeWithText("Unread (1)").fetchSemanticsNode().boundsInRoot.top
        assertTrue(workingTop < unreadTop, "expected Working < Unread, got $workingTop, $unreadTop")

        val indexForKey = compose.onNodeWithTag("task-sheet-list")
            .fetchSemanticsNode()
            .config[SemanticsProperties.IndexForKey]
        val workingIndex = indexForKey("section-header-working")
        val unreadIndex = indexForKey("section-header-unread")
        val doneIndex = indexForKey("section-header-done")
        assertTrue(
            workingIndex >= 0 && workingIndex < unreadIndex && unreadIndex < doneIndex,
            "expected Working < Unread < Done indices, got $workingIndex, $unreadIndex, $doneIndex",
        )

        compose.onNodeWithText("Active thread").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("Working", substring = false).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithContentDescription("More options for Active thread").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithTag("task-row-spinner.first").assertIsDisplayed()
        compose.onNodeWithTag("task-sheet-list").performScrollToNode(hasText("Unread thread"))
        compose.onNodeWithText("Unread thread").assertIsDisplayed()
        compose.onNodeWithTag("task-row-unread-dot.unread-1", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("task-sheet-list").performScrollToNode(hasText("Done (2)"))
        compose.onNodeWithText("Done (2)").assertIsDisplayed()
        compose.onNodeWithTag("task-sheet-list").performScrollToNode(hasText("Idle thread"))
        compose.onNodeWithText("Idle thread").assertIsDisplayed()
        compose.onNodeWithTag("task-sheet-list").performScrollToNode(hasText("Unfiled done thread"))
        compose.onNodeWithText("Unfiled done thread").assertIsDisplayed()
    }

    @Test
    fun `task sheet groups multiple threads inside section cards with unread dots and active count`() {
        val grouped = fixture.copy(
            tasks = listOf(
                BotTask(
                    threadId = "work-1",
                    title = "Working one",
                    createdAt = 0.0,
                    busy = true,
                    activity = "working",
                ),
                BotTask(
                    threadId = "work-2",
                    title = "Working two",
                    createdAt = 0.0,
                    busy = true,
                    activity = "working",
                ),
                BotTask(
                    threadId = "unread-1",
                    title = "Unread one",
                    createdAt = 0.0,
                    unread = true,
                ),
                BotTask(
                    threadId = "unread-2",
                    title = "Unread two",
                    createdAt = 0.0,
                    unread = true,
                ),
                BotTask(threadId = "idle-1", title = "Idle one", createdAt = 0.0),
            ),
        )
        mount(grouped) {
            TaskSheet(Chat.BotChat(grouped), onDismiss = {}, onSelectTask = {})
        }
        compose.onNodeWithText("2 active").assertIsDisplayed()
        compose.onNodeWithText("Working (2)").assertIsDisplayed()
        compose.onNodeWithText("Unread (2)").assertIsDisplayed()

        // Both working threads live inside a single grouped section card.
        compose.onNodeWithTag("task-section-card-working-unfiled").assertIsDisplayed()
        compose.onNode(
            hasTestTag("task-row.work-1").and(hasAnyAncestor(hasTestTag("task-section-card-working-unfiled"))),
        ).assertIsDisplayed()
        compose.onNode(
            hasTestTag("task-row.work-2").and(hasAnyAncestor(hasTestTag("task-section-card-working-unfiled"))),
        ).assertIsDisplayed()
        compose.onNodeWithTag("task-row-spinner.work-1").assertIsDisplayed()
        compose.onNodeWithTag("task-row-spinner.work-2").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithTag("task-row-unread-dot.work-1", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())

        // Both unread threads live inside a single grouped section card with blue unread dots.
        compose.onNodeWithTag("task-sheet-list").performScrollToNode(hasTestTag("task-section-card-unread-unfiled"))
        compose.onNodeWithTag("task-section-card-unread-unfiled").assertIsDisplayed()
        compose.onNode(
            hasTestTag("task-row.unread-1").and(hasAnyAncestor(hasTestTag("task-section-card-unread-unfiled"))),
        ).assertIsDisplayed()
        compose.onNode(
            hasTestTag("task-row.unread-2").and(hasAnyAncestor(hasTestTag("task-section-card-unread-unfiled"))),
        ).assertIsDisplayed()
        compose.onNodeWithTag("task-row-unread-dot.unread-1", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("task-row-unread-dot.unread-2", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("Unread", substring = false).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `completed tab distinguishes closed and archived badges`() {
        val closer = ThreadCloser(botId = "pm", name = "Parker", at = 9.0)
        val mixed = fixture.copy(
            tasks = listOf(
                BotTask(threadId = "first", title = "First thread", createdAt = 0.0),
                BotTask(threadId = "closed-1", title = "Closed thread", createdAt = 0.0, closedBy = closer),
                BotTask(threadId = "arch-1", title = "Archived thread", createdAt = 0.0, archivedAt = 1.0),
            ),
        )
        mount(mixed) {
            TaskSheet(Chat.BotChat(mixed), onDismiss = {}, onSelectTask = {})
        }
        compose.onNodeWithText("Threads (1)").assertIsDisplayed()
        compose.onNodeWithText("Archived (2)").assertIsDisplayed()
        compose.onNodeWithTag("task-sheet-tab-completed").performClick()
        compose.onNodeWithTag("task-section-card-completed").assertIsDisplayed()
        compose.onNode(
            hasTestTag("task-row.closed-1").and(hasAnyAncestor(hasTestTag("task-section-card-completed"))),
        ).assertIsDisplayed()
        compose.onNode(
            hasTestTag("task-row.arch-1").and(hasAnyAncestor(hasTestTag("task-section-card-completed"))),
        ).assertIsDisplayed()
        compose.onNodeWithText("Closed thread").assertIsDisplayed()
        compose.onNodeWithText("Completed").assertIsDisplayed()
        compose.onNodeWithText("Archived thread").assertIsDisplayed()
        compose.onNodeWithText("Archived").assertIsDisplayed()
    }

    @Test
    fun `task sheet with allowSelectCurrent navigates when tapping the current thread`() {
        var selected: ChatTarget? = null
        var dismissed = 0
        mount(fixture) {
            TaskSheet(
                Chat.BotChat(fixture),
                onDismiss = { dismissed++ },
                onSelectTask = { selected = it },
                allowSelectCurrent = true,
            )
        }
        compose.onNode(
            hasAnyAncestor(hasTestTag("task-row.first")).and(isSelectable()),
            useUnmergedTree = true,
        ).assert(isNotSelected())
        compose.onNodeWithText("First thread").performClick()
        compose.waitUntil(5_000) { selected != null }
        assertEquals(ChatTarget.Bot(fixture.id, "first"), selected)
        assertEquals(1, dismissed)
        assertTrue(requests.none { it.method == "POST" })
    }

    @Test
    fun `task sheet highlights current thread only when allowSelectCurrent is false`() {
        var allowSelectCurrent by mutableStateOf(true)
        mount(fixture) {
            TaskSheet(
                Chat.BotChat(fixture),
                onDismiss = {},
                onSelectTask = {},
                allowSelectCurrent = allowSelectCurrent,
            )
        }
        val firstRowSemantics = hasAnyAncestor(hasTestTag("task-row.first")).and(isSelectable())
        val secondRowSemantics = hasAnyAncestor(hasTestTag("task-row.second")).and(isSelectable())

        compose.onNode(firstRowSemantics, useUnmergedTree = true).assertIsNotSelected()
        compose.onNode(secondRowSemantics, useUnmergedTree = true).assertIsNotSelected()

        compose.runOnIdle { allowSelectCurrent = false }
        compose.waitForIdle()

        compose.onNode(firstRowSemantics, useUnmergedTree = true).assertIsSelected()
        compose.onNode(secondRowSemantics, useUnmergedTree = true).assertIsNotSelected()
    }

    @Test
    fun `completed tab thread click navigates to the closed or archived thread and dismisses`() {
        val closer = ThreadCloser(botId = "pm", name = "Parker", at = 9.0)
        val mixed = fixture.copy(
            tasks = listOf(
                BotTask(threadId = "first", title = "First thread", createdAt = 0.0),
                BotTask(threadId = "closed-1", title = "Closed thread", createdAt = 0.0, closedBy = closer),
                BotTask(threadId = "arch-1", title = "Archived thread", createdAt = 0.0, archivedAt = 1.0),
            ),
        )
        var selected: ChatTarget? = null
        var dismissed = 0
        mount(mixed) {
            TaskSheet(
                Chat.BotChat(mixed),
                onDismiss = { dismissed++ },
                onSelectTask = { selected = it },
                allowSelectCurrent = true,
            )
        }
        compose.onNodeWithTag("task-sheet-tab-completed").performClick()
        compose.onNodeWithText("Closed thread").performClick()
        compose.waitUntil(5_000) { selected != null }
        assertEquals(ChatTarget.Bot(mixed.id, "closed-1"), selected)
        assertEquals(1, dismissed)
    }

    @Test
    fun `archived thread in completed tab navigates when allowSelectCurrent is enabled`() {
        val mixed = fixture.copy(
            tasks = listOf(
                BotTask(threadId = "first", title = "First thread", createdAt = 0.0),
                BotTask(threadId = "arch-1", title = "Archived thread", createdAt = 0.0, archivedAt = 1.0),
            ),
        )
        var selected: ChatTarget? = null
        var dismissed = 0
        mount(mixed) {
            TaskSheet(
                Chat.BotChat(mixed),
                onDismiss = { dismissed++ },
                onSelectTask = { selected = it },
                allowSelectCurrent = true,
            )
        }
        compose.onNodeWithTag("task-sheet-tab-completed").performClick()
        compose.onNodeWithText("Archived thread").performClick()
        compose.waitUntil(5_000) { selected != null }
        assertEquals(ChatTarget.Bot(mixed.id, "arch-1"), selected)
        assertEquals(1, dismissed)
    }

    @Test
    fun `roster task sheet opens both the current thread and a completed thread`() {
        val closer = ThreadCloser(botId = "pm", name = "Parker", at = 9.0)
        val mixed = fixture.copy(
            tasks = listOf(
                BotTask(threadId = "first", title = "First thread", createdAt = 0.0),
                BotTask(threadId = "second", title = "Second thread", createdAt = 0.0),
                BotTask(threadId = "closed-1", title = "Closed thread", createdAt = 0.0, closedBy = closer),
            ),
        )
        val navigator = CompanionNavigator()
        mount(mixed) {
            when (val destination = navigator.current) {
                is Destination.Conversation -> ChatScreen(
                    destination,
                    onResolved = { navigator.selectTask(destination, it) },
                    onBack = navigator::pop,
                    onOpenComputer = {},
                    onOpenOverview = {},
                )
                else -> RosterScreen(navigator)
            }
        }
        compose.onNodeWithText(mixed.name).performClick()
        compose.onNodeWithTag("task-sheet").assertIsDisplayed()
        compose.onNodeWithText("First thread").performClick()
        compose.waitUntil(5_000) { (navigator.current as? Destination.Chat)?.target?.threadId == "first" }
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithTag("task-sheet").fetchSemanticsNodes().isEmpty())

        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText(mixed.name).performClick()
        compose.onNodeWithTag("task-sheet-tab-completed").performClick()
        compose.onNodeWithText("Closed thread").performClick()
        compose.waitUntil(5_000) { (navigator.current as? Destination.Chat)?.target?.threadId == "closed-1" }
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithTag("task-sheet").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `roster opens chat directly without popup when bot only has main thread even with a closed thread`() {
        val closer = ThreadCloser(botId = "pm", name = "Parker", at = 9.0)
        val singleOpen = fixture.copy(
            tasks = listOf(
                BotTask(threadId = "first", title = "First thread", createdAt = 0.0),
                BotTask(threadId = "closed-1", title = "Closed thread", createdAt = 0.0, closedBy = closer),
            ),
        )
        val navigator = CompanionNavigator()
        mount(singleOpen) {
            when (val destination = navigator.current) {
                is Destination.Conversation -> ChatScreen(
                    destination,
                    onResolved = { navigator.selectTask(destination, it) },
                    onBack = navigator::pop,
                    onOpenComputer = {},
                    onOpenOverview = {},
                )
                else -> RosterScreen(navigator)
            }
        }
        compose.onNodeWithText(singleOpen.name).performClick()
        compose.waitUntil(5_000) { (navigator.current as? Destination.Chat)?.target?.threadId == "first" }
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithTag("task-sheet").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("First thread").assertIsDisplayed()
    }

    @Test
    fun `the name pill opens the thread switcher and switches to the chosen thread`() {
        val navigator = CompanionNavigator(listOf(Destination.Roster, Destination.Chat(Chat.BotChat(fixture).target)))
        mount {
            when (val destination = navigator.current) {
                is Destination.Conversation -> ChatScreen(
                    destination = destination,
                    onResolved = { navigator.selectTask(destination, it) },
                    onBack = navigator::pop,
                    onOpenComputer = {},
                    onOpenOverview = {},
                    retainsDraft = navigator::retainsChatDraft,
                )
                else -> Text("Fixture Home")
            }
        }
        compose.onNodeWithTag("chat-name-pill").performClick()
        compose.onNodeWithTag("agent-profile-sheet").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithTag("task-sheet").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithTag("profile-task-row.second").performScrollTo().performClick()
        compose.waitUntil(5_000) {
            (navigator.current as? Destination.Chat)?.target?.threadId == "second"
        }
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithTag("agent-profile-sheet").fetchSemanticsNodes().isEmpty())
        assertTrue(requests.none { it.method == "POST" })
    }

    @Test
    fun `long pressing a tab in the tab strip opens the task sheet and switches threads`() {
        val navigator = CompanionNavigator(listOf(Destination.Roster, Destination.Chat(Chat.BotChat(fixture).target)))
        mount {
            when (val destination = navigator.current) {
                is Destination.Conversation -> ChatScreen(
                    destination = destination,
                    onResolved = { navigator.selectTask(destination, it) },
                    onBack = navigator::pop,
                    onOpenComputer = {},
                    onOpenOverview = {},
                    retainsDraft = navigator::retainsChatDraft,
                )
                else -> Text("Fixture Home")
            }
        }
        compose.onNodeWithText("First thread").performTouchInput { longClick() }
        compose.onNodeWithTag("task-sheet").assertIsDisplayed()
        compose.onNodeWithTag("task-row.second").performClick()
        compose.waitUntil(5_000) {
            (navigator.current as? Destination.Chat)?.target?.threadId == "second"
        }
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithTag("task-sheet").fetchSemanticsNodes().isEmpty())
        assertTrue(requests.none { it.method == "POST" })
    }

    @Test
    fun `agent profile sheet shows spinner instead of inline working label for working threads`() {
        val workingBot = fixture.copy(
            tasks = listOf(
                BotTask(
                    threadId = "first",
                    title = "Active thread",
                    createdAt = 0.0,
                    busy = true,
                    activity = "working",
                ),
                BotTask(threadId = "second", title = "Second thread", createdAt = 0.0),
            ),
        )
        mount(workingBot) {
            AgentProfileSheet(
                bot = workingBot,
                onDismiss = {},
            )
        }
        compose.onNodeWithTag("agent-profile-sheet").assertIsDisplayed()
        compose.onNodeWithTag("profile-task-row.first").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("profile-task-row-spinner.first").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("Working", substring = false).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("作業中", substring = false).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `an unread thread shows the new messages divider before the first unread message`() {
        val unreadBot = fixture.copy(
            unread = true,
            lastReadMessageId = "m1",
            messages = listOf(
                Message("m1", Message.Role.USER, Message.Kind.TEXT, 1.0, text = "Question"),
                Message("m2", Message.Role.BOT, Message.Kind.TEXT, 2.0, text = "Answer"),
            ),
            tasks = listOf(
                BotTask(
                    threadId = "first",
                    title = "First thread",
                    createdAt = 0.0,
                    unread = true,
                    lastReadMessageId = "m1",
                ),
                BotTask(threadId = "second", title = "Second thread", createdAt = 0.0),
            ),
        )
        mount(unreadBot) {
            ChatScreen(
                Destination.Chat(ChatTarget.Bot(unreadBot.id, "first")),
                onResolved = {},
                onBack = {},
                onOpenComputer = {},
                onOpenOverview = {},
            )
        }
        compose.onNodeWithText("Question").assertIsDisplayed()
        compose.onNodeWithTag("chat-transcript").performScrollToNode(hasTestTag("new-messages-divider"))
        compose.onNodeWithTag("new-messages-divider").assertIsDisplayed()
        compose.onNodeWithText("New messages").assertIsDisplayed()
    }

    @Test
    fun `the find bar searches this thread and steps through its hits`() {
        val hits = CopyOnWriteArrayList<SearchHit>()
        var closed = 0
        answerSearch = { request ->
            assertTrue(request.path!!.contains("q=needle"), request.path)
            assertTrue(request.path!!.contains("limit=100"), request.path)
            assertTrue(request.path!!.contains("threadId=first"), request.path)
            json(
                """{"hits":[
                  {"threadId":"first","messageId":"m1","at":1,"role":"user","kind":"text","snippet":"needle one","matchStart":0,"matchLength":6,"botId":"bot-1","name":"Scout","onActivePath":true},
                  {"threadId":"other","messageId":"x1","at":1,"role":"user","kind":"text","snippet":"needle other","matchStart":0,"matchLength":6,"botId":"bot-1","name":"Scout","onActivePath":true},
                  {"threadId":"first","messageId":"m2","at":2,"role":"bot","kind":"text","snippet":"needle two","matchStart":0,"matchLength":6,"botId":"bot-1","name":"Scout","onActivePath":true}
                ]}""",
            )
        }
        mount {
            ChatFindBar(threadId = "first", onClose = { closed++ }, onHit = { hits.add(it) }, debounceMillis = 0)
        }
        compose.onNodeWithTag("chat-find-input").performTextInput("needle")
        compose.waitUntil(5_000) { hits.size == 1 }
        compose.onNodeWithTag("chat-find-status").assertTextEquals("1 of 2")
        assertEquals("m1", hits.first().messageId)

        compose.onNodeWithTag("chat-find-next").performClick()
        compose.waitUntil(5_000) { hits.size == 2 }
        compose.onNodeWithTag("chat-find-status").assertTextEquals("2 of 2")
        assertEquals("m2", hits.last().messageId)

        compose.onNodeWithTag("chat-find-next").performClick()
        compose.waitUntil(5_000) { hits.size == 3 }
        compose.onNodeWithTag("chat-find-status").assertTextEquals("1 of 2")
        assertEquals("m1", hits.last().messageId)

        compose.onNodeWithTag("chat-find-previous").performClick()
        compose.waitUntil(5_000) { hits.size == 4 }
        compose.onNodeWithTag("chat-find-status").assertTextEquals("2 of 2")
        assertEquals("m2", hits.last().messageId)

        compose.onNodeWithTag("chat-find-close").performClick()
        assertEquals(1, closed)
    }

    private fun mount(
        bot: Bot = fixture,
        events: (Int) -> Flow<StreamFrame> = {
            flow {
                emit(StreamFrame(Frame.Hello(cursor = "fixture:1", resumed = false), seq = 1))
                awaitCancellation()
            }
        },
        content: @Composable () -> Unit,
    ) {
        scene = WiringScene(
            connection = Connection(id = "thread-fixture", name = "Offline fixture", host = "127.0.0.1", port = server.port),
            fleet = Fleet(listOf(bot), emptyList()),
            events = events,
        )
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides scene.environment) {
                CompanionTheme(darkTheme = false) {
                    val state by scene.session.state.collectAsState()
                    if (state.bot(bot.id) != null) content()
                }
            }
        }
        compose.runOnIdle { scene.session.connect() }
        compose.waitUntil(5_000) { scene.session.state.value.bot(bot.id) != null }
        compose.waitForIdle()
    }

    private fun waitForError() {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(unavailable).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun json(body: String): MockResponse = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody(body)
}
