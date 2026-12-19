package com.openmausbot.companion.core

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer

/** The message-scoped folder listing and folder-entry download routes. */
class MessageFolderClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: CompanionClient

    @BeforeTest
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = CompanionClient(requireNotNull(Connection.parse(server.url("/").toString())), "paired-token")
    }

    @AfterTest
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun listMessageFolderPostsListFolderAndDecodesTheFolderResponse() = runBlocking {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setHeader("x-openmausbot-folder", "1")
                .setBody(
                    """{"name":"Reports","entries":[{"name":"report.md","bytes":1234,"mime":"text/markdown"}],"truncated":false}""",
                ),
        )

        val listing = client.listMessageFolder("thread-1", "message-1", """C:\Users\alice\Reports""")

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/threads/thread-1/messages/message-1/file", request.path)
        assertEquals("Bearer paired-token", request.getHeader("Authorization"))
        val body = CompanionJson.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals(setOf("path", "listFolder"), body.keys)
        assertEquals("""C:\Users\alice\Reports""", body.getValue("path").jsonPrimitive.content)
        assertEquals("true", body.getValue("listFolder").jsonPrimitive.content)
        assertNotNull(listing)
        assertEquals("Reports", listing.name)
        assertEquals(listOf(MessageFolderEntry("report.md", 1234, "text/markdown")), listing.entries)
    }

    @Test
    fun aRegularFileAnswerIsNotMistakenForAFolder() = runBlocking {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "text/markdown")
                .setHeader("Content-Disposition", "attachment; filename=report.md")
                .setBody("# Report"),
        )

        val listing = client.listMessageFolder("thread-1", "message-1", "/Users/alice/report.md")

        val request = server.takeRequest()
        assertEquals("/api/threads/thread-1/messages/message-1/file", request.path)
        assertNull(listing)
    }

    @Test
    fun folderRefusalsSurfaceTheServersMessage() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":"that file is outside this conversation's workspace"}"""),
        )
        val error = assertFailsWith<APIError.Status> {
            client.listMessageFolder("thread-1", "message-1", "/etc/passwd")
        }
        assertEquals(403, error.code)
        assertEquals("that file is outside this conversation's workspace", error.message)
    }

    @Test
    fun nonLocalLinkIsRefusedBeforeNetworking() = runBlocking {
        assertFailsWith<APIError.BadUrl> {
            client.listMessageFolder("thread-1", "message-1", "https://example.com/folder")
        }
        assertFailsWith<APIError.BadUrl> {
            client.listMessageFolder("../thread", "message-1", "/tmp/folder")
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun downloadingAFolderEntryNamesTheEntryInTheBody() = runBlocking {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "text/markdown")
                .setHeader("Content-Disposition", "attachment; filename=report.md")
                .setBody("# Report"),
        )

        val file = client.downloadFile("thread-1", "message-1", "/Users/alice/Reports", entry = "report.md")

        val request = server.takeRequest()
        assertEquals("/api/threads/thread-1/messages/message-1/file", request.path)
        val body = CompanionJson.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals(setOf("path", "entry"), body.keys)
        assertEquals("/Users/alice/Reports", body.getValue("path").jsonPrimitive.content)
        assertEquals("report.md", body.getValue("entry").jsonPrimitive.content)
        assertEquals("report.md", file.filename)
    }

    @Test
    fun aFolderEntryThatCouldEscapeTheFolderIsRefusedBeforeNetworking() = runBlocking {
        assertFailsWith<APIError.BadUrl> {
            client.downloadFile("thread-1", "message-1", "/Users/alice/Reports", entry = "../secret.txt")
        }
        assertEquals(0, server.requestCount)

        server.enqueue(MockResponse().setHeader("Content-Type", "text/plain").setBody("x"))
        client.downloadFile("thread-1", "message-1", "/Users/alice/notes.txt")
        val body = CompanionJson.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals(setOf("path"), body.keys)
    }
}
