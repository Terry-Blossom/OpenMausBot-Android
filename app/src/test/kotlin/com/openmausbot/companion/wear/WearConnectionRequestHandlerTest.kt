package com.openmausbot.companion.wear

import com.openmausbot.companion.core.TokenStore
import com.openmausbot.companion.wear.WearConnectionPublisher.PublishOutcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest

class WearConnectionRequestHandlerTest {
    @Test
    fun `connected with a found token force republishes and replies synced`() = runTest {
        val transport = FakeWearTransport()
        var now = 1_000L
        val publisher = WearConnectionPublisher(transport) { now }
        val connection = lanConnection()
        val secret = "device-secret-token"

        // First publish the same content so the dedupe state holds it.
        assertEquals(PublishOutcome.PUBLISHED, publisher.publish(connection, secret))
        assertEquals(1, transport.puts.size)

        val tokens = FakeTokenStore.returning(TokenStore.ReadResult.Found(secret))
        val handler = WearConnectionRequestHandler(tokens, publisher)
        now = 2_000L

        val status = handler.handle(connection = connection, unpaired = false, nodeId = "watch-node-1")

        assertEquals(WearConnectionContract.STATUS_SYNCED, status)
        assertEquals(listOf(connection.id), tokens.reads)
        assertEquals(2, transport.puts.size, "force must republish unchanged content for a watch request")
        assertEquals(transport.puts[0].fingerprint(), transport.puts[1].fingerprint())
        assertEquals(2_000L, transport.puts[1].updatedAt)
        assertEquals(0, transport.deletes)

        val sent = transport.messages.single()
        assertEquals("watch-node-1", sent.nodeId)
        assertEquals(WearConnectionContract.STATUS_PATH, sent.path)
        assertEquals("synced", sent.text)
        assertTrue(sent.body.contentEquals("synced".toByteArray(Charsets.UTF_8)))
        assertFalse(status.contains(secret))
        assertFalse(sent.text.contains(secret))
        assertFalse(transport.puts.last().toString().contains(secret))
    }

    @Test
    fun `connected in hosted https mode syncs too`() = runTest {
        val transport = FakeWearTransport()
        val publisher = WearConnectionPublisher(transport) { 50L }
        val tokens = FakeTokenStore.returning(TokenStore.ReadResult.Found("hosted-secret"))
        val handler = WearConnectionRequestHandler(tokens, publisher)

        val status = handler.handle(
            connection = hostedConnection(),
            unpaired = false,
            nodeId = "watch-node-hosted",
        )

        assertEquals(WearConnectionContract.STATUS_SYNCED, status)
        val payload = transport.puts.single()
        assertEquals("https://bot.example.com", payload.baseUrl)
        assertEquals("conn-hosted-1", payload.connectionId)
        assertEquals("synced", transport.messages.single().text)
    }

    @Test
    fun `no active connection clears the DataItem and replies unpaired`() = runTest {
        val transport = FakeWearTransport()
        val publisher = WearConnectionPublisher(transport) { 1L }
        val tokens = FakeTokenStore.returning(TokenStore.ReadResult.Found("should-not-be-read"))
        val handler = WearConnectionRequestHandler(tokens, publisher)

        val status = handler.handle(connection = null, unpaired = false, nodeId = "watch-node-2")

        assertEquals(WearConnectionContract.STATUS_UNPAIRED, status)
        assertEquals(1, transport.deletes)
        assertTrue(transport.puts.isEmpty())
        assertTrue(tokens.reads.isEmpty())
        val sent = transport.messages.single()
        assertEquals("watch-node-2", sent.nodeId)
        assertEquals(WearConnectionContract.STATUS_PATH, sent.path)
        assertEquals("unpaired", sent.text)
    }

    @Test
    fun `an Unpaired session clears even when a connection object is still present`() = runTest {
        val transport = FakeWearTransport()
        val publisher = WearConnectionPublisher(transport) { 1L }
        val tokens = FakeTokenStore.returning(TokenStore.ReadResult.Found("secret-token"))
        val handler = WearConnectionRequestHandler(tokens, publisher)

        val status = handler.handle(
            connection = lanConnection(),
            unpaired = true,
            nodeId = "watch-node-3",
        )

        assertEquals(WearConnectionContract.STATUS_UNPAIRED, status)
        assertEquals(1, transport.deletes)
        assertTrue(transport.puts.isEmpty())
        assertTrue(tokens.reads.isEmpty())
        assertEquals("unpaired", transport.messages.single().text)
    }

    @Test
    fun `a missing token replies unavailable without publishing or clearing`() = runTest {
        val transport = FakeWearTransport()
        val publisher = WearConnectionPublisher(transport) { 1L }
        val tokens = FakeTokenStore.returning(TokenStore.ReadResult.Missing)
        val handler = WearConnectionRequestHandler(tokens, publisher)

        val status = handler.handle(
            connection = lanConnection(),
            unpaired = false,
            nodeId = "watch-node-4",
        )

        assertEquals(WearConnectionContract.STATUS_UNAVAILABLE, status)
        assertEquals(listOf("conn-lan-1"), tokens.reads)
        assertTrue(transport.puts.isEmpty())
        assertEquals(0, transport.deletes)
        assertEquals("unavailable", transport.messages.single().text)
    }

    @Test
    fun `an unavailable token store replies unavailable`() = runTest {
        val transport = FakeWearTransport()
        val publisher = WearConnectionPublisher(transport) { 1L }
        val tokens = FakeTokenStore.returning(
            TokenStore.ReadResult.Unavailable(locked = true, message = "Keystore locked"),
        )
        val handler = WearConnectionRequestHandler(tokens, publisher)

        val status = handler.handle(
            connection = lanConnection(),
            unpaired = false,
            nodeId = "watch-node-5",
        )

        assertEquals(WearConnectionContract.STATUS_UNAVAILABLE, status)
        assertTrue(transport.puts.isEmpty())
        assertEquals(0, transport.deletes)
        assertEquals("unavailable", transport.messages.single().text)
    }

    @Test
    fun `a blank found token is treated as unavailable`() = runTest {
        val transport = FakeWearTransport()
        val publisher = WearConnectionPublisher(transport) { 1L }
        val tokens = FakeTokenStore.returning(TokenStore.ReadResult.Found("   "))
        val handler = WearConnectionRequestHandler(tokens, publisher)

        val status = handler.handle(lanConnection(), unpaired = false, nodeId = "watch-node-blank")

        assertEquals(WearConnectionContract.STATUS_UNAVAILABLE, status)
        assertTrue(transport.puts.isEmpty())
        assertEquals("unavailable", transport.messages.single().text)
    }

    @Test
    fun `a publish failure replies unavailable and never exposes the token`() = runTest {
        val transport = FakeWearTransport().apply { putResult = false }
        val publisher = WearConnectionPublisher(transport) { 1L }
        val secret = "super-secret-device-token"
        val tokens = FakeTokenStore.returning(TokenStore.ReadResult.Found(secret))
        val handler = WearConnectionRequestHandler(tokens, publisher)

        val status = handler.handle(lanConnection(), unpaired = false, nodeId = "watch-node-6")

        assertEquals(WearConnectionContract.STATUS_UNAVAILABLE, status)
        assertEquals(1, transport.puts.size)
        assertEquals(0, transport.deletes)
        val sent = transport.messages.single()
        assertEquals("unavailable", sent.text)
        assertFalse(status.contains(secret))
        assertFalse(sent.text.contains(secret))
        assertFalse(transport.puts.single().toString().contains(secret))
        assertFalse(handler.toString().contains(secret))
    }

    @Test
    fun `a clear failure still answers unpaired`() = runTest {
        val transport = FakeWearTransport().apply { deleteResult = false }
        val publisher = WearConnectionPublisher(transport) { 1L }
        val tokens = FakeTokenStore()
        val handler = WearConnectionRequestHandler(tokens, publisher)

        val status = handler.handle(connection = null, unpaired = false, nodeId = "watch-node-7")

        assertEquals(WearConnectionContract.STATUS_UNPAIRED, status)
        assertEquals(1, transport.deletes)
        assertEquals("unpaired", transport.messages.single().text)
    }

    @Test
    fun `an unexpected token read error replies unavailable without throwing`() = runTest {
        val transport = FakeWearTransport()
        val publisher = WearConnectionPublisher(transport) { 1L }
        val tokens = FakeTokenStore.failing(IllegalStateException("keystore broke"))
        val handler = WearConnectionRequestHandler(tokens, publisher)

        val status = handler.handle(lanConnection(), unpaired = false, nodeId = "watch-node-8")

        assertEquals(WearConnectionContract.STATUS_UNAVAILABLE, status)
        assertTrue(transport.puts.isEmpty())
        assertEquals("unavailable", transport.messages.single().text)
    }

    @Test
    fun `cancellation from the token store is rethrown and no status is sent`() = runTest {
        val transport = FakeWearTransport()
        val publisher = WearConnectionPublisher(transport) { 1L }
        val tokens = FakeTokenStore.cancellation()
        val handler = WearConnectionRequestHandler(tokens, publisher)

        assertFailsWith<CancellationException> {
            handler.handle(lanConnection(), unpaired = false, nodeId = "watch-node-9")
        }
        assertTrue(transport.messages.isEmpty())
        assertTrue(transport.puts.isEmpty())
    }

    @Test
    fun `cancellation from a forced publish is rethrown`() = runTest {
        val transport = FakeWearTransport().apply {
            putFailure = CancellationException("cancelled publish")
        }
        val publisher = WearConnectionPublisher(transport) { 1L }
        val tokens = FakeTokenStore.returning(TokenStore.ReadResult.Found("secret-token"))
        val handler = WearConnectionRequestHandler(tokens, publisher)

        assertFailsWith<CancellationException> {
            handler.handle(lanConnection(), unpaired = false, nodeId = "watch-node-10")
        }
        assertTrue(transport.messages.isEmpty())
    }

    @Test
    fun `a failed status reply is swallowed and the resolved status is still returned`() = runTest {
        val transport = FakeWearTransport().apply {
            messageFailure = IllegalStateException("no watch node")
        }
        val publisher = WearConnectionPublisher(transport) { 1L }
        val tokens = FakeTokenStore.returning(TokenStore.ReadResult.Found("secret-token"))
        val handler = WearConnectionRequestHandler(tokens, publisher)

        val status = handler.handle(lanConnection(), unpaired = false, nodeId = "watch-node-gone")

        assertEquals(WearConnectionContract.STATUS_SYNCED, status)
        assertEquals(1, transport.puts.size)
        assertTrue(transport.messages.isEmpty())
    }

    @Test
    fun `a missing node id still syncs but sends no reply`() = runTest {
        val transport = FakeWearTransport()
        val publisher = WearConnectionPublisher(transport) { 1L }
        val tokens = FakeTokenStore.returning(TokenStore.ReadResult.Found("secret-token"))
        val handler = WearConnectionRequestHandler(tokens, publisher)

        val status = handler.handle(lanConnection(), unpaired = false, nodeId = null)

        assertEquals(WearConnectionContract.STATUS_SYNCED, status)
        assertEquals(1, transport.puts.size)
        assertTrue(transport.messages.isEmpty())
    }
}
