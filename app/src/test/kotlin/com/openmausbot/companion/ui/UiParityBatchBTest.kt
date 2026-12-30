package com.openmausbot.companion.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.openmausbot.companion.core.BotTask
import com.openmausbot.companion.core.Chat
import com.openmausbot.companion.core.Connection
import com.openmausbot.companion.core.DownloadedFile
import com.openmausbot.companion.core.Fleet
import com.openmausbot.companion.core.Frame
import com.openmausbot.companion.core.Message
import com.openmausbot.companion.core.OptionCard
import com.openmausbot.companion.core.StreamFrame
import com.openmausbot.companion.core.ThreadCloser
import com.openmausbot.companion.storage.AppLanguage
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-mdpi")
class UiParityBatchBTest {
    @get:Rule
    val compose = createComposeRule()

    private var server: MockWebServer? = null
    private var scene: WiringScene? = null

    @After
    fun cleanup() {
        scene?.let { wiring -> compose.runOnIdle { wiring.session.disconnect() } }
        server?.shutdown()
        scene = null
        server = null
    }

    @Test
    fun `botVisualStatus prioritizes waitingOnTeammate over busy needsAttention and unread`() {
        assertEquals(
            BotVisualStatus.TEAMMATE,
            botVisualStatus(busy = true, unread = true, needsAttention = true, waitingOnTeammate = true),
        )
        assertEquals(
            BotVisualStatus.WORKING,
            botVisualStatus(busy = true, unread = true, needsAttention = true, waitingOnTeammate = false),
        )
        assertEquals(
            BotVisualStatus.NEEDS_ATTENTION,
            botVisualStatus(busy = false, unread = true, needsAttention = true, waitingOnTeammate = false),
        )
        assertEquals(
            BotVisualStatus.COMPLETED,
            botVisualStatus(busy = false, unread = true, needsAttention = false, waitingOnTeammate = false),
        )
        assertEquals(
            BotVisualStatus.IDLE,
            botVisualStatus(busy = false, unread = false, needsAttention = false, waitingOnTeammate = false),
        )
    }

    @Test
    fun `mergeInboxItems orders forYou then activity then read and deduplicates by conversationId`() {
        val c1 = Chat.BotChat(bot(id = "b1", name = "One"))
        val c2 = Chat.BotChat(bot(id = "b2", name = "Two"))
        val c3 = Chat.BotChat(bot(id = "b3", name = "Three"))

        val merged = mergeInboxItems(
            forYouItems = listOf(ChatUpdate(c1, UpdateKind.NEEDS_YOU, "Needs approval")),
            activityItems = listOf(
                ChatUpdate(c1, UpdateKind.WORKING, "Duplicate lower priority"),
                ChatUpdate(c2, UpdateKind.WORKING, "Running command"),
            ),
            readItems = listOf(
                ChatUpdate(c2, UpdateKind.TO_REVIEW, "Duplicate settled"),
                ChatUpdate(c3, UpdateKind.TO_REVIEW, "Done item"),
            ),
        )

        assertEquals(listOf(c1.conversationId, c2.conversationId, c3.conversationId), merged.items.map { it.chat.conversationId })
        assertEquals(listOf("Needs approval", "Running command", "Done item"), merged.items.map { it.line })
        assertTrue(c1.conversationId in merged.markableIds)
        assertTrue(c2.conversationId in merged.markableIds)
        assertFalse(c3.conversationId in merged.markableIds)
    }

    @Test
    fun `classifyInboxSection prioritizes pending card and waiting-on-you then liveWorking then needsYou kind then recent`() {
        val pendingCard = OptionCard(title = "Approve", options = listOf("Yes", "No"))
        val idleChat = Chat.BotChat(bot(id = "b1", name = "One", busy = false))
        val waitingChat = Chat.BotChat(bot(id = "b2", name = "Two", busy = true).copy(activity = "waiting-on-you"))
        val workingChat = Chat.BotChat(bot(id = "b3", name = "Three", busy = true).copy(activity = "run_command"))

        assertEquals(
            InboxSection.NEEDS_YOU,
            classifyInboxSection(
                update = ChatUpdate(idleChat, UpdateKind.WORKING, "Needs approval", card = pendingCard),
                liveWorking = true,
            ),
        )
        assertEquals(
            InboxSection.NEEDS_YOU,
            classifyInboxSection(
                update = ChatUpdate(waitingChat, UpdateKind.WORKING, "Waiting on you"),
                liveWorking = true,
            ),
        )
        assertEquals(
            InboxSection.WORKING,
            classifyInboxSection(
                update = ChatUpdate(workingChat, UpdateKind.NEEDS_YOU, "Server note"),
                liveWorking = true,
            ),
        )
        assertEquals(
            InboxSection.NEEDS_YOU,
            classifyInboxSection(
                update = ChatUpdate(idleChat, UpdateKind.NEEDS_YOU, "Mentioned you"),
                liveWorking = false,
            ),
        )
        assertEquals(
            InboxSection.RECENT,
            classifyInboxSection(
                update = ChatUpdate(idleChat, UpdateKind.TO_REVIEW, "Done"),
                liveWorking = false,
            ),
        )
    }

    @Test
    fun `homeRow shows bot title when idle and ignores preview`() {
        val wiring = WiringScene(language = AppLanguage.JA).also { scene = it }
        val idleBot = bot(id = "b1", name = "Scout", title = "調査担当", busy = false).copy(description = "Fallback desc")
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    HomeRow(
                        chat = Chat.BotChat(idleBot),
                        preview = "Latest message preview should stay hidden",
                        time = "12:00",
                        face = MausState.IDLE,
                        waiting = false,
                        onClick = {},
                    )
                }
            }
        }
        compose.onNodeWithText("調査担当").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("Latest message preview should stay hidden").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `homeRow falls back to bot description when title is blank`() {
        val wiring = WiringScene(language = AppLanguage.JA).also { scene = it }
        val idleBot = bot(id = "b1", name = "Scout", title = "", busy = false).copy(description = "サポート担当")
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    HomeRow(
                        chat = Chat.BotChat(idleBot),
                        preview = "Hidden preview",
                        time = "12:00",
                        face = MausState.IDLE,
                        waiting = false,
                        onClick = {},
                    )
                }
            }
        }
        compose.onNodeWithText("サポート担当").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("Hidden preview").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `homeRow shows workingText when busy and overlays teammate wait dot when collaborating`() {
        val wiring = WiringScene(language = AppLanguage.JA).also { scene = it }
        val busyBot = bot(id = "b1", name = "Scout", title = "調査担当", busy = true)
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    HomeRow(
                        chat = Chat.BotChat(busyBot),
                        preview = "Old preview",
                        time = "12:01",
                        face = MausState.IDLE,
                        waiting = false,
                        workingText = "コマンドを実行中",
                        waitingOnTeammate = true,
                        onClick = {},
                    )
                }
            }
        }
        compose.onNodeWithText("コマンドを実行中").assertIsDisplayed()
        compose.onNodeWithTag("teammate-wait-dot", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("調査担当").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `homeRow busy without workingText defaults to localized working label and hides teammate dot when false`() {
        val wiring = WiringScene(language = AppLanguage.JA).also { scene = it }
        val busyBot = bot(id = "b1", name = "Scout", title = "調査担当", busy = true)
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    HomeRow(
                        chat = Chat.BotChat(busyBot),
                        preview = "Old preview",
                        time = "12:01",
                        face = MausState.IDLE,
                        waiting = false,
                        waitingOnTeammate = false,
                        onClick = {},
                    )
                }
            }
        }
        compose.onNodeWithText("作業中").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithTag("teammate-wait-dot", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `homeRow room chat keeps showing preview`() {
        val wiring = WiringScene(language = AppLanguage.JA).also { scene = it }
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    HomeRow(
                        chat = Chat.RoomChat(room(id = "r1")),
                        preview = "Room message preview",
                        time = "12:02",
                        face = MausState.IDLE,
                        waiting = false,
                        onClick = {},
                    )
                }
            }
        }
        compose.onNodeWithText("Room message preview").assertIsDisplayed()
    }

    @Test
    fun `homeHero displays teammate wait dot when task is waitingForTeammates`() {
        val wiring = WiringScene(language = AppLanguage.JA).also { scene = it }
        val heroBot = bot(id = "hero", name = "Chief", busy = true).copy(
            tasks = listOf(BotTask(threadId = "t-sub", waitingForTeammates = true)),
        )
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    HomeHero(bot = heroBot, face = MausState.IDLE, chief = true, onClick = {})
                }
            }
        }
        compose.onNodeWithTag("teammate-wait-dot", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `updatesSheet renders unified inbox header without three tabs`() {
        val mockServer = MockWebServer().also { server = it }
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/inbox" -> MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """{"rows":[{"id":"r-done","botId":"b2","threadId":"thread-b2","text":"Done summary text","tab":"done","done":true,"at":10.0}]}""",
                    )
                else -> MockResponse().setResponseCode(404)
            }
        }
        mockServer.start()

        val busyBot = bot(id = "b1", name = "Alpha", busy = true)
        val readBot = bot(id = "b2", name = "Beta", title = "Helper", busy = false)
        val wiring = WiringScene(
            connection = Connection(
                id = "inbox-fixture",
                name = "Studio Mac",
                host = "127.0.0.1",
                port = mockServer.port,
            ),
            fleet = Fleet(listOf(busyBot, readBot), emptyList()),
            language = AppLanguage.JA,
            events = {
                flow {
                    emit(StreamFrame(Frame.Hello(cursor = "inbox:1", resumed = false), seq = 1))
                    awaitCancellation()
                }
            },
        ).also { scene = it }

        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    UpdatesSheet(onOpen = {}, onDismiss = {})
                }
            }
        }
        compose.runOnIdle { wiring.session.connect() }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Alpha").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText("Done summary text").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        compose.onNodeWithText("受信ボックス").assertIsDisplayed()
        compose.onNodeWithText("1 件稼働中").assertIsDisplayed()
        compose.onNodeWithText("作業中 (1)").assertIsDisplayed()
        compose.onNodeWithText("最近の更新 (1)").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("要確認", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("あなた宛て").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("アクティビティ").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("既読").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("既読にする").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Mark read").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("メイン").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Main").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithTag("inbox-working-dot", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithTag("inbox-unread-dot", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Alpha").assertIsDisplayed()
        compose.onNodeWithText("Beta").assertIsDisplayed()
        compose.onNodeWithText("Done summary text").assertIsDisplayed()
    }

    @Test
    fun `updatesSheet shows unread dot only for unread recent items and omits mark read button`() {
        val mockServer = MockWebServer().also { server = it }
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/inbox" -> MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """{"rows":[{"id":"r-done","botId":"b3","threadId":"thread-b3","text":"Already read","tab":"done","done":true,"at":10.0}]}""",
                    )
                else -> MockResponse().setResponseCode(404)
            }
        }
        mockServer.start()

        val needsBot = bot(id = "b1", name = "Gamma", busy = false).copy(activity = "waiting-on-you")
        val unreadBot = bot(id = "b2", name = "Delta", busy = false).copy(unread = true, messages = emptyList())
        val readBot = bot(id = "b3", name = "Epsilon", busy = false).copy(unread = false)
        val emptyIdleRoom = room(id = "r-empty").copy(name = "全員", messages = emptyList(), unread = false)
        val wiring = WiringScene(
            connection = Connection(
                id = "inbox-sections-fixture",
                name = "Studio Mac",
                host = "127.0.0.1",
                port = mockServer.port,
            ),
            fleet = Fleet(listOf(needsBot, unreadBot, readBot), listOf(emptyIdleRoom)),
            language = AppLanguage.JA,
            events = {
                flow {
                    emit(StreamFrame(Frame.Hello(cursor = "inbox:4", resumed = false), seq = 1))
                    awaitCancellation()
                }
            },
        ).also { scene = it }

        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    UpdatesSheet(onOpen = {}, onDismiss = {})
                }
            }
        }
        compose.runOnIdle { wiring.session.connect() }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Gamma").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText("Delta").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText("Already read").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        compose.onNodeWithText("要確認 (1)").assertIsDisplayed()
        compose.onNodeWithText("最近の更新 (2)").assertIsDisplayed()
        compose.onNodeWithText("未読のメッセージ").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("全員").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("作業中", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("既読にする").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Mark read").fetchSemanticsNodes().isEmpty())
        assertEquals(1, compose.onAllNodesWithTag("inbox-unread-dot", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test
    fun `updatesSheet omits mark read and renders english section headers`() {
        val mockServer = MockWebServer().also { server = it }
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/inbox" -> MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"rows":[]}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        mockServer.start()

        val needsBot = bot(id = "b1", name = "Gamma", busy = false).copy(activity = "waiting-on-you")
        val unreadBot = bot(id = "b2", name = "Delta", busy = false).copy(unread = true)
        val wiring = WiringScene(
            connection = Connection(
                id = "inbox-en-fixture",
                name = "Studio Mac",
                host = "127.0.0.1",
                port = mockServer.port,
            ),
            fleet = Fleet(listOf(needsBot, unreadBot), emptyList()),
            language = AppLanguage.EN,
            events = {
                flow {
                    emit(StreamFrame(Frame.Hello(cursor = "inbox:5", resumed = false), seq = 1))
                    awaitCancellation()
                }
            },
        ).also { scene = it }

        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    UpdatesSheet(onOpen = {}, onDismiss = {})
                }
            }
        }
        compose.runOnIdle { wiring.session.connect() }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Gamma").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText("Delta").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        compose.onNodeWithText("Inbox").assertIsDisplayed()
        compose.onNodeWithText("1 active").assertIsDisplayed()
        compose.onNodeWithText("Needs you (1)").assertIsDisplayed()
        compose.onNodeWithText("Recent (1)").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("Working", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Mark read").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("既読にする").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `updatesSheet shows live working state and running thread labels even when server inbox row exists`() {
        val mockServer = MockWebServer().also { server = it }
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/inbox" -> MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """{"rows":[{"id":"r-info","botId":"b1","threadId":"thread-b1","text":"Server note for Alpha","tab":"needs-you","done":false,"at":20.0}]}""",
                    )
                else -> MockResponse().setResponseCode(404)
            }
        }
        mockServer.start()

        val busyBot = bot(id = "b1", name = "Alpha", busy = true).copy(
            activity = "run_command",
            waitingOnTeammate = true,
            tasks = listOf(
                BotTask(threadId = "thread-b1", title = "メイン", busy = true),
                BotTask(threadId = "t-sub", title = "API 修正", busy = true),
            ),
        )
        val idleBot = bot(id = "b2", name = "Beta", title = "Helper", busy = false).copy(
            tasks = listOf(BotTask(threadId = "thread-b2", title = "メイン", busy = false)),
        )
        val wiring = WiringScene(
            connection = Connection(
                id = "inbox-working-fixture",
                name = "Studio Mac",
                host = "127.0.0.1",
                port = mockServer.port,
            ),
            fleet = Fleet(listOf(busyBot, idleBot), emptyList()),
            language = AppLanguage.JA,
            events = {
                flow {
                    emit(StreamFrame(Frame.Hello(cursor = "inbox:2", resumed = false), seq = 1))
                    awaitCancellation()
                }
            },
        ).also { scene = it }

        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    UpdatesSheet(onOpen = {}, onDismiss = {})
                }
            }
        }
        compose.runOnIdle { wiring.session.connect() }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Alpha").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText("API 修正").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("メイン").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Main").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("API 修正").assertIsDisplayed()
        assertEquals(1, compose.onAllNodesWithText("Alpha").fetchSemanticsNodes().size)
        assertTrue(compose.onAllNodesWithText("チームと連絡中").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithTag("teammate-wait-dot", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithTag("inbox-working-indicator", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun `updatesSheet collapses multiple busy threads for the same bot into one row showing both thread labels`() {
        val mockServer = MockWebServer().also { server = it }
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/inbox" -> MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """{"rows":[{"id":"r-arch","botId":"arch","threadId":"thread-arch","text":"Server inbox row","tab":"needs-you","done":false,"at":30.0}]}""",
                    )
                else -> MockResponse().setResponseCode(404)
            }
        }
        mockServer.start()

        val architect = bot(id = "arch", name = "アーキテクト", busy = true).copy(
            activity = "run_command",
            tasks = listOf(
                BotTask(threadId = "thread-arch", title = "設計レビュー", busy = true),
                BotTask(threadId = "thread-arch-2", title = "API 修正", busy = true),
            ),
        )
        val wiring = WiringScene(
            connection = Connection(
                id = "inbox-dedup-fixture",
                name = "Studio Mac",
                host = "127.0.0.1",
                port = mockServer.port,
            ),
            fleet = Fleet(listOf(architect), emptyList()),
            language = AppLanguage.JA,
            events = {
                flow {
                    emit(StreamFrame(Frame.Hello(cursor = "inbox:3", resumed = false), seq = 1))
                    awaitCancellation()
                }
            },
        ).also { scene = it }

        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    UpdatesSheet(onOpen = {}, onDismiss = {})
                }
            }
        }
        compose.runOnIdle { wiring.session.connect() }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("アーキテクト").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText("設計レビュー").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText("API 修正").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        assertEquals(1, compose.onAllNodesWithText("アーキテクト").fetchSemanticsNodes().size)
        compose.onNodeWithText("設計レビュー").assertIsDisplayed()
        compose.onNodeWithText("API 修正").assertIsDisplayed()
    }

    @Test
    fun `updatesSheet preserves needsYou line without green spinner when sibling thread works and skips hidden bots`() {
        val mockServer = MockWebServer().also { server = it }
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/inbox" -> MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """{"rows":[{"id":"r-hidden","botId":"hidden-bot","threadId":"thread-hidden-bot","text":"Should stay hidden","tab":"needs-you","done":false,"at":20.0}]}""",
                    )
                "/api/threads/thread-b1/respond" -> MockResponse()
                    .setResponseCode(500)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"error":"respond failed"}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        mockServer.start()

        val approvalMessage = Message(
            id = "m-approval",
            role = Message.Role.BOT,
            kind = Message.Kind.OPTIONS,
            at = 10.0,
            card = OptionCard(
                title = "Approve command",
                subtitle = "Run git status?",
                options = listOf("Allow", "Deny"),
                requestId = "req-1",
                tool = "bash",
            ),
        )
        val needsBot = bot(id = "b1", name = "Alpha", busy = false).copy(
            messages = listOf(approvalMessage),
            tasks = listOf(
                BotTask(threadId = "thread-b1", title = "メイン", busy = false),
                BotTask(threadId = "t-sibling", title = "背景調査", busy = true, activity = "run_command"),
            ),
        )
        val hiddenBot = bot(id = "hidden-bot", name = "HiddenBot", busy = false).copy(hidden = true)
        val wiring = WiringScene(
            connection = Connection(
                id = "inbox-needs-you-fixture",
                name = "Studio Mac",
                host = "127.0.0.1",
                port = mockServer.port,
            ),
            fleet = Fleet(listOf(needsBot, hiddenBot), emptyList()),
            language = AppLanguage.JA,
            events = {
                flow {
                    emit(StreamFrame(Frame.Hello(cursor = "inbox:6", resumed = false), seq = 1))
                    awaitCancellation()
                }
            },
        ).also { scene = it }

        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    UpdatesSheet(onOpen = {}, onDismiss = {})
                }
            }
        }
        compose.runOnIdle { wiring.session.connect() }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Alpha").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText("Run git status?").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        compose.onNodeWithText("要確認 (1)").assertIsDisplayed()
        compose.onNodeWithText("Run git status?").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("コマンドを実行中").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithTag("inbox-working-indicator", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("HiddenBot").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Should stay hidden").fetchSemanticsNodes().isEmpty())

        compose.onNodeWithText("Allow").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("HTTP 500", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("respond failed", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `updatesSheet surfaces fetchInbox failure with inline retry`() {
        val mockServer = MockWebServer().also { server = it }
        val inboxCalls = AtomicInteger(0)
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/inbox" -> if (inboxCalls.incrementAndGet() == 1) {
                    MockResponse().setResponseCode(500)
                } else {
                    MockResponse()
                        .setHeader("Content-Type", "application/json")
                        .setBody(
                            """{"rows":[{"id":"r-ok","botId":"b1","threadId":"thread-b1","text":"Recovered row","tab":"done","done":true,"at":10.0}]}""",
                        )
                }
                else -> MockResponse().setResponseCode(404)
            }
        }
        mockServer.start()

        val readBot = bot(id = "b1", name = "Alpha", busy = false)
        val wiring = WiringScene(
            connection = Connection(
                id = "inbox-retry-fixture",
                name = "Studio Mac",
                host = "127.0.0.1",
                port = mockServer.port,
            ),
            fleet = Fleet(listOf(readBot), emptyList()),
            language = AppLanguage.JA,
            events = {
                flow {
                    emit(StreamFrame(Frame.Hello(cursor = "inbox:7", resumed = false), seq = 1))
                    awaitCancellation()
                }
            },
        ).also { scene = it }

        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    UpdatesSheet(onOpen = {}, onDismiss = {})
                }
            }
        }
        compose.runOnIdle { wiring.session.connect() }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("再試行").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("最新の受信ボックスを読み込めませんでした").assertIsDisplayed()
        compose.onNodeWithText("再試行").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Recovered row").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(compose.onAllNodesWithText("再試行").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `agentProfileSheet targets opened thread for startFresh and makeMainThread and filters conversations`() {
        val mockServer = MockWebServer().also { server = it }
        val recordedBodies = CopyOnWriteArrayList<Pair<String, String>>()
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val body = request.body.readUtf8()
                if (path.startsWith("/api/bots/b1")) {
                    recordedBodies += path to body
                }
                return when {
                    path == "/api/bots/b1/start-fresh" -> MockResponse().setResponseCode(200).setBody("{}")
                    path == "/api/bots/b1" && request.method == "PATCH" -> MockResponse()
                        .setHeader("Content-Type", "application/json")
                        .setBody(
                            """{"bot":{"id":"b1","threadId":"t-main","name":"Scout","title":"Helper","description":"","notifications":true,"color":"green","unread":false,"modelSelection":{"instanceId":"instance-1","model":"model-1"},"createdAt":0.0}}""",
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        mockServer.start()

        val canonicalBot = bot(id = "b1", name = "Scout", busy = false).copy(
            threadId = "t-main",
            tasks = listOf(
                BotTask(threadId = "t-main", title = "Main", createdAt = 1.0),
                BotTask(threadId = "t-opened", title = "Opened subthread", createdAt = 2.0),
                BotTask(threadId = "t-archived", title = "Archived thread", createdAt = 3.0, archivedAt = 100.0),
                BotTask(threadId = "t-closed", title = "Closed thread", createdAt = 4.0, closedBy = ThreadCloser("b1", "Scout", 100.0)),
                BotTask(threadId = "t-routine", title = "Routine run", createdAt = 5.0, routineRunId = "run-1"),
            ),
        )
        val openedThreadBot = canonicalBot.copy(threadId = "t-opened")
        val wiring = WiringScene(
            connection = Connection(
                id = "profile-thread-fixture",
                name = "Studio Mac",
                host = "127.0.0.1",
                port = mockServer.port,
            ),
            fleet = Fleet(listOf(canonicalBot), emptyList()),
            language = AppLanguage.EN,
            events = {
                flow {
                    emit(StreamFrame(Frame.Hello(cursor = "profile:1", resumed = false), seq = 1))
                    awaitCancellation()
                }
            },
        ).also { scene = it }

        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    AgentProfileSheet(bot = openedThreadBot, onDismiss = {})
                }
            }
        }
        compose.runOnIdle { wiring.session.connect() }
        compose.waitForIdle()

        compose.onNodeWithTag("profile-task-row.t-opened").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("profile-task-row.t-main").performScrollTo().assertIsDisplayed()
        assertTrue(compose.onAllNodesWithTag("profile-task-row.t-archived").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithTag("profile-task-row.t-closed").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithTag("profile-task-row.t-routine").fetchSemanticsNodes().isEmpty())

        compose.onNodeWithText("Set as main thread").performScrollTo().performClick()
        compose.waitUntil(5_000) {
            recordedBodies.any { (path, body) ->
                path == "/api/bots/b1" && body.contains("\"mainThreadChoice\":\"t-opened\"")
            }
        }
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("Start fresh") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithText("Start fresh").performScrollTo().performClick()
        compose.waitUntil(5_000) {
            recordedBodies.any { (path, body) ->
                path == "/api/bots/b1/start-fresh" && body.contains("\"threadId\":\"t-opened\"")
            }
        }
    }

    @Test
    fun `filePreviews rejects empty data sanitizes filename and clear keeps sibling previews`() = runBlocking {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        FilePreviews.startStaleCleanup(context, this)

        val first = FilePreviews(context)
        val second = FilePreviews(context)

        val emptyResult = first.store(DownloadedFile(ByteArray(0), "empty.txt", "text/plain"), first.beginRequest())
        assertNull(emptyResult)

        val firstItem = first.store(
            DownloadedFile("hello".toByteArray(), "../../evil.txt", "text/plain"),
            first.beginRequest(),
        )
        val secondItem = second.store(
            DownloadedFile("world".toByteArray(), "keep.txt", "text/plain"),
            second.beginRequest(),
        )
        assertNotNull(firstItem)
        assertNotNull(secondItem)
        assertEquals("evil.txt", firstItem.filename)
        assertTrue(firstItem.file.exists())
        assertTrue(secondItem.file.exists())

        first.clear()
        assertFalse(firstItem.file.exists())
        assertTrue(secondItem.file.exists())

        second.clear()
        assertFalse(secondItem.file.exists())
    }
}
