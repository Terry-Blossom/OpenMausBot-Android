package com.openmausbot.companion.wear

import com.openmausbot.companion.core.Connection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pins the wire values shared with the Wear OS module's contract. */
class WearConnectionContractTest {
    @Test
    fun `paths version and keys match the shared contract`() {
        assertEquals("/openmausbot/connection/v1", WearConnectionContract.DATA_PATH)
        assertEquals("/openmausbot/connection/request", WearConnectionContract.REQUEST_PATH)
        assertEquals("/openmausbot/connection/status", WearConnectionContract.STATUS_PATH)
        assertEquals(1, WearConnectionContract.PAYLOAD_VERSION)

        assertEquals("version", WearConnectionContract.KEY_VERSION)
        assertEquals("connectionId", WearConnectionContract.KEY_CONNECTION_ID)
        assertEquals("baseUrl", WearConnectionContract.KEY_BASE_URL)
        assertEquals("serverName", WearConnectionContract.KEY_SERVER_NAME)
        assertEquals("token", WearConnectionContract.KEY_TOKEN)
        assertEquals("updatedAt", WearConnectionContract.KEY_UPDATED_AT)
    }

    @Test
    fun `status strings are the exact UTF-8 bodies the watch expects`() {
        assertEquals("synced", WearConnectionContract.STATUS_SYNCED)
        assertEquals("unpaired", WearConnectionContract.STATUS_UNPAIRED)
        assertEquals("unavailable", WearConnectionContract.STATUS_UNAVAILABLE)
        assertEquals(
            setOf("synced", "unpaired", "unavailable"),
            setOf(
                WearConnectionContract.STATUS_SYNCED,
                WearConnectionContract.STATUS_UNPAIRED,
                WearConnectionContract.STATUS_UNAVAILABLE,
            ),
        )
    }
}

class WearConnectionPayloadTest {
    @Test
    fun `converts a LAN http connection with every field`() {
        val payload = assertNotNull(
            WearConnectionPayload.fromConnection(
                connection = lanConnection(),
                token = "lan-secret-token",
                updatedAt = 1_700_000_000_000L,
            ),
        )

        assertEquals(1, payload.version)
        assertEquals(WearConnectionContract.PAYLOAD_VERSION, payload.version)
        assertEquals("conn-lan-1", payload.connectionId)
        assertEquals("http://192.168.1.20:8810", payload.baseUrl)
        assertEquals("Studio LAN", payload.serverName)
        assertEquals("lan-secret-token", payload.token)
        assertEquals(1_700_000_000_000L, payload.updatedAt)
    }

    @Test
    fun `converts a hosted https connection`() {
        val payload = assertNotNull(
            WearConnectionPayload.fromConnection(
                connection = hostedConnection(url = "https://bot.example.com:8443"),
                token = "hosted-secret-token",
                updatedAt = 42L,
            ),
        )

        assertEquals("conn-hosted-1", payload.connectionId)
        assertEquals("https://bot.example.com:8443", payload.baseUrl)
        assertEquals("Hosted Bot", payload.serverName)
        assertEquals(42L, payload.updatedAt)
    }

    @Test
    fun `a connection with no valid base url is rejected`() {
        val broken = Connection(id = "conn-broken", name = "Broken", host = "", port = 8810)
        assertNull(broken.baseUrl)
        assertNull(WearConnectionPayload.fromConnection(broken, "token", 1L))
    }

    @Test
    fun `trims connection id and server name and keeps the token exact`() {
        val payload = assertNotNull(
            WearConnectionPayload.create(
                connectionId = "  conn-1  ",
                baseUrl = "  HTTPS://Bot.Example.COM/  ",
                serverName = "  My Bot  ",
                token = "token-with=equals&chars",
                updatedAt = 7L,
            ),
        )

        assertEquals("conn-1", payload.connectionId)
        assertEquals("https://bot.example.com", payload.baseUrl)
        assertEquals("My Bot", payload.serverName)
        assertEquals("token-with=equals&chars", payload.token)
    }

    @Test
    fun `blank server name falls back to the normalized host`() {
        val fromRaw = assertNotNull(
            WearConnectionPayload.create(
                connectionId = "conn-1",
                baseUrl = "https://Bot.Example.com:8443/",
                serverName = "   ",
                token = "token",
                updatedAt = 1L,
            ),
        )
        assertEquals("bot.example.com", fromRaw.serverName)

        val fromConnection = assertNotNull(
            WearConnectionPayload.fromConnection(
                connection = lanConnection(name = "   "),
                token = "token",
                updatedAt = 1L,
            ),
        )
        assertEquals("192.168.1.20", fromConnection.serverName)
    }

    @Test
    fun `rejects blank connection id and blank token`() {
        assertNull(WearConnectionPayload.create("", "https://example.com", "Name", "token", 1L))
        assertNull(WearConnectionPayload.create("   \t", "https://example.com", "Name", "token", 1L))
        assertNull(WearConnectionPayload.create("id", "https://example.com", "Name", "", 1L))
        assertNull(WearConnectionPayload.create("id", "https://example.com", "Name", "   ", 1L))
        assertNull(WearConnectionPayload.create("id", "https://example.com", "Name", " \t\n", 1L))

        val connection = lanConnection()
        assertNull(WearConnectionPayload.fromConnection(connection, "", 1L))
        assertNull(WearConnectionPayload.fromConnection(connection, "   ", 1L))
    }

    @Test
    fun `rejects blank malformed and non-http base urls`() {
        val invalidUrls = listOf(
            "",
            "   ",
            "example.com",
            "/relative",
            "//example.com",
            "ftp://example.com",
            "ws://example.com",
            "file:///etc/hosts",
            "javascript:alert(1)",
            "https://",
            "http://",
            "http:///path",
            "http://example.com/api",
            "http://example.com//",
            "http://example.com?x=1",
            "http://example.com/?x=1",
            "http://example.com/#fragment",
            "http://example.com#fragment",
            "http://user:pass@example.com",
            "http://user@example.com",
            "http://example.com:0",
            "http://example.com:65536",
            "http://example.com:99999",
            "http://example.com:",
            "http://example.com:notaport",
            "http://exa mple.com",
            "http://example.com/pa th",
            "http://example.com\n.evil.test",
            "http://example.com/\u0000",
        )

        for (raw in invalidUrls) {
            assertNull(WearConnectionPayload.normalizeBaseUrl(raw), "expected invalid baseUrl: $raw")
            assertNull(
                WearConnectionPayload.create("id", raw, "Name", "token", 1L),
                "expected payload rejection for baseUrl: $raw",
            )
        }
    }

    @Test
    fun `normalizes an origin to lowercase scheme and host with an explicit port`() {
        assertEquals(
            "https://bot.example.com",
            WearConnectionPayload.normalizeBaseUrl("  HTTPS://Bot.Example.COM/  "),
        )
        assertEquals(
            "https://bot.example.com:8443",
            WearConnectionPayload.normalizeBaseUrl("https://Bot.Example.COM:8443/"),
        )
        assertEquals(
            "http://192.168.1.20:8810",
            WearConnectionPayload.normalizeBaseUrl("http://192.168.1.20:8810"),
        )
        assertEquals(
            "http://192.168.1.20",
            WearConnectionPayload.normalizeBaseUrl("http://192.168.1.20"),
        )
        assertEquals(
            "https://example.com:443",
            WearConnectionPayload.normalizeBaseUrl("https://example.com:443"),
        )
    }

    @Test
    fun `fingerprint is deterministic sha-256 hex and ignores updatedAt`() {
        val early = payload(updatedAt = 100L)
        val late = payload(updatedAt = 999_999L)

        assertEquals(early.fingerprint(), early.fingerprint())
        assertEquals(64, early.fingerprint().length)
        assertTrue(early.fingerprint().all { it in "0123456789abcdef" })
        assertEquals(early.fingerprint(), late.fingerprint())
        assertFalse(early.differsFrom(late))
        assertTrue(early.sameContentAs(late))
        assertTrue(early.sameContentAs(early))
    }

    @Test
    fun `fingerprint changes when any content field changes`() {
        val base = payload()

        val cases = listOf(
            "token" to payload(token = "another-token"),
            "baseUrl" to payload(url = "https://other.example.com"),
            "connectionId" to payload(id = "conn-2"),
            "serverName" to payload(name = "Another Bot"),
        )
        for ((field, changed) in cases) {
            assertNotEquals(base.fingerprint(), changed.fingerprint(), "fingerprint must change for $field")
            assertTrue(base.differsFrom(changed), "differsFrom must be true for $field")
            assertFalse(base.sameContentAs(changed), "sameContentAs must be false for $field")
        }
        assertTrue(base.differsFrom(null))
        assertFalse(base.sameContentAs(null))
    }

    @Test
    fun `equivalent normalized urls share one fingerprint`() {
        val canonical = payload(url = "https://bot.example.com")
        val noisy = payload(url = "  HTTPS://BOT.EXAMPLE.COM/  ")
        assertEquals(canonical.fingerprint(), noisy.fingerprint())
        assertFalse(canonical.differsFrom(noisy))
    }

    @Test
    fun `toString always redacts the token`() {
        val secret = "unit-test-secret-token-value"
        val value = payload(token = secret)

        val text = value.toString()
        assertTrue(text.contains("<redacted>"))
        assertFalse(text.contains(secret))
        assertTrue(text.contains("conn-1"))
        assertTrue(text.contains("https://bot.example.com"))
        assertTrue(text.contains("updatedAt=1"))
        assertFalse(value.fingerprint().contains(secret))

        // A fresh payload with the same secret and a different timestamp stays redacted.
        val later = payload(token = secret, updatedAt = 2L)
        assertFalse(later.toString().contains(secret))
        assertEquals(secret, later.token)
    }

    private fun payload(
        id: String = "conn-1",
        url: String = "https://bot.example.com",
        name: String = "Bot",
        token: String = "token-1",
        updatedAt: Long = 1L,
    ): WearConnectionPayload = assertNotNull(
        WearConnectionPayload.create(
            connectionId = id,
            baseUrl = url,
            serverName = name,
            token = token,
            updatedAt = updatedAt,
        ),
    )
}
