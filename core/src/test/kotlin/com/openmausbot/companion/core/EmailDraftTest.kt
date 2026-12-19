package com.openmausbot.companion.core

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.jsonObject
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer

class EmailDraftTest {
    private lateinit var server: MockWebServer

    @BeforeTest
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @AfterTest
    fun tearDown() {
        server.shutdown()
    }

    private fun json(body: String, code: Int = 200) = MockResponse()
        .setResponseCode(code)
        .setHeader("Content-Type", "application/json")
        .setBody(body)

    private fun client(): CompanionClient =
        CompanionClient(requireNotNull(Connection.parse(server.url("/").toString())), "device-token")

    @Test
    fun decodesEmailDraftCardsIncludingPartialAndSentFields() {
        val full = CompanionJson.decodeFromString<Message>(
            """{"id":"card-1","role":"bot","kind":"text","at":1,"text":"Draft saved in Gmail",
               "emailDraft":{"app":"gmail","draftId":"r-123","botId":"b1","to":["ana@example.com"],
               "cc":["cy@example.com"],"bcc":[],"subject":"Launch","body":"Ready to go.",
               "threadId":"gt-1","account":"work","url":"https://mail.google.com/mail/#drafts?compose=m-1"}}""",
        )
        val card = assertNotNull(full.emailDraft)
        assertEquals("gmail", card.app)
        assertEquals("r-123", card.draftId)
        assertEquals("b1", card.botId)
        assertEquals(listOf("ana@example.com"), card.to)
        assertEquals(listOf("cy@example.com"), card.cc)
        assertTrue(card.bcc.isEmpty())
        assertEquals("Launch", card.subject)
        assertEquals("Ready to go.", card.body)
        assertFalse(card.html)
        assertEquals("gt-1", card.threadId)
        assertEquals("work", card.account)
        assertEquals("https://mail.google.com/mail/#drafts?compose=m-1", card.url)
        assertNull(card.sentAt)
        assertFalse(card.isSent)

        val partial = CompanionJson.decodeFromString<Message>(
            """{"id":"card-2","role":"bot","kind":"text","emailDraft":{"draftId":"r-2","subject":"Hi"}}""",
        )
        val minimal = assertNotNull(partial.emailDraft)
        assertEquals("gmail", minimal.app)
        assertEquals("r-2", minimal.draftId)
        assertEquals("", minimal.botId)
        assertTrue(minimal.to.isEmpty() && minimal.cc.isEmpty() && minimal.bcc.isEmpty())
        assertEquals("Hi", minimal.subject)
        assertEquals("", minimal.body)
        assertFalse(minimal.html)
        assertNull(minimal.threadId)
        assertNull(minimal.account)
        assertNull(minimal.url)

        val sent = CompanionJson.decodeFromString<Message>(
            """{"id":"card-3","role":"bot","kind":"text","emailDraft":{"draftId":"r-3","sentAt":5,"html":true}}""",
        )
        val sentCard = assertNotNull(sent.emailDraft)
        assertEquals(5.0, sentCard.sentAt)
        assertTrue(sentCard.isSent)
        assertTrue(sentCard.html)
    }

    @Test
    fun aMalformedEmailDraftNeverDropsTheMessageOrItsNeighbours() {
        val messages = CompanionJson.decodeFromString(
            ResilientMessageListSerializer,
            """[
              {"id":"broken","role":"bot","kind":"text","at":1,"text":"Still here","emailDraft":{"to":42}},
              {"id":"good","role":"bot","kind":"text","at":2,"emailDraft":{"draftId":"r-9","subject":"Kept"}}
            ]""",
        )
        assertEquals(listOf("broken", "good"), messages.map(Message::id))
        assertEquals("Still here", messages.first().text)
        assertNull(messages.first().emailDraft)
        assertEquals("r-9", messages.last().emailDraft?.draftId)
    }

    @Test
    fun splitsTypedAddressesOnCommasSemicolonsAndNewlines() {
        assertEquals(
            listOf("ana@example.com", "ben@example.com", "cy@example.com", "dee@example.com"),
            splitAddresses(" ana@example.com, ben@example.com ;\n cy@example.com\n\n dee@example.com , "),
        )
        assertEquals(emptyList(), splitAddresses("  , ;\n "))
    }

    @Test
    fun clientPostsSendWithDraftIdAndBaseSnapshot() = runTest {
        server.enqueue(json("{}"))

        client().sendEmailDraft(
            threadId = "t1",
            messageId = "card-1",
            draftId = "r-123",
            base = EmailDraftEdit(
                to = listOf("ana@example.com"),
                cc = listOf("cy@example.com"),
                bcc = emptyList(),
                subject = "Launch",
                body = "Ready to go.",
            ),
        )

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals(EMAIL_DRAFT_PATH, request.path)
        assertEquals("Bearer device-token", request.getHeader("Authorization"))
        val body = CompanionJson.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("t1", body.getValue("threadId").toString().trim('"'))
        assertEquals("card-1", body.getValue("messageId").toString().trim('"'))
        assertEquals("send", body.getValue("action").toString().trim('"'))
        assertEquals("r-123", body.getValue("draftId").toString().trim('"'))
        assertFalse("draft" in body)
        val base = body.getValue("base").jsonObject
        assertEquals(
            """{"to":["ana@example.com"],"cc":["cy@example.com"],"bcc":[],"subject":"Launch","body":"Ready to go."}""",
            CompanionJson.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), base),
        )
    }

    @Test
    fun clientPostsSaveWithBaseAndTheWholeEditedDraft() = runTest {
        server.enqueue(json("{}"))

        client().saveEmailDraft(
            threadId = "t1",
            messageId = "card-1",
            base = EmailDraftEdit(
                to = listOf("ana@example.com"),
                cc = listOf("cy@example.com"),
                bcc = emptyList(),
                subject = "Launch",
                body = "Ready to go.",
            ),
            draft = EmailDraftEdit(
                to = listOf("ana@example.com", "ben@example.com"),
                cc = listOf("cy@example.com"),
                bcc = emptyList(),
                subject = "Launch (final)",
                body = "Ready to go.",
            ),
        )

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals(EMAIL_DRAFT_PATH, request.path)
        val body = CompanionJson.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("t1", body.getValue("threadId").toString().trim('"'))
        assertEquals("card-1", body.getValue("messageId").toString().trim('"'))
        assertEquals("save", body.getValue("action").toString().trim('"'))
        assertFalse("draftId" in body)
        val draft = body.getValue("draft").jsonObject
        assertEquals(
            """{"to":["ana@example.com","ben@example.com"],"cc":["cy@example.com"],"bcc":[],"subject":"Launch (final)","body":"Ready to go."}""",
            CompanionJson.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), draft),
        )
    }

    @Test
    fun gmailRefusalsCarryTheirMessageAndErrorKey() = runTest {
        val changed = "This draft changed in Gmail since you started editing, so nothing was saved."
        server.enqueue(json("""{"error":"$changed","errorKey":"serverError.emailDraft.changed"}""", 409))
        val refusal = assertFailsWith<APIError.Status> {
            client().saveEmailDraft("t1", "card-1", EmailDraftEdit(), EmailDraftEdit())
        }
        assertEquals(409, refusal.code)
        assertEquals(changed, refusal.message)
        assertEquals("serverError.emailDraft.changed", refusal.serverErrorKey)

        server.enqueue(json("""{"error":"Gmail refused: busy"}""", 502))
        val busy = assertFailsWith<APIError.Status> { client().sendEmailDraft("t1", "card-1", "r-1", EmailDraftEdit()) }
        assertEquals("Gmail refused: busy", busy.message)
        assertNull(busy.serverErrorKey)
    }

    @Test
    fun blankIdsAreRefusedBeforeNetworking() = runTest {
        assertFailsWith<APIError.BadUrl> { client().sendEmailDraft("", "card-1", "r-1", EmailDraftEdit()) }
        assertFailsWith<APIError.BadUrl> { client().saveEmailDraft("t1", " ", EmailDraftEdit(), EmailDraftEdit()) }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun sessionReportsEmailDraftSuccessAndFailureThroughOnePath() = runTest {
        val session = session()
        val base = EmailDraftEdit(listOf("ana@example.com"), emptyList(), emptyList(), "Launch", "Ready to go.")

        server.enqueue(json("{}"))
        val sent = session.sendEmailDraft("t1", "card-1", "r-123", base)
        assertTrue(sent.isSuccess)
        assertNull(session.actionError)
        val request = server.takeRequest()
        assertEquals("POST /api/email-draft", "${request.method} ${request.path}")

        server.enqueue(json("""{"error":"Gmail refused: busy"}""", 502))
        val failed = session.saveEmailDraft("t1", "card-1", base, base.copy(subject = "New"))
        val error = assertIs<APIError.Status>(failed.exceptionOrNull())
        assertEquals(502, error.code)
        assertEquals("Gmail refused: busy", error.message)
        assertEquals("Gmail refused: busy", session.actionError)
    }

    private suspend fun TestScope.session(): Session {
        val connection = requireNotNull(Connection.parse(server.url("/").toString()))
        return Session(
            scope = backgroundScope,
            connectionStore = object : ConnectionStore {
                override suspend fun load(): Connection = connection
                override suspend fun save(connection: Connection) = Unit
                override suspend fun clear() = Unit
                override suspend fun loadRegistry() = ConnectionRegistryRestore(
                    ConnectionRegistry(listOf(connection), connection.id),
                    migratedLegacyConnection = false,
                )
            },
            tokenStore = object : TokenStore {
                override suspend fun save(connectionId: String, token: String) = Unit
                override suspend fun read(connectionId: String): TokenStore.ReadResult =
                    TokenStore.ReadResult.Found("device-token")
                override suspend fun remove(connectionId: String) = Unit
            },
            onboardingStore = InMemoryOnboardingStore(),
            deviceNameProvider = { "Pixel" },
            eventsFn = { _, _, _ -> emptyFlow() },
            hydrateFn = { _, _ -> Fleet(emptyList(), emptyList()) },
        ).also { it.awaitRestored() }
    }
}
