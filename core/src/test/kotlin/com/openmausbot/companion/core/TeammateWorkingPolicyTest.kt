package com.openmausbot.companion.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TeammateWorkingPolicyTest {
    private val nova = Bot(id = "b-nova", threadId = "t-nova", name = "Nova")
    private val chat = Chat.BotChat(nova)

    private fun peerMessage(
        handoff: HandoffStatus?,
        id: String = "peer-1",
        at: Double = 10.0,
        peerName: String = "Scout",
        doneWhen: String? = null,
    ) = Message(
        id = id,
        role = Message.Role.USER,
        kind = Message.Kind.TEXT,
        at = at,
        text = "Please check the release checklist.",
        peerAsk = PeerAsk(botId = "b-scout", name = peerName),
        handoff = handoff,
        doneWhen = doneWhen,
    )

    private fun handoff(
        state: HandoffState,
        id: String = "h-1",
        at: Double = 10.0,
        why: String? = null,
        forPerson: HandoffForPerson? = null,
        waitingOn: HandoffWaitingOn? = null,
        doneWhen: String? = null,
    ) = HandoffStatus(id = id, state = state, at = at, why = why, forPerson = forPerson, waitingOn = waitingOn, doneWhen = doneWhen)

    // --- Header status: PC `teammatesWorking = !advanced && !bot.busy && waitingForTeammates` ---

    @Test
    fun `header status shows only when idle and waiting on teammates`() {
        assertFalse(TeammateWorkingPolicy.showsHeaderStatus(chat))

        val waiting = Chat.BotChat(nova.copy(waitingOnTeammate = true))
        assertTrue(TeammateWorkingPolicy.showsHeaderStatus(waiting))
        val waitingModern = Chat.BotChat(nova.copy(waitingForTeammates = true))
        assertTrue(TeammateWorkingPolicy.showsHeaderStatus(waitingModern))

        // A busy chat keeps its own working presence; the teammate status stays away.
        assertFalse(TeammateWorkingPolicy.showsHeaderStatus(Chat.BotChat(nova.copy(busy = true, waitingOnTeammate = true))))
        assertFalse(TeammateWorkingPolicy.showsHeaderStatus(Chat.BotChat(nova.copy(waitingOnTeammate = false))))
        assertEquals(false, Chat.RoomChat(Room(id = "r-1", threadId = "rt", name = "Room")).waitingForTeammates)
        assertFalse(TeammateWorkingPolicy.showsHeaderStatus(Chat.RoomChat(Room(id = "r-1", threadId = "rt", name = "Room", busyBotId = "b-nova"))))
    }

    // --- Active hand-off selection ---

    @Test
    fun `active handoff is the newest in-flight state and ignores settled states`() {
        val claimed = peerMessage(handoff(HandoffState.CLAIMED, id = "h-1", at = 10.0), id = "m1", at = 10.0)
        val working = peerMessage(handoff(HandoffState.WORKING, id = "h-2", at = 20.0), id = "m2", at = 20.0)
        val waiting = peerMessage(handoff(HandoffState.WAITING, id = "h-3", at = 30.0, waitingOn = HandoffWaitingOn("bot", "Kai")), id = "m3", at = 30.0)
        val done = peerMessage(handoff(HandoffState.DONE, id = "h-4", at = 40.0), id = "m4", at = 40.0)
        val failed = peerMessage(handoff(HandoffState.FAILED, id = "h-5", at = 50.0, why = "timeout"), id = "m5", at = 50.0)
        val unknown = peerMessage(handoff(HandoffState.UNKNOWN, id = "h-6", at = 60.0), id = "m6", at = 60.0)

        assertEquals("h-3", TeammateWorkingPolicy.activeHandoff(listOf(claimed, working, waiting, done, failed, unknown))?.id)
        assertEquals("h-2", TeammateWorkingPolicy.activeHandoff(listOf(claimed, working))?.id)
        assertEquals("h-1", TeammateWorkingPolicy.activeHandoff(listOf(claimed))?.id)
        assertNull(TeammateWorkingPolicy.activeHandoff(listOf(done, failed, unknown)))
        assertNull(TeammateWorkingPolicy.activeHandoff(listOf(peerMessage(null))))

        // Equal timestamps resolve to the later row, never the older one.
        val older = peerMessage(handoff(HandoffState.WORKING, id = "h-old", at = 20.0), id = "m1", at = 20.0)
        val newer = peerMessage(handoff(HandoffState.WAITING, id = "h-new", at = 20.0, waitingOn = HandoffWaitingOn("bot", "Kai")), id = "m2", at = 20.0)
        assertEquals("h-new", TeammateWorkingPolicy.activeHandoff(listOf(older, newer))?.id)
    }

    // --- Popup wording: PC keys + A ←→ B pair ---

    @Test
    fun `working handoff names the peer requester and this chat bot`() {
        val state = assertNotNull(
            TeammateWorkingPolicy.popup(chat, listOf(peerMessage(handoff(HandoffState.WORKING)))),
        )
        assertFalse(state.generic)
        assertEquals("Scout", state.requester)
        assertEquals("Nova", state.target)
        assertEquals("Scout ←→ Nova 作業中", state.headline(isJa = true))
        assertEquals("Scout ←→ Nova Working", state.headline(isJa = false))
        assertEquals(listOf("作業中"), state.details(isJa = true))
        assertEquals(listOf("Working"), state.details(isJa = false))
        assertFalse(state.hasDetails(isJa = false))
    }

    @Test
    fun `claimed and waiting states use the desktop state wording and waitingOn name`() {
        val claimed = assertNotNull(
            TeammateWorkingPolicy.popup(chat, listOf(peerMessage(handoff(HandoffState.CLAIMED)))),
        )
        assertEquals("Scout ←→ Nova 引き受け済み", claimed.headline(isJa = true))
        assertEquals("Scout ←→ Nova Claimed", claimed.headline(isJa = false))

        val waiting = assertNotNull(
            TeammateWorkingPolicy.popup(
                chat,
                listOf(peerMessage(handoff(HandoffState.WAITING, waitingOn = HandoffWaitingOn("bot", "Kai")))),
            ),
        )
        assertEquals("Scout", waiting.requester)
        assertEquals("Nova", waiting.target)
        assertEquals("Scout ←→ Nova Kai 待ち", waiting.headline(isJa = true))
        assertEquals("Scout ←→ Nova Waiting on Kai", waiting.headline(isJa = false))
        assertEquals(listOf("Kai 待ち"), waiting.details(isJa = true))
        assertEquals(listOf("Waiting on Kai"), waiting.details(isJa = false))
        assertEquals("Waiting on Kai", HandoffCopy.transcriptBadge(waiting.handoff!!, isJa = false))
    }

    @Test
    fun `when only the waited-on name is known the pill says waiting on name`() {
        val waiting = handoff(HandoffState.WAITING, waitingOn = HandoffWaitingOn("bot", "Kai"))
        // An outgoing bot row with no peer request: no confirmed pair is invented.
        val outgoing = Message(
            id = "bot-row",
            role = Message.Role.BOT,
            kind = Message.Kind.TEXT,
            at = 5.0,
            text = "Handing this to Kai.",
            handoff = waiting,
        )
        val state = assertNotNull(TeammateWorkingPolicy.popup(chat, listOf(outgoing)))
        assertNull(state.target)
        assertNull(state.pairLabel())
        assertEquals("Kai 待ち", state.headline(isJa = true))
        assertEquals("Waiting on Kai", state.headline(isJa = false))

        // Person waits fall back to waitingOnYou when unnamed, and name interpolation otherwise.
        val onYou = TeammateWorkingPolicy.popup(
            chat,
            listOf(outgoing.copy(handoff = handoff(HandoffState.WAITING, id = "h-you", waitingOn = HandoffWaitingOn("person", "")))),
        )!!
        assertEquals("あなたの対応待ち", onYou.headline(isJa = true))
        assertEquals("Waiting on you", onYou.headline(isJa = false))
        val onPerson = TeammateWorkingPolicy.popup(
            chat,
            listOf(outgoing.copy(handoff = handoff(HandoffState.WAITING, id = "h-person", waitingOn = HandoffWaitingOn("person", "Alex")))),
        )!!
        assertEquals("Alex 待ち", onPerson.headline(isJa = true))
        assertEquals("Waiting on Alex", onPerson.headline(isJa = false))
        val unnamedBot = TeammateWorkingPolicy.popup(
            chat,
            listOf(outgoing.copy(handoff = handoff(HandoffState.WAITING, id = "h-bot", waitingOn = HandoffWaitingOn("bot", "")))),
        )!!
        assertEquals("チームメイト待ち", unnamedBot.headline(isJa = true))
        assertEquals("Waiting on a teammate", unnamedBot.headline(isJa = false))

        // A working outgoing row may pair this bot with the waited-on bot.
        val workingOut = TeammateWorkingPolicy.popup(
            chat,
            listOf(outgoing.copy(handoff = handoff(HandoffState.WORKING, id = "h-work", waitingOn = HandoffWaitingOn("bot", "Kai")))),
        )!!
        assertEquals("Nova ←→ Kai 作業中", workingOut.headline(isJa = true))
        assertEquals("Nova ←→ Kai Working", workingOut.headline(isJa = false))

        // Identical names never produce "Nova ←→ Nova".
        val self = TeammateWorkingPolicy.popup(
            chat,
            listOf(peerMessage(handoff(HandoffState.WORKING, id = "h-self"), peerName = "Nova")),
        )!!
        assertNull(self.pairLabel())
        assertEquals("作業中", self.headline(isJa = true))
        assertEquals("Working", self.headline(isJa = false))
    }

    @Test
    fun `generic popup shows for idle waiting without a handoff and busy keeps only the working popup`() {
        val waitingChat = Chat.BotChat(nova.copy(waitingOnTeammate = true))
        val generic = assertNotNull(TeammateWorkingPolicy.popup(waitingChat, emptyList()))
        assertTrue(generic.generic)
        assertNull(generic.handoff)
        assertEquals("チームメイトが作業中", generic.headline(isJa = true))
        assertEquals("Teammates working", generic.headline(isJa = false))
        assertTrue(generic.details(isJa = false).isEmpty())
        assertFalse(generic.hasDetails(isJa = false))

        assertNull(TeammateWorkingPolicy.popup(chat, emptyList()))
        assertNull(TeammateWorkingPolicy.popup(Chat.BotChat(nova.copy(busy = true, waitingOnTeammate = true)), emptyList()))

        // A settled handoff does not resurrect the popup without the waiting flag.
        assertNull(
            TeammateWorkingPolicy.popup(
                chat,
                listOf(
                    peerMessage(handoff(HandoffState.DONE, id = "h-done")),
                    peerMessage(handoff(HandoffState.FAILED, id = "h-fail", why = "timeout")),
                ),
            ),
        )
        // With the waiting flag, settled rows leave only the generic wording.
        val stillWaiting = assertNotNull(
            TeammateWorkingPolicy.popup(
                waitingChat,
                listOf(peerMessage(handoff(HandoffState.DONE, id = "h-done"))),
            ),
        )
        assertTrue(stillWaiting.generic)

        // An in-flight handoff still shows even while this chat is busy.
        val busyWithHandoff = Chat.BotChat(nova.copy(busy = true))
        val active = assertNotNull(
            TeammateWorkingPolicy.popup(
                busyWithHandoff,
                listOf(peerMessage(handoff(HandoffState.WORKING, id = "h-busy"))),
            ),
        )
        assertEquals("Scout ←→ Nova Working", active.headline(isJa = false))
    }

    // --- PC handoff copy keys ---

    @Test
    fun `transcript badge covers every desktop handoff key`() {
        assertEquals("引き受け済み", HandoffCopy.transcriptBadge(handoff(HandoffState.CLAIMED), true))
        assertEquals("Claimed", HandoffCopy.transcriptBadge(handoff(HandoffState.CLAIMED), false))
        assertEquals("作業中", HandoffCopy.transcriptBadge(handoff(HandoffState.WORKING), true))
        assertEquals("Working", HandoffCopy.transcriptBadge(handoff(HandoffState.WORKING), false))
        assertEquals("Kai 待ち", HandoffCopy.transcriptBadge(handoff(HandoffState.WAITING, waitingOn = HandoffWaitingOn("bot", "Kai")), true))
        assertEquals("Waiting on Kai", HandoffCopy.transcriptBadge(handoff(HandoffState.WAITING, waitingOn = HandoffWaitingOn("bot", "Kai")), false))
        assertEquals("完了", HandoffCopy.transcriptBadge(handoff(HandoffState.DONE), true))
        assertEquals("Done", HandoffCopy.transcriptBadge(handoff(HandoffState.DONE), false))
        assertEquals("失敗", HandoffCopy.transcriptBadge(handoff(HandoffState.FAILED), true))
        assertEquals("Failed", HandoffCopy.transcriptBadge(handoff(HandoffState.FAILED), false))
        assertEquals("失敗：タイムアウト", HandoffCopy.transcriptBadge(handoff(HandoffState.FAILED, why = "タイムアウト"), true))
        assertEquals("Failed: timed out", HandoffCopy.transcriptBadge(handoff(HandoffState.FAILED, why = "timed out"), false))
        assertNull(HandoffCopy.transcriptBadge(handoff(HandoffState.UNKNOWN), true))

        // chat.handoff.for / forPrivate
        val forPerson = handoff(HandoffState.DONE, forPerson = HandoffForPerson("Nova"))
        assertEquals("完了 · Nova 宛て", HandoffCopy.transcriptBadge(forPerson, true))
        assertEquals("Done · for Nova", HandoffCopy.transcriptBadge(forPerson, false))
        val privateFor = handoff(HandoffState.DONE, forPerson = HandoffForPerson("Nova", isPrivate = true))
        assertEquals("完了 · Nova 宛て（非公開）", HandoffCopy.transcriptBadge(privateFor, true))
        assertEquals("Done · for Nova (private)", HandoffCopy.transcriptBadge(privateFor, false))
        assertEquals("作業中 · Nova 宛て", HandoffCopy.transcriptBadge(handoff(HandoffState.WORKING, forPerson = HandoffForPerson("Nova")), true))
        assertEquals("Failed: boom · for Nova", HandoffCopy.transcriptBadge(handoff(HandoffState.FAILED, why = "boom", forPerson = HandoffForPerson("Nova")), false))
    }

    @Test
    fun `expanded details carry the done-when criteria the row or handoff sent`() {
        val withDoneWhen = TeammateWorkingPolicy.popup(
            chat,
            listOf(
                peerMessage(
                    handoff = handoff(HandoffState.WORKING, forPerson = HandoffForPerson("Nova")),
                    doneWhen = "All tests pass",
                ),
            ),
        )!!
        assertTrue(withDoneWhen.hasDetails(isJa = false))
        assertEquals(
            listOf("Working · for Nova", "Done when: All tests pass"),
            withDoneWhen.details(isJa = false),
        )
        assertEquals(
            listOf("作業中 · Nova 宛て", "完了の条件：すべてのテストが通る"),
            TeammateWorkingPolicy.popup(
                chat,
                listOf(
                    peerMessage(
                        handoff = handoff(HandoffState.WORKING, forPerson = HandoffForPerson("Nova"), doneWhen = "すべてのテストが通る"),
                    ),
                ),
            )!!.details(isJa = true),
        )

        // Failed lines stay out of the bottom popup (settled), but their state
        // model still carries the reason plus any done-when criteria.
        val failed = TeammatePopupState(
            handoff = handoff(HandoffState.FAILED, why = "network down"),
            doneWhen = "Respond to the person",
        )
        assertTrue(failed.hasDetails(isJa = false))
        assertEquals(
            listOf("Failed: network down", "Done when: Respond to the person"),
            failed.details(isJa = false),
        )

        // A plain working handoff offers no expansion.
        val plain = TeammateWorkingPolicy.popup(chat, listOf(peerMessage(handoff(HandoffState.WORKING))))!!
        assertFalse(plain.hasDetails(isJa = true))
    }

    @Test
    fun `desktop handoff copy keeps the verified Japanese and English strings`() {
        assertEquals("チームメイトが作業中", HandoffCopy.teammatesWorking(true))
        assertEquals("Teammates working", HandoffCopy.teammatesWorking(false))
        assertEquals("引き受け済み", HandoffCopy.claimed(true))
        assertEquals("Claimed", HandoffCopy.claimed(false))
        assertEquals("作業中", HandoffCopy.working(true))
        assertEquals("Working", HandoffCopy.working(false))
        assertEquals("完了", HandoffCopy.done(true))
        assertEquals("Done", HandoffCopy.done(false))
        assertEquals("失敗", HandoffCopy.failed(true))
        assertEquals("Failed", HandoffCopy.failed(false))
        assertEquals("Kai 待ち", HandoffCopy.waitingOnName("Kai", true))
        assertEquals("Waiting on Kai", HandoffCopy.waitingOnName("Kai", false))
        assertEquals("チームメイト待ち", HandoffCopy.waitingOnTeammate(true))
        assertEquals("Waiting on a teammate", HandoffCopy.waitingOnTeammate(false))
        assertEquals("あなたの対応待ち", HandoffCopy.waitingOnYou(true))
        assertEquals("Waiting on you", HandoffCopy.waitingOnYou(false))
        assertEquals("完了の条件：{criteria}", HandoffCopy.doneWhen("{criteria}", true))
        assertEquals("Done when: {criteria}", HandoffCopy.doneWhen("{criteria}", false))
        assertEquals("作業中 · Nova 宛て", HandoffCopy.forPerson("作業中", "Nova", isPrivate = false, isJa = true))
        assertEquals("作業中 · Nova 宛て（非公開）", HandoffCopy.forPerson("作業中", "Nova", isPrivate = true, isJa = true))
        assertEquals("Working · for Nova", HandoffCopy.forPerson("Working", "Nova", isPrivate = false, isJa = false))
        assertEquals("Working · for Nova (private)", HandoffCopy.forPerson("Working", "Nova", isPrivate = true, isJa = false))
    }
}
