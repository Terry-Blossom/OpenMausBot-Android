package com.openmausbot.companion.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.openmausbot.companion.core.Bot
import com.openmausbot.companion.core.BotExchangeState
import com.openmausbot.companion.core.Chat
import com.openmausbot.companion.core.Connection
import com.openmausbot.companion.core.Fleet
import com.openmausbot.companion.core.Frame
import com.openmausbot.companion.core.HandoffForPerson
import com.openmausbot.companion.core.HandoffState
import com.openmausbot.companion.core.HandoffStatus
import com.openmausbot.companion.core.HandoffWaitingOn
import com.openmausbot.companion.core.Message
import com.openmausbot.companion.core.PeerAsk
import com.openmausbot.companion.core.StreamFrame
import com.openmausbot.companion.core.TeammatePopupState
import com.openmausbot.companion.core.ToolActivity
import com.openmausbot.companion.core.target
import com.openmausbot.companion.storage.AppLanguage
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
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
@Config(sdk = [34])
class Issue53TeammateWorkingRenderTest {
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
    fun `exchange pill renders avatars, names, arrow, separator, status and expands done-when`() {
        val state = TeammatePopupState(
            requester = "Scout",
            target = "Nova",
            handoff = HandoffStatus(
                id = "h-1",
                state = HandoffState.WORKING,
                at = 1.0,
                doneWhen = "All tests pass",
            ),
            doneWhen = "All tests pass",
        )
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                TeammateWorkingPill(state = state, isJa = false)
            }
        }
        compose.onNodeWithTag("teammate-working-pill").assertIsDisplayed()
        compose.onNodeWithTag("teammate-working-pill").assertHeightIsEqualTo(32.dp)
        // Unresolved bots fall back to 20dp initial circle avatars.
        compose.onNodeWithTag("teammate-requester-avatar", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("S", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Scout", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("teammate-exchange-arrow", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("teammate-target-avatar", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("N", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Nova", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("·", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Working…", useUnmergedTree = true).assertIsDisplayed()

        compose.onNodeWithTag("teammate-working-pill").performClick()
        compose.onNodeWithText("Teammate hand-off").assertIsDisplayed()
        compose.onNodeWithText("Done when: All tests pass").assertIsDisplayed()
        // Collapses back to the pill.
        compose.onNodeWithTag("teammate-working-pill").performClick()
        compose.onNodeWithText("Teammate hand-off").assertDoesNotExist()
    }

    @Test
    fun `exchange pill uses Japanese waiting-on wording with resolved bot avatars and done-when`() {
        val scout = Bot(id = "b-scout", threadId = "t-scout", name = "Scout", color = "blue")
        val nova = Bot(id = "b-nova", threadId = "t-nova", name = "Nova", color = "green")
        val wiring = WiringScene(language = AppLanguage.JA).also { scene = it }
        val state = TeammatePopupState(
            requester = "Scout",
            target = "Nova",
            requesterBotId = scout.id,
            targetBotId = nova.id,
            handoff = HandoffStatus(
                id = "h-2",
                state = HandoffState.WAITING,
                at = 2.0,
                waitingOn = HandoffWaitingOn(kind = "bot", name = "Kai"),
            ),
            doneWhen = "すべてのテストが通る",
        )
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    TeammateWorkingPill(state = state, isJa = true, bots = listOf(scout, nova))
                }
            }
        }
        compose.onNodeWithTag("teammate-requester-avatar", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Scout", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("teammate-exchange-arrow", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("teammate-target-avatar", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Nova", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("·", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Kai 待ち", useUnmergedTree = true).assertIsDisplayed()
        // Resolved bots draw BotAvatar rather than the initial fallback letters.
        assertTrue(compose.onAllNodesWithText("S", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("N", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())

        compose.onNodeWithTag("teammate-working-pill").performClick()
        compose.onNodeWithText("チームメイトの作業").assertIsDisplayed()
        compose.onNodeWithText("完了の条件：すべてのテストが通る").assertIsDisplayed()
    }

    @Test
    fun `exchange pill hides settled and generic states`() {
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                Column {
                    TeammateWorkingPill(
                        state = TeammatePopupState(generic = true),
                        isJa = true,
                    )
                    TeammateWorkingPill(
                        state = TeammatePopupState(
                            requester = "Scout",
                            target = "Nova",
                            handoff = HandoffStatus(id = "h-done", state = HandoffState.DONE, at = 1.0),
                        ),
                        isJa = true,
                    )
                    TeammateWorkingPill(
                        state = TeammatePopupState(
                            requester = "Scout",
                            target = "Nova",
                            handoff = HandoffStatus(id = "h-failed", state = HandoffState.FAILED, at = 2.0, why = "timeout"),
                        ),
                        isJa = false,
                    )
                }
            }
        }
        assertTrue(compose.onAllNodesWithTag("teammate-working-pill", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `working bubble shows teammates working without elapsed timer or step count when busySince is null`() {
        val nova = Bot(id = "b-nova", threadId = "t-nova", name = "Nova", color = "green")
        val wiring = WiringScene(language = AppLanguage.JA).also { scene = it }
        val stepMessage = Message(
            id = "act-1",
            role = Message.Role.BOT,
            kind = Message.Kind.ACTIVITY,
            at = 1.0,
            tool = ToolActivity(name = "read_file", ok = true),
        )
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    WorkingBubble(
                        name = nova.name,
                        color = nova.color,
                        chat = Chat.BotChat(nova),
                        waitingOnTeammate = true,
                        teammatesWorking = true,
                        rawTranscript = listOf(stepMessage),
                        busySince = null,
                    )
                }
            }
        }
        compose.onNodeWithTag("working-bubble").assertIsDisplayed()
        compose.onNodeWithTag("teammates-working-dots", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("チームメイトが作業中", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("1 ステップ", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("0秒", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `chat screen merges waitingForTeammates into bottom working bubble without header or pill duplicates`() {
        val nova = Bot(
            id = "b-nova",
            threadId = "t-nova",
            name = "Nova",
            color = "green",
            busy = false,
            waitingForTeammates = true,
        )
        mountChat(
            bots = listOf(nova),
            targetBot = nova,
            threadBody = """{"messages":[{"id":"m-1","role":"user","kind":"text","at":1000,"text":"Check this please."}],"hasMore":false,"activeLeafId":"m-1"}""",
        )
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("working-bubble", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        assertTrue(compose.onAllNodesWithTag("teammates-working-chip", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithTag("teammate-working-pill", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertEquals(
            1,
            compose.onAllNodesWithText("チームメイトが作業中", useUnmergedTree = true).fetchSemanticsNodes().size,
        )
        assertTrue(compose.onAllNodesWithText("0秒", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `chat screen renders bottom-center exchange pill for active handoff without header chip`() {
        val scout = Bot(id = "b-scout", threadId = "t-scout", name = "Scout", color = "blue")
        val nova = Bot(
            id = "b-nova",
            threadId = "t-nova",
            name = "Nova",
            color = "green",
            busy = false,
            waitingForTeammates = false,
        )
        mountChat(
            bots = listOf(nova, scout),
            targetBot = nova,
            threadBody = """
                {
                  "messages": [
                    {
                      "id": "peer-1",
                      "role": "user",
                      "kind": "text",
                      "at": 1000,
                      "text": "Please check the release checklist.",
                      "peerAsk": {"botId": "b-scout", "name": "Scout"},
                      "handoff": {"id": "h-1", "state": "working", "at": 1001}
                    }
                  ],
                  "hasMore": false,
                  "activeLeafId": "peer-1"
                }
            """.trimIndent(),
        )
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("teammate-working-pill", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        assertTrue(compose.onAllNodesWithTag("teammates-working-chip", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithTag("working-bubble", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithTag("teammate-working-pill").assertHeightIsEqualTo(32.dp)
        compose.onNodeWithTag("teammate-requester-avatar", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("teammate-requester-name", useUnmergedTree = true).assertTextEquals("Scout")
        compose.onNodeWithTag("teammate-exchange-arrow", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("teammate-target-avatar", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("teammate-target-name", useUnmergedTree = true).assertTextEquals("Nova")
        compose.onNodeWithText("·", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("teammate-exchange-status", useUnmergedTree = true).assertTextEquals("作業中…")
        assertTrue(compose.onAllNodesWithTag("working-popup-pill", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `chat screen shows working popup pill above exchange pill when handoff has steps`() {
        val scout = Bot(id = "b-scout", threadId = "t-scout", name = "Scout", color = "blue")
        val nova = Bot(
            id = "b-nova",
            threadId = "t-nova",
            name = "Nova",
            color = "green",
            busy = false,
            waitingForTeammates = false,
        )
        mountChat(
            bots = listOf(nova, scout),
            targetBot = nova,
            threadBody = """
                {
                  "messages": [
                    {
                      "id": "peer-1",
                      "role": "user",
                      "kind": "text",
                      "at": 1000,
                      "text": "Please run the checks.",
                      "peerAsk": {"botId": "b-scout", "name": "Scout"},
                      "handoff": {"id": "h-1", "state": "working", "at": 1001}
                    },
                    {
                      "id": "act-1",
                      "parentId": "peer-1",
                      "role": "bot",
                      "kind": "activity",
                      "at": 1002,
                      "tool": {"name": "runCommand", "ok": true, "step": {"activity": "runCommand"}}
                    }
                  ],
                  "hasMore": false,
                  "activeLeafId": "act-1"
                }
            """.trimIndent(),
        )
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("teammate-working-pill", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        compose.onNodeWithTag("working-popup-pill").assertIsDisplayed()
        compose.onNodeWithText("1 ステップ", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("teammate-working-pill").assertIsDisplayed()
    }

    @Test
    fun `handoff badge renders the desktop state and for-person suffix`() {
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                Column {
                    HandoffStatusBadge(
                        handoff = HandoffStatus(
                            id = "h-3",
                            state = HandoffState.DONE,
                            at = 3.0,
                            forPerson = HandoffForPerson(name = "Nova", isPrivate = true),
                        ),
                        isJa = true,
                    )
                    HandoffStatusBadge(
                        handoff = HandoffStatus(
                            id = "h-4",
                            state = HandoffState.FAILED,
                            at = 4.0,
                            why = "timed out",
                        ),
                        isJa = false,
                    )
                }
            }
        }
        compose.onNodeWithText("完了 · Nova 宛て（非公開）").assertIsDisplayed()
        compose.onNodeWithText("Failed: timed out").assertIsDisplayed()
    }

    @Test
    fun `exchange pill calls onClick instead of expanding done-when when onClick is provided`() {
        var clicks = 0
        val state = TeammatePopupState(
            requester = "Scout",
            target = "Nova",
            handoff = HandoffStatus(
                id = "h-click",
                state = HandoffState.WORKING,
                at = 1.0,
                doneWhen = "All tests pass",
            ),
            doneWhen = "All tests pass",
        )
        compose.setContent {
            CompanionTheme(darkTheme = false) {
                TeammateWorkingPill(
                    state = state,
                    isJa = false,
                    onClick = { clicks++ },
                )
            }
        }
        compose.onNodeWithTag("teammate-working-pill").performClick()
        assertEquals(1, clicks)
        compose.onNodeWithText("Teammate hand-off").assertDoesNotExist()
    }

    @Test
    fun `working bubble with teammatesWorking invokes onTeammatesClick when tapped`() {
        val nova = Bot(id = "b-nova", threadId = "t-nova", name = "Nova", color = "green")
        val wiring = WiringScene(language = AppLanguage.JA).also { scene = it }
        var clicks = 0
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    WorkingBubble(
                        name = nova.name,
                        color = nova.color,
                        chat = Chat.BotChat(nova),
                        waitingOnTeammate = true,
                        teammatesWorking = true,
                        busySince = null,
                        onTeammatesClick = { clicks++ },
                    )
                }
            }
        }
        compose.onNodeWithText("チームメイトが作業中", useUnmergedTree = true).performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun `bot exchange dialog displays rounded pair header with avatars, scoped messages, and dismisses on close`() {
        val scout = Bot(id = "b-scout", threadId = "t-scout", name = "Scout", color = "blue")
        val nova = Bot(id = "b-nova", threadId = "t-nova", name = "Nova", color = "green")
        val wiring = WiringScene(language = AppLanguage.JA).also { scene = it }
        var dismissed = false
        val messages = listOf(
            Message(
                id = "m-ask",
                role = Message.Role.USER,
                kind = Message.Kind.TEXT,
                at = 1_700_000_000_000.0,
                text = "リリース手順を確認してください。",
                peerAsk = PeerAsk(botId = scout.id, name = scout.name),
            ),
            Message(
                id = "m-reply",
                role = Message.Role.BOT,
                kind = Message.Kind.TEXT,
                at = 1_700_000_030_000.0,
                text = "チェックリストを確認しています。",
            ),
        )
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    BotExchangeDialog(
                        askerName = scout.name,
                        helperName = nova.name,
                        bots = listOf(scout, nova),
                        askerBotId = scout.id,
                        helperBotId = nova.id,
                        statusLabel = "作業中…",
                        state = BotExchangeState.WORKING,
                        messages = messages,
                        isJa = true,
                        onDismiss = { dismissed = true },
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("bot-exchange-dialog").assertIsDisplayed()
        compose.onNodeWithTag("bot-exchange-dialog-header").assertIsDisplayed()
        compose.onNodeWithTag("bot-exchange-asker-avatar", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("bot-exchange-helper-avatar", useUnmergedTree = true).assertIsDisplayed()
        val askerBounds = compose.onNodeWithTag("bot-exchange-asker-name", useUnmergedTree = true)
            .assertTextEquals("Scout")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val helperBounds = compose.onNodeWithTag("bot-exchange-helper-name", useUnmergedTree = true)
            .assertTextEquals("Nova")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(askerBounds.width > 0f && askerBounds.height > 0f)
        assertTrue(helperBounds.width > 0f && helperBounds.height > 0f)
        assertTrue(compose.onAllNodesWithText("Scout", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("Nova", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithText("リリース手順を確認してください。").assertIsDisplayed()
        compose.onNodeWithText("チェックリストを確認しています。").assertIsDisplayed()

        compose.onNodeWithTag("bot-exchange-dialog-close").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun `bot exchange dialog resolves bot avatars by name when bot ids are missing`() {
        val scout = Bot(id = "b-scout", threadId = "t-scout", name = "Scout", color = "blue")
        val nova = Bot(id = "b-nova", threadId = "t-nova", name = "Nova", color = "green")
        val wiring = WiringScene(language = AppLanguage.JA).also { scene = it }
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    BotExchangeDialog(
                        askerName = "Scout",
                        helperName = "Nova",
                        bots = listOf(scout, nova),
                        askerBotId = null,
                        helperBotId = null,
                        statusLabel = "作業中…",
                        state = BotExchangeState.WORKING,
                        messages = emptyList(),
                        isJa = true,
                        onDismiss = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("bot-exchange-asker-avatar", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("bot-exchange-helper-avatar", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("bot-exchange-asker-name", useUnmergedTree = true).assertTextEquals("Scout").assertIsDisplayed()
        compose.onNodeWithTag("bot-exchange-helper-name", useUnmergedTree = true).assertTextEquals("Nova").assertIsDisplayed()
        // Resolved bots draw BotAvatar instead of single-letter fallback initials.
        assertTrue(compose.onAllNodesWithText("S", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("N", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `chat screen renders exchange pill from comm chip when waitingForTeammates is true`() {
        val kai = Bot(id = "b-kai", threadId = "t-kai", name = "Kai", color = "blue")
        val nova = Bot(
            id = "b-nova",
            threadId = "t-nova",
            name = "Nova",
            color = "green",
            busy = false,
            waitingForTeammates = true,
        )
        mountChat(
            bots = listOf(nova, kai),
            targetBot = nova,
            threadBody = """
                {
                  "messages": [
                    {
                      "id": "u-1",
                      "role": "user",
                      "kind": "text",
                      "at": 1000,
                      "text": "Ask Kai to check this."
                    },
                    {
                      "id": "c-1",
                      "role": "bot",
                      "kind": "activity",
                      "at": 1001,
                      "comm": {"groupId": "g-1", "withBotId": "b-kai", "withName": "Kai"}
                    }
                  ],
                  "hasMore": false,
                  "activeLeafId": "c-1"
                }
            """.trimIndent(),
        )
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("teammate-working-pill", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        compose.onNodeWithTag("teammate-requester-avatar", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("teammate-requester-name", useUnmergedTree = true).assertTextEquals("Nova")
        compose.onNodeWithTag("teammate-exchange-arrow", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("teammate-target-avatar", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("teammate-target-name", useUnmergedTree = true).assertTextEquals("Kai")
        compose.onNodeWithTag("teammate-exchange-status", useUnmergedTree = true).assertTextEquals("作業中…")
        // Both bots resolve from state.bots so no single-letter fallback initials appear.
        assertTrue(compose.onAllNodesWithText("N", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("K", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `bot exchange dialog header displays full Japanese names without teammate fallback`() {
        val architect = Bot(id = "b-arch", threadId = "t-arch", name = "アーキテクト", color = "blue")
        val builder = Bot(id = "b-build", threadId = "t-build", name = "ビルダー", color = "green")
        val wiring = WiringScene(language = AppLanguage.JA).also { scene = it }
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    BotExchangeDialog(
                        askerName = architect.name,
                        helperName = builder.name,
                        bots = listOf(architect, builder),
                        askerBotId = architect.id,
                        helperBotId = builder.id,
                        statusLabel = "作業中…",
                        state = BotExchangeState.WORKING,
                        messages = emptyList(),
                        fallbackQuestion = "仕様を実装してください。",
                        isJa = true,
                        onDismiss = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        val askerBounds = compose.onNodeWithTag("bot-exchange-asker-name", useUnmergedTree = true)
            .assertTextEquals("アーキテクト")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val helperBounds = compose.onNodeWithTag("bot-exchange-helper-name", useUnmergedTree = true)
            .assertTextEquals("ビルダー")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(askerBounds.width > 0f && askerBounds.height > 0f)
        assertTrue(helperBounds.width > 0f && helperBounds.height > 0f)
        assertTrue(compose.onAllNodesWithText("チームメイト", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `bot exchange dialog displays fallbackQuestion and fallbackResult instead of empty placeholder`() {
        val architect = Bot(id = "b-arch", threadId = "t-arch", name = "アーキテクト", color = "blue")
        val builder = Bot(id = "b-build", threadId = "t-build", name = "ビルダー", color = "green")
        val wiring = WiringScene(language = AppLanguage.JA).also { scene = it }
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    BotExchangeDialog(
                        askerName = architect.name,
                        helperName = builder.name,
                        bots = listOf(architect, builder),
                        askerBotId = architect.id,
                        helperBotId = builder.id,
                        statusLabel = "完了",
                        state = BotExchangeState.ANSWERED,
                        messages = listOf(
                            Message(
                                id = "act-only",
                                role = Message.Role.BOT,
                                kind = Message.Kind.ACTIVITY,
                                at = 1.0,
                                text = "tool",
                            ),
                        ),
                        fallbackQuestion = "仕様を確認してください。",
                        fallbackResult = "確認を完了しました。",
                        isJa = true,
                        onDismiss = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("仕様を確認してください。").assertIsDisplayed()
        compose.onNodeWithText("確認を完了しました。").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("まだメッセージはありません。").fetchSemanticsNodes().isEmpty())
    }

    private fun mountChat(
        bots: List<Bot>,
        targetBot: Bot,
        threadBody: String,
    ) {
        val mockServer = MockWebServer().also { server = it }
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path == "/api/instances" -> MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"instances":[]}""")
                request.path?.substringBefore('?')?.endsWith("/job") == true ->
                    MockResponse().setResponseCode(404)
                request.path?.startsWith("/api/threads/") == true -> MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody(threadBody)
                else -> MockResponse().setResponseCode(404)
            }
        }
        mockServer.start()
        val wiring = WiringScene(
            connection = Connection(
                id = "issue58-fixture",
                name = "Studio Mac",
                host = "127.0.0.1",
                port = mockServer.port,
            ),
            fleet = Fleet(bots, emptyList()),
            language = AppLanguage.JA,
            events = {
                flow {
                    emit(StreamFrame(Frame.Hello(cursor = "issue58:1", resumed = false), seq = 1))
                    awaitCancellation()
                }
            },
        ).also { scene = it }
        compose.setContent {
            CompositionLocalProvider(LocalCompanion provides wiring.environment) {
                CompanionTheme(darkTheme = false) {
                    Surface(Modifier.fillMaxSize()) {
                        ChatScreen(
                            destination = Destination.Chat(Chat.BotChat(targetBot).target),
                            onResolved = {},
                            onBack = {},
                            onOpenComputer = {},
                            onOpenOverview = {},
                        )
                    }
                }
            }
        }
        compose.runOnIdle { wiring.session.connect() }
        compose.waitUntil(5_000) { wiring.session.state.value.bot(targetBot.id) != null }
    }
}
