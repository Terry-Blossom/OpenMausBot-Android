package com.openmausbot.companion.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.decodeFromString
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer

class JobExchangeTest {
    @Test
    fun `decodes PC JobGraph JSON ignoring unknown keys`() {
        val raw = """
            {
              "threadId": "t-root",
              "scope": "thread",
              "since": 1735488000000,
              "version": "v2",
              "unknownTopLevel": true,
              "nodes": [
                {
                  "id": "n-root",
                  "botId": "b-pm",
                  "botName": "PM",
                  "threadId": "t-root",
                  "status": "running",
                  "createdAt": 1000
                },
                {
                  "id": "n-dev",
                  "parentId": "n-root",
                  "botId": "b-dev",
                  "botName": "Dev",
                  "threadId": "t-dev",
                  "status": "running",
                  "question": "Implement batch 1",
                  "mode": "delegate",
                  "createdAt": 2000,
                  "startedAt": 2100,
                  "extraField": "ignored"
                }
              ],
              "needsInput": [
                {
                  "id": "n-dev",
                  "botId": "b-dev",
                  "botName": "Dev",
                  "threadId": "t-dev",
                  "question": "Need API key"
                }
              ]
            }
        """.trimIndent()

        val graph = CompanionJson.decodeFromString<JobGraph>(raw)
        assertEquals("t-root", graph.threadId)
        assertEquals("thread", graph.scope)
        assertEquals(1735488000000.0, graph.since)
        assertEquals("v2", graph.version)
        assertEquals(2, graph.nodes.size)
        assertEquals(1, graph.needsInput.size)
        assertEquals("Need API key", graph.needsInput.first().question)
    }

    @Test
    fun `exchanges filters root group and same-bot nodes and sorts active before settled`() {
        val graph = JobGraph(
            threadId = "t-root",
            nodes = listOf(
                // Root node (no parentId) -> skipped
                JobNode(id = "root", botId = "b-pm", botName = "PM", threadId = "t-root", status = "running", createdAt = 1.0),
                // Group node (non-blank groupId) -> skipped
                JobNode(id = "grp", parentId = "root", groupId = "g-1", botId = "b-a", botName = "A", threadId = "t-g", status = "running", createdAt = 2.0),
                // Same-bot node (parent.botId == node.botId) -> skipped
                JobNode(id = "self", parentId = "root", botId = "b-pm", botName = "PM", threadId = "t-self", status = "running", createdAt = 3.0),
                // Settled nodes with earlier timestamps
                JobNode(id = "done-1", parentId = "root", botId = "b-1", botName = "One", threadId = "t-1", status = "completed", createdAt = 10.0, finishedAt = 15.0, result = "ok"),
                JobNode(id = "exp-1", parentId = "root", botId = "b-2", botName = "Two", threadId = "t-2", status = "cancelled", outcome = "expired", createdAt = 11.0, finishedAt = 16.0),
                JobNode(id = "stop-1", parentId = "root", botId = "b-3", botName = "Three", threadId = "t-3", status = "failed", outcome = "stopped", createdAt = 12.0, finishedAt = 17.0),
                JobNode(id = "fail-1", parentId = "root", botId = "b-4", botName = "Four", threadId = "t-4", status = "failed", outcome = "error", createdAt = 13.0, finishedAt = 18.0, result = "boom"),
                // Active nodes with later timestamps
                JobNode(id = "wait-1", parentId = "root", botId = "b-5", botName = "Five", threadId = "t-5", status = "waiting", createdAt = 50.0),
                JobNode(id = "ask-1", parentId = "root", botId = "b-6", botName = "Six", threadId = "t-6", status = "queued", createdAt = 30.0),
                JobNode(id = "need-1", parentId = "root", botId = "b-7", botName = "Seven", threadId = "t-7", status = "running", createdAt = 40.0),
                JobNode(id = "need-2", parentId = "root", botId = "b-8", botName = "Eight", threadId = "t-8", status = "needs_input", createdAt = 45.0),
                JobNode(id = "res-1", parentId = "orphan", botId = "b-9", botName = "Nine", threadId = "t-9", status = "resume", createdAt = 60.0),
            ),
            needsInput = listOf(
                JobNeedsInput(id = "need-1", botId = "b-7", botName = "Seven", threadId = "t-7", question = "Approve?"),
            ),
        )

        val result = graph.exchanges(fallbackAskerName = "Fallback")
        assertEquals(
            listOf("ask-1", "need-1", "need-2", "wait-1", "res-1", "done-1", "exp-1", "stop-1", "fail-1"),
            result.map { it.id },
        )
        assertEquals(
            listOf(
                BotExchangeState.ASKING,
                BotExchangeState.NEEDS_YOU,
                BotExchangeState.NEEDS_YOU,
                BotExchangeState.WORKING,
                BotExchangeState.WORKING,
                BotExchangeState.ANSWERED,
                BotExchangeState.EXPIRED,
                BotExchangeState.STOPPED,
                BotExchangeState.FAILED,
            ),
            result.map { it.state },
        )
        // Active vs settled flag
        assertTrue(result.take(5).none { it.state.isSettled })
        assertTrue(result.drop(5).all { it.state.isSettled })
        // Fallback asker name when parent node is missing
        val orphan = result.first { it.id == "res-1" }
        assertNull(orphan.asker.botId)
        assertEquals("Fallback", orphan.asker.name)
        // Question falls back from needsInput
        val need1 = result.first { it.id == "need-1" }
        assertEquals("Approve?", need1.question)
    }

    @Test
    fun `toPopupState and toHandoffStatus map every exchange state`() {
        val asker = BotExchangeEndpoint(botId = "b-pm", name = "PM")
        val helper = BotExchangeEndpoint(botId = "b-dev", name = "Dev")

        fun make(id: String, state: BotExchangeState, result: String? = null) = BotExchange(
            id = id,
            asker = asker,
            helper = helper,
            threadId = "t-dev",
            state = state,
            createdAt = 100.0,
            finishedAt = if (state.isSettled) 200.0 else null,
            result = result,
        )

        val asking = make("e-ask", BotExchangeState.ASKING).toPopupState()
        assertEquals("PM", asking.requester)
        assertEquals("Dev", asking.target)
        assertEquals("b-pm", asking.requesterBotId)
        assertEquals("b-dev", asking.targetBotId)
        assertFalse(asking.generic)
        assertEquals(HandoffState.CLAIMED, asking.handoff?.state)

        val working = make("e-work", BotExchangeState.WORKING).toHandoffStatus()
        assertEquals(HandoffState.WORKING, working.state)
        assertNull(working.waitingOn)

        val needsYou = make("e-need", BotExchangeState.NEEDS_YOU).toHandoffStatus()
        assertEquals(HandoffState.WAITING, needsYou.state)
        assertEquals("person", needsYou.waitingOn?.kind)
        assertEquals(true, needsYou.waitingOn?.isPerson)

        val answered = make("e-done", BotExchangeState.ANSWERED).toHandoffStatus()
        assertEquals(HandoffState.DONE, answered.state)
        assertEquals(200.0, answered.at)

        val stopped = make("e-stop", BotExchangeState.STOPPED).toHandoffStatus()
        assertEquals(HandoffState.FAILED, stopped.state)
        assertEquals("stopped", stopped.why)

        val expired = make("e-exp", BotExchangeState.EXPIRED).toHandoffStatus()
        assertEquals(HandoffState.FAILED, expired.state)
        assertEquals("expired", expired.why)

        val failed = make("e-fail", BotExchangeState.FAILED, result = "timeout").toHandoffStatus()
        assertEquals(HandoffState.FAILED, failed.state)
        assertEquals("timeout", failed.why)
    }

    @Test
    fun `scopeExchangeMessages filters by handoff marker or time window fallback`() {
        val exchange = BotExchange(
            id = "ex-1",
            asker = BotExchangeEndpoint("b-pm", "PM"),
            helper = BotExchangeEndpoint("b-dev", "Dev"),
            threadId = "t-dev",
            state = BotExchangeState.ANSWERED,
            createdAt = 10_000.0,
            finishedAt = 20_000.0,
        )

        // Exact handoff marker stops at next non-steered user message
        val markedMessages = listOf(
            Message(id = "m0", role = Message.Role.USER, kind = Message.Kind.TEXT, at = 5_000.0, text = "old"),
            Message(
                id = "m1",
                role = Message.Role.USER,
                kind = Message.Kind.TEXT,
                at = 10_000.0,
                text = "request",
                handoff = HandoffStatus(id = "ex-1", state = HandoffState.WORKING),
            ),
            Message(id = "m2", role = Message.Role.BOT, kind = Message.Kind.TEXT, at = 12_000.0, text = "working"),
            Message(id = "m3", role = Message.Role.USER, kind = Message.Kind.TEXT, at = 13_000.0, steered = true, text = "steer"),
            Message(id = "m4", role = Message.Role.BOT, kind = Message.Kind.TEXT, at = 15_000.0, text = "reply"),
            Message(id = "m5", role = Message.Role.USER, kind = Message.Kind.TEXT, at = 16_000.0, text = "next turn"),
        )
        assertEquals(
            listOf("m1", "m2", "m3", "m4"),
            scopeExchangeMessages(markedMessages, exchange).map { it.id },
        )

        // Time window fallback with +/- 2000ms slack
        val timedMessages = listOf(
            Message(id = "t0", role = Message.Role.BOT, kind = Message.Kind.TEXT, at = 7_999.0),
            Message(id = "t1", role = Message.Role.BOT, kind = Message.Kind.TEXT, at = 8_000.0),
            Message(id = "t2", role = Message.Role.BOT, kind = Message.Kind.TEXT, at = 22_000.0),
            Message(id = "t3", role = Message.Role.BOT, kind = Message.Kind.TEXT, at = 22_001.0),
        )
        assertEquals(
            listOf("t1", "t2"),
            scopeExchangeMessages(timedMessages, exchange).map { it.id },
        )

        // Empty window falls back to last 20 messages
        val outside = (1..25).map { idx ->
            Message(id = "o$idx", role = Message.Role.BOT, kind = Message.Kind.TEXT, at = 50_000.0 + idx)
        }
        val fallback = scopeExchangeMessages(outside, exchange)
        assertEquals(20, fallback.size)
        assertEquals("o6", fallback.first().id)
        assertEquals("o25", fallback.last().id)
    }

    @Test
    fun `scopeExchangeMessages falls back when matched slice or window has no displayable text`() {
        val exchange = BotExchange(
            id = "ex-empty",
            asker = BotExchangeEndpoint("b-pm", "PM"),
            helper = BotExchangeEndpoint("b-dev", "Dev"),
            threadId = "t-dev",
            state = BotExchangeState.ANSWERED,
            createdAt = 10_000.0,
            finishedAt = 20_000.0,
        )

        // Matched handoff row has blank text and is followed by activity/compaction only;
        // fallback picks up the displayable reply within the window.
        val markedWithBlank = listOf(
            Message(
                id = "m-blank",
                role = Message.Role.USER,
                kind = Message.Kind.TEXT,
                at = 10_000.0,
                text = "   ",
                handoff = HandoffStatus(id = "ex-empty", state = HandoffState.WORKING),
            ),
            Message(id = "m-act", role = Message.Role.BOT, kind = Message.Kind.ACTIVITY, at = 11_000.0, text = "tool"),
            Message(id = "m-user", role = Message.Role.USER, kind = Message.Kind.TEXT, at = 12_000.0, text = "   "),
            Message(id = "m-reply", role = Message.Role.BOT, kind = Message.Kind.TEXT, at = 15_000.0, text = "Checked it."),
        )
        assertEquals(
            listOf("m-reply"),
            scopeExchangeMessages(markedWithBlank, exchange).map { it.id },
        )

        // Windowed slice has only activity/compaction/blank text; falls back to displayable messages.
        val windowNonTextOnly = listOf(
            Message(
                id = "old-peer",
                role = Message.Role.USER,
                kind = Message.Kind.TEXT,
                at = 5_000.0,
                text = "Please inspect.",
                peerAsk = PeerAsk(botId = "b-pm", name = "PM"),
            ),
            Message(id = "win-act", role = Message.Role.BOT, kind = Message.Kind.ACTIVITY, at = 12_000.0, text = "step"),
            Message(id = "win-comp", role = Message.Role.BOT, kind = Message.Kind.COMPACTION, at = 13_000.0, text = "comp"),
            Message(id = "win-blank", role = Message.Role.BOT, kind = Message.Kind.TEXT, at = 14_000.0, text = ""),
            Message(id = "late-reply", role = Message.Role.BOT, kind = Message.Kind.TEXT, at = 25_000.0, text = "All good."),
        )
        assertEquals(
            listOf("old-peer", "late-reply"),
            scopeExchangeMessages(windowNonTextOnly, exchange).map { it.id },
        )
    }

    @Test
    fun `client threadJob passes since query and returns null on 404 or 405`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val connection = requireNotNull(Connection.parse(server.url("/").toString()))
            val client = CompanionClient(connection, "tok")

            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"threadId":"t-1","version":"v1","nodes":[]}"""),
            )
            val graph = assertNotNull(client.threadJob("t-1", since = 1735488000000.0))
            assertEquals("t-1", graph.threadId)
            val req = server.takeRequest()
            assertEquals("GET", req.method)
            assertEquals("/api/threads/t-1/job?since=1735488000000", req.path)

            server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":"no route"}"""))
            assertNull(client.threadJob("t-1"))

            server.enqueue(MockResponse().setResponseCode(405).setBody("""{"error":"method not allowed"}"""))
            assertNull(client.threadJob("t-1"))
        }
    }
}
