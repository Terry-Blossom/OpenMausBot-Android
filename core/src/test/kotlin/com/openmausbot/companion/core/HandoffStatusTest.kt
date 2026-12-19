package com.openmausbot.companion.core

import kotlinx.serialization.decodeFromString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HandoffStatusTest {
    private fun decodeMessage(handoffJson: String): Message =
        CompanionJson.decodeFromString<Message>(
            """{"id":"m-1","role":"user","kind":"text","at":1000,"text":"Please check the release","handoff":$handoffJson}""",
        )

    @Test
    fun `decodes the PC handoffLine shape with defaults and unknown keys ignored`() {
        val page = CompanionJson.decodeFromString<ThreadPage>(
            """
            {
              "messages": [
                {
                  "id": "peer-1",
                  "role": "user",
                  "kind": "text",
                  "at": 1700000000000,
                  "parentId": "root-1",
                  "text": "Please check the release checklist.",
                  "peerAsk": {"botId": "bot-scout", "name": "Scout"},
                  "handoff": {
                    "id": "h-1",
                    "state": "working",
                    "at": 1700000001000,
                    "forPerson": {"name": "Nova", "private": true},
                    "extra": {"future": true}
                  },
                  "doneWhen": "The checklist is confirmed"
                },
                {
                  "id": "peer-2",
                  "role": "user",
                  "kind": "text",
                  "at": 1700000002000,
                  "parentId": "peer-1",
                  "text": "[From @Scout (bot) · message · ] Also verify the logs.",
                  "peerAsk": {"botId": "bot-scout", "name": "Scout"},
                  "handoff": {
                    "id": "h-2",
                    "state": "waiting",
                    "at": 1700000002500,
                    "waitingOn": {"kind": "bot", "name": "Kai"}
                  }
                }
              ],
              "hasMore": false,
              "activeLeafId": "peer-2"
            }
            """.trimIndent(),
        )
        assertEquals(2, page.messages.size)

        val working = page.messages[0]
        val first = assertNotNull(working.handoff)
        assertEquals("h-1", first.id)
        assertEquals(HandoffState.WORKING, first.state)
        assertEquals(1700000001000.0, first.at)
        assertTrue(first.state.isActive)
        assertEquals(HandoffForPerson(name = "Nova", isPrivate = true), first.forPerson)
        assertNull(first.waitingOn)
        assertEquals("The checklist is confirmed", working.doneWhen)
        assertEquals("Scout", working.peerAsk?.name)

        val waiting = page.messages[1]
        val second = assertNotNull(waiting.handoff)
        assertEquals(HandoffState.WAITING, second.state)
        assertTrue(second.state.isActive)
        val waitingOn = assertNotNull(second.waitingOn)
        assertEquals("bot", waitingOn.kind)
        assertEquals("Kai", waitingOn.name)
        assertTrue(waitingOn.isBot)
        assertFalse(waitingOn.isPerson)
        // Optional fields the wire omitted keep their defaults.
        assertNull(second.why)
        assertNull(second.forPerson)
        assertNull(second.doneWhen)
        assertEquals(0.0, decodeMessage("""{"id":"h-min"}""").handoff?.at)
    }

    @Test
    fun `every state including unknown and done and failed decodes permissively`() {
        assertEquals(HandoffState.CLAIMED, decodeMessage("""{"id":"h","state":"claimed","at":1}""").handoff?.state)
        assertEquals(HandoffState.WORKING, decodeMessage("""{"id":"h","state":"working","at":2}""").handoff?.state)
        assertEquals(HandoffState.WAITING, decodeMessage("""{"id":"h","state":"waiting","at":3}""").handoff?.state)
        assertEquals(HandoffState.DONE, decodeMessage("""{"id":"h","state":"done","at":4}""").handoff?.state)
        val failed = decodeMessage("""{"id":"h","state":"failed","at":5,"why":"upstream timeout"}""").handoff
        assertEquals(HandoffState.FAILED, failed?.state)
        assertEquals("upstream timeout", failed?.why)
        assertFalse(failed?.state?.isActive == true)
        // A newer desktop state stays decodable and settled rather than rejecting the row.
        val future = decodeMessage("""{"id":"h","state":"paused","at":6}""").handoff
        assertEquals(HandoffState.UNKNOWN, future?.state)
        // Missing state defaults to UNKNOWN and a minimal line still keeps its id.
        val minimal = decodeMessage("""{"id":"h-min"}""").handoff
        assertEquals(HandoffState.UNKNOWN, minimal?.state)
        assertEquals("h-min", minimal?.id)
        // A non-private forPerson is the default.
        val done = decodeMessage("""{"id":"h","state":"done","at":7,"forPerson":{"name":"Nova"}}""").handoff
        assertEquals(HandoffForPerson(name = "Nova", isPrivate = false), done?.forPerson)
        // Explicit nulls are tolerated as absent.
        val nulled = decodeMessage("""{"id":"h","state":null,"at":null,"why":null}""").handoff
        assertEquals(HandoffState.UNKNOWN, nulled?.state)
        assertEquals(0.0, nulled?.at)
    }

    @Test
    fun `a malformed handoff is dropped without losing the message or its peerAsk`() {
        val page = CompanionJson.decodeFromString<ThreadPage>(
            """
            {
              "messages": [
                {
                  "id": "peer-broken",
                  "role": "user",
                  "kind": "text",
                  "at": 1700000000000,
                  "parentId": "root-1",
                  "text": "[From @Scout (bot) · message · ] Can you check?",
                  "peerAsk": {"botId": "bot-scout", "name": "Scout"},
                  "handoff": "not-an-object"
                }
              ],
              "hasMore": false
            }
            """.trimIndent(),
        )
        val message = page.messages.single()
        assertEquals("peer-broken", message.id)
        assertEquals("Scout", message.peerAsk?.name)
        assertNull(message.handoff)
        assertFalse(message.isUserAuthored)
    }

    @Test
    fun `message patches apply late handoff transitions onto the existing peer row`() {
        val base = CompanionJson.decodeFromString<Frame>(
            """
            {"kind":"message","threadId":"t-1","message":{
              "id":"peer-1","role":"user","kind":"text","at":1000,
              "text":"Please check the release checklist.",
              "peerAsk":{"botId":"bot-scout","name":"Scout"}
            }}
            """.trimIndent(),
        )
        var state = CompanionState().apply(base)
        assertNull(state.transcript("t-1").single().handoff)
        assertEquals("Scout", state.transcript("t-1").single().peerAsk?.name)

        fun patch(handoff: String): Frame = CompanionJson.decodeFromString(
            """
            {"kind":"message.patch","threadId":"t-1","message":{
              "id":"peer-1","role":"user","kind":"text","at":1000,
              "text":"Please check the release checklist.",
              "peerAsk":{"botId":"bot-scout","name":"Scout"},
              "handoff":$handoff
            }}
            """.trimIndent(),
        )

        state = state.apply(patch("""{"id":"h-1","state":"claimed","at":1100}"""))
        assertEquals(HandoffState.CLAIMED, state.transcript("t-1").single().handoff?.state)
        state = state.apply(patch("""{"id":"h-1","state":"working","at":1200}"""))
        assertEquals(HandoffState.WORKING, state.transcript("t-1").single().handoff?.state)
        state = state.apply(patch("""{"id":"h-1","state":"waiting","at":1300,"waitingOn":{"kind":"bot","name":"Kai"}}"""))
        val waiting = assertNotNull(state.transcript("t-1").single().handoff)
        assertEquals(HandoffState.WAITING, waiting.state)
        assertEquals("Kai", waiting.waitingOn?.name)
        state = state.apply(patch("""{"id":"h-1","state":"done","at":1400}"""))
        assertEquals(HandoffState.DONE, state.transcript("t-1").single().handoff?.state)
        // The row is still a single peer request, not duplicated by its patches.
        assertEquals(1, state.transcript("t-1").size)
        assertEquals("Scout", state.transcript("t-1").single().peerAsk?.name)
    }

    @Test
    fun `Bot and task waiting spellings fold into the Chat waitingForTeammates flag`() {
        val modern = CompanionJson.decodeFromString<Bot>(
            """{"id":"b-nova","threadId":"main","name":"Nova","waitingForTeammates":true}""",
        )
        assertEquals(true, modern.waitingForTeammates)
        assertTrue(modern.forTask("main")!!.let { Chat.BotChat(it) }.waitingForTeammates)

        // The task spelling is the one current desktops send.
        val withTask = CompanionJson.decodeFromString<Bot>(
            """
            {"id":"b-nova","threadId":"main","name":"Nova","tasks":[
              {"threadId":"main","title":"Main","waitingForTeammates":true},
              {"threadId":"other","title":"Other","waitingForTeammates":false}
            ]}
            """.trimIndent(),
        )
        val mainBot = withTask.forTask("main")!!
        assertTrue(Chat.BotChat(mainBot).waitingForTeammates)
        assertEquals(true, mainBot.waitingOnTeammate)
        assertEquals(true, mainBot.waitingForTeammates)
        assertFalse(Chat.BotChat(withTask.forTask("other")!!).waitingForTeammates)

        // The older task spelling still counts, and folds into both bot fields.
        val legacy = withTask.copy(
            tasks = listOf(
                BotTask(threadId = "main", waitingOnTeammate = true),
                BotTask(threadId = "other", waitingForTeammates = false, waitingOnTeammate = false),
            ),
        )
        val legacyMain = legacy.forTask("main")!!
        assertTrue(Chat.BotChat(legacyMain).waitingForTeammates)
        assertEquals(true, legacyMain.waitingForTeammates)
        assertFalse(Chat.BotChat(legacy.forTask("other")!!).waitingForTeammates)

        // A room never carries a teammate wait.
        val room = Room(id = "r-1", threadId = "room-thread", name = "Room")
        assertFalse(Chat.RoomChat(room).waitingForTeammates)
    }
}
