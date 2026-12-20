package com.openmausbot.companion.wear

import com.openmausbot.companion.wear.WearConnectionPublisher.ClearOutcome
import com.openmausbot.companion.wear.WearConnectionPublisher.PublishOutcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.assertFailsWith

class WearConnectionPublisherTest {
    @Test
    fun `first publish sends the exact payload fields`() = runTest {
        val transport = FakeWearTransport()
        var now = 1_700_000_000_000L
        val publisher = WearConnectionPublisher(transport) { now }

        val outcome = publisher.publish(lanConnection(), "lan-secret-token")

        assertEquals(PublishOutcome.PUBLISHED, outcome)
        assertEquals(1, transport.puts.size)
        val payload = transport.puts.single()
        assertEquals(1, payload.version)
        assertEquals("conn-lan-1", payload.connectionId)
        assertEquals("http://192.168.1.20:8810", payload.baseUrl)
        assertEquals("Studio LAN", payload.serverName)
        assertEquals("lan-secret-token", payload.token)
        assertEquals(1_700_000_000_000L, payload.updatedAt)
        assertEquals(0, transport.deletes)
        assertTrue(transport.messages.isEmpty())
    }

    @Test
    fun `repeated identical content is skipped even when the clock advances`() = runTest {
        val transport = FakeWearTransport()
        var now = 1_000L
        val publisher = WearConnectionPublisher(transport) { now }

        assertEquals(PublishOutcome.PUBLISHED, publisher.publish(lanConnection(), "secret-token"))
        now = 5_000L
        assertEquals(
            PublishOutcome.SKIPPED_UNCHANGED,
            publisher.publish(lanConnection(), "secret-token"),
        )
        now = 9_000L
        // A fresh Connection instance with the same content is still unchanged.
        assertEquals(
            PublishOutcome.SKIPPED_UNCHANGED,
            publisher.publish(
                lanConnection(id = "conn-lan-1", name = "Studio LAN", host = "192.168.1.20", port = 8810),
                "secret-token",
            ),
        )

        assertEquals(1, transport.puts.size)
        assertEquals(1_000L, transport.puts.single().updatedAt)
    }

    @Test
    fun `changed content publishes again with a fresh timestamp`() = runTest {
        val transport = FakeWearTransport()
        var now = 1_000L
        val publisher = WearConnectionPublisher(transport) { now }

        assertEquals(PublishOutcome.PUBLISHED, publisher.publish(lanConnection(), "token-1"))
        now = 2_500L
        assertEquals(PublishOutcome.PUBLISHED, publisher.publish(lanConnection(), "token-2"))

        assertEquals(2, transport.puts.size)
        assertEquals("token-1", transport.puts[0].token)
        assertEquals("token-2", transport.puts[1].token)
        assertEquals(1_000L, transport.puts[0].updatedAt)
        assertEquals(2_500L, transport.puts[1].updatedAt)

        now = 3_000L
        assertEquals(
            PublishOutcome.PUBLISHED,
            publisher.publish(lanConnection(name = "Renamed LAN"), "token-2"),
        )
        assertEquals(3, transport.puts.size)
        assertEquals("Renamed LAN", transport.puts[2].serverName)
        assertEquals(3_000L, transport.puts[2].updatedAt)
    }

    @Test
    fun `a failed put does not poison dedupe and a later emission retries`() = runTest {
        val transport = FakeWearTransport()
        var now = 100L
        val publisher = WearConnectionPublisher(transport) { now }

        transport.putResult = false
        assertEquals(PublishOutcome.FAILED, publisher.publish(lanConnection(), "token"))
        assertEquals(1, transport.puts.size)

        now = 200L
        transport.putResult = true
        assertEquals(PublishOutcome.PUBLISHED, publisher.publish(lanConnection(), "token"))
        assertEquals(2, transport.puts.size)
        assertEquals(200L, transport.puts[1].updatedAt)

        now = 300L
        assertEquals(PublishOutcome.SKIPPED_UNCHANGED, publisher.publish(lanConnection(), "token"))
        assertEquals(2, transport.puts.size)
    }

    @Test
    fun `invalid payload is a failure and is never sent`() = runTest {
        val transport = FakeWearTransport()
        val publisher = WearConnectionPublisher(transport) { 1L }

        assertEquals(PublishOutcome.FAILED, publisher.publish(lanConnection(), "   "))
        assertEquals(PublishOutcome.FAILED, publisher.publish(lanConnection(), ""))
        assertTrue(transport.puts.isEmpty())
    }

    @Test
    fun `force republishes unchanged content with a newer updatedAt`() = runTest {
        val transport = FakeWearTransport()
        var now = 1_000L
        val publisher = WearConnectionPublisher(transport) { now }

        assertEquals(PublishOutcome.PUBLISHED, publisher.publish(lanConnection(), "token"))
        now = 4_000L
        assertEquals(
            PublishOutcome.PUBLISHED,
            publisher.publish(lanConnection(), "token", force = true),
        )
        assertEquals(2, transport.puts.size)
        assertEquals(transport.puts[0].fingerprint(), transport.puts[1].fingerprint())
        assertEquals(4_000L, transport.puts[1].updatedAt)

        // Dedupe still applies to the next ordinary emission.
        assertEquals(PublishOutcome.SKIPPED_UNCHANGED, publisher.publish(lanConnection(), "token"))
        assertEquals(2, transport.puts.size)
    }

    @Test
    fun `a failed forced publish forgets the old fingerprint so the next emission retries`() = runTest {
        val transport = FakeWearTransport()
        var now = 1_000L
        val publisher = WearConnectionPublisher(transport) { now }

        assertEquals(PublishOutcome.PUBLISHED, publisher.publish(lanConnection(), "token"))
        transport.putResult = false
        now = 2_000L
        assertEquals(
            PublishOutcome.FAILED,
            publisher.publish(lanConnection(), "token", force = true),
        )
        assertEquals(2, transport.puts.size)

        transport.putResult = true
        now = 3_000L
        assertEquals(PublishOutcome.PUBLISHED, publisher.publish(lanConnection(), "token"))
        assertEquals(3, transport.puts.size)
        assertEquals(3_000L, transport.puts[2].updatedAt)
    }

    @Test
    fun `clear deletes once and suppresses consecutive clears`() = runTest {
        val transport = FakeWearTransport()
        val publisher = WearConnectionPublisher(transport) { 1L }

        assertEquals(ClearOutcome.CLEARED, publisher.clear())
        assertEquals(1, transport.deletes)
        assertEquals(ClearOutcome.ALREADY_CLEARED, publisher.clear())
        assertEquals(ClearOutcome.ALREADY_CLEARED, publisher.clear())
        assertEquals(1, transport.deletes)
        assertTrue(transport.puts.isEmpty())
    }

    @Test
    fun `clear after publish deletes and publish after clear republishes the same content`() = runTest {
        val transport = FakeWearTransport()
        val publisher = WearConnectionPublisher(transport) { 1L }

        assertEquals(PublishOutcome.PUBLISHED, publisher.publish(lanConnection(), "token"))
        assertEquals(1, transport.puts.size)

        assertEquals(ClearOutcome.CLEARED, publisher.clear())
        assertEquals(1, transport.deletes)
        assertEquals(ClearOutcome.ALREADY_CLEARED, publisher.clear())
        assertEquals(1, transport.deletes)

        // Same content again: the clear reset the dedupe state, so this publishes.
        assertEquals(PublishOutcome.PUBLISHED, publisher.publish(lanConnection(), "token"))
        assertEquals(2, transport.puts.size)

        // A later clear must call delete again after that publish.
        assertEquals(ClearOutcome.CLEARED, publisher.clear())
        assertEquals(2, transport.deletes)
        assertEquals(ClearOutcome.ALREADY_CLEARED, publisher.clear())
        assertEquals(2, transport.deletes)
    }

    @Test
    fun `a failed delete does not mark the publisher cleared`() = runTest {
        val transport = FakeWearTransport()
        val publisher = WearConnectionPublisher(transport) { 1L }

        transport.deleteResult = false
        assertEquals(ClearOutcome.FAILED, publisher.clear())
        assertEquals(1, transport.deletes)

        transport.deleteResult = true
        assertEquals(ClearOutcome.CLEARED, publisher.clear())
        assertEquals(2, transport.deletes)
        assertEquals(ClearOutcome.ALREADY_CLEARED, publisher.clear())
        assertEquals(2, transport.deletes)
    }

    @Test
    fun `a publish failure after clear still leaves clear state accurate`() = runTest {
        val transport = FakeWearTransport()
        val publisher = WearConnectionPublisher(transport) { 1L }

        assertEquals(ClearOutcome.CLEARED, publisher.clear())
        transport.putResult = false
        assertEquals(PublishOutcome.FAILED, publisher.publish(lanConnection(), "token"))
        assertEquals(1, transport.puts.size)

        // The watch never received the failed publish, so a second clear is
        // still suppressed only if nothing is believed present — but a later
        // publish attempt retries because no fingerprint was recorded.
        transport.putResult = true
        assertEquals(PublishOutcome.PUBLISHED, publisher.publish(lanConnection(), "token"))
        assertEquals(2, transport.puts.size)
        assertEquals(ClearOutcome.CLEARED, publisher.clear())
        assertEquals(2, transport.deletes)
    }

    @Test
    fun `cancellation from put is rethrown and leaves dedupe state retryable`() = runTest {
        val transport = FakeWearTransport()
        val publisher = WearConnectionPublisher(transport) { 1L }

        transport.putFailure = CancellationException("cancelled")
        assertFailsWith<CancellationException> {
            publisher.publish(lanConnection(), "token")
        }
        assertEquals(0, transport.puts.size)

        transport.putFailure = null
        assertEquals(PublishOutcome.PUBLISHED, publisher.publish(lanConnection(), "token"))
        assertEquals(1, transport.puts.size)
    }

    @Test
    fun `non-cancellation transport exceptions become failures without throwing`() = runTest {
        val transport = FakeWearTransport()
        val publisher = WearConnectionPublisher(transport) { 1L }

        transport.putFailure = IllegalStateException("Play Services unavailable")
        assertEquals(PublishOutcome.FAILED, publisher.publish(lanConnection(), "token"))
        assertEquals(0, transport.puts.size)

        transport.deleteFailure = IllegalStateException("Play Services unavailable")
        assertEquals(ClearOutcome.FAILED, publisher.clear())
        assertEquals(0, transport.deletes)

        transport.messageFailure = IllegalStateException("no node")
        assertFalse(publisher.replyStatus("node-1", WearConnectionContract.STATUS_SYNCED))
    }

    @Test
    fun `cancellation from clear and replyStatus is rethrown`() = runTest {
        val transport = FakeWearTransport()
        val publisher = WearConnectionPublisher(transport) { 1L }

        transport.deleteFailure = CancellationException("cancelled delete")
        assertFailsWith<CancellationException> { publisher.clear() }
        assertEquals(0, transport.deletes)

        transport.messageFailure = CancellationException("cancelled message")
        assertFailsWith<CancellationException> {
            publisher.replyStatus("node-1", WearConnectionContract.STATUS_UNAVAILABLE)
        }
        assertTrue(transport.messages.isEmpty())
    }

    @Test
    fun `replyStatus sends UTF-8 bytes on the status path to the node`() = runTest {
        val transport = FakeWearTransport()
        val publisher = WearConnectionPublisher(transport) { 1L }

        assertTrue(publisher.replyStatus("watch-node-42", WearConnectionContract.STATUS_SYNCED))
        val synced = transport.messages.single()
        assertEquals("watch-node-42", synced.nodeId)
        assertEquals(WearConnectionContract.STATUS_PATH, synced.path)
        assertEquals("synced", synced.text)
        assertTrue(synced.body.contentEquals("synced".toByteArray(Charsets.UTF_8)))

        assertTrue(publisher.replyStatus("watch-node-42", WearConnectionContract.STATUS_UNPAIRED))
        assertTrue(publisher.replyStatus("watch-node-42", WearConnectionContract.STATUS_UNAVAILABLE))
        assertEquals(
            listOf("synced", "unpaired", "unavailable"),
            transport.messages.map { it.text },
        )

        transport.messageResult = false
        assertFalse(publisher.replyStatus("watch-node-42", WearConnectionContract.STATUS_SYNCED))
    }

    @Test
    fun `replyStatus skips a blank node id`() = runTest {
        val transport = FakeWearTransport()
        val publisher = WearConnectionPublisher(transport) { 1L }

        assertFalse(publisher.replyStatus("", WearConnectionContract.STATUS_SYNCED))
        assertFalse(publisher.replyStatus("   ", WearConnectionContract.STATUS_SYNCED))
        assertTrue(transport.messages.isEmpty())
    }
}
