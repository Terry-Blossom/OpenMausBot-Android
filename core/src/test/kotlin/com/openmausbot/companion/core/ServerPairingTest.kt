package com.openmausbot.companion.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ServerPairingTest {
    @Test
    fun serverQrLinksAreAcceptedWithTheirExactOriginAndNormalizedCode() {
        for (origin in listOf(
            "https://mini.example:8443", "http://192.168.1.20:8799", "http://localhost:8799",
            "http://mini.local:8799", "http://mini.tail.ts.net:8799", "http://[fd00::1]:8799",
        )) {
            val invite = assertNotNull(PairingInvite.parse("$origin/pair#code=abcd-efgh-jklm"))
            assertEquals("ABCDEFGHJKLM", invite.credential)
            assertEquals(origin, invite.connection.activeEndpoint?.url)
            assertEquals(listOf(origin), invite.connection.automaticEndpoints.map { it.url })
        }
    }

    @Test
    fun publicCleartextServerLinksAreRejected() {
        for (host in listOf("public.example", "8.8.8.8", "[2606:4700:4700::1111]", "192.168.1.2.evil.example")) {
            assertNull(PairingInvite.parse("http://$host/pair#code=ABCD-EFGH-JKLM"), host)
        }
    }

    @Test
    fun malformedServerLinksAreRejectedAndCompanionLinksStillWork() {
        for (bad in listOf(
            "https://mini.example/pair",
            "https://mini.example/pair#code=ABCD-EFGH",
            "https://mini.example/pair#code=123456789012",
            "https://mini.example/other#code=ABCDEFGHJKLM",
            "https://mini.example/pair?code=ABCDEFGHJKLM",
            "https://mini.example/pair#code=ABCDEFGHJKLM&code=ABCDEFGHJKLM",
            "https://user:password@mini.example/pair#code=ABCDEFGHJKLM",
            "ftp://mini.example/pair#code=ABCDEFGHJKLM",
        )) assertNull(PairingInvite.parse(bad), bad)
        assertNotNull(PairingInvite.parse("openmausbot://pair?address=192.168.1.9:8810&code=123456"))
    }

    @Test
    fun customServerTransportOptInAcceptsArbitraryHttpServerLinksAndStillRejectsMalformedOnes() {
        for (origin in listOf(
            "http://100.92.40.98:5199",
            "http://node.netbird.cloud:5199",
            "http://public.example:8799",
        )) {
            assertNull(PairingInvite.parse("$origin/pair#code=ABCD-EFGH-JKLM"), "default must reject $origin")
            val invite = assertNotNull(
                PairingInvite.parse("$origin/pair#code=abcd-efgh-jklm", allowCustomServerTransport = true),
                "opt-in must accept $origin",
            )
            assertEquals("ABCDEFGHJKLM", invite.credential)
            assertEquals(origin, invite.connection.activeEndpoint?.url)
            assertEquals(true, invite.connection.allowCustomServerTransport)
            assertEquals(listOf(origin), invite.connection.automaticEndpoints.map { it.url })
        }

        for (bad in listOf(
            "ftp://100.92.40.98:5199/pair#code=ABCDEFGHJKLM",
            "http://user:pass@100.92.40.98:5199/pair#code=ABCDEFGHJKLM",
            "http://100.92.40.98:5199/pair#code=SHORT",
            "http://100.92.40.98:5199/other#code=ABCDEFGHJKLM",
        )) {
            assertNull(PairingInvite.parse(bad, allowCustomServerTransport = true), bad)
        }
    }

    @Test
    fun customServerTransportOptInDoesNotOverStampDefaultSafeOrCompanionLinks() {
        for (safe in listOf(
            "https://mini.example:8443/pair#code=ABCD-EFGH-JKLM",
            "http://192.168.1.20:8799/pair#code=ABCD-EFGH-JKLM",
            "http://mini.tail.ts.net:8799/pair#code=ABCD-EFGH-JKLM",
            "openmausbot://pair?address=192.168.1.9:8810&code=123456",
        )) {
            val invite = assertNotNull(PairingInvite.parse(safe, allowCustomServerTransport = true), safe)
            assertEquals(false, invite.connection.allowCustomServerTransport, "should not stamp $safe")
        }
        // Invalid IPv4 octet must be rejected without triggering DNS when opt-in is off.
        assertNull(PairingInvite.parse("http://192.168.1.999:8799/pair#code=ABCD-EFGH-JKLM"))
    }
}
