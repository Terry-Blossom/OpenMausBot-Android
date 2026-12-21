package com.openmausbot.companion.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GeminiLiveClientTest {

    @Test
    fun `accepts valid wss Gemini Live endpoints`() {
        assertTrue(
            GeminiLiveClient.isValidGeminiWebSocketUrl(
                "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1alpha.GenerativeService.BidiGenerateContent",
            ),
        )
        assertTrue(GeminiLiveClient.isValidGeminiWebSocketUrl("wss://example.com:443/live?v=1"))
        assertTrue(GeminiLiveClient.isValidGeminiWebSocketUrl("  WSS://generativelanguage.googleapis.com/ws  "))
    }

    @Test
    fun `rejects non-wss or malformed websocket urls`() {
        val rejected = listOf(
            null,
            "",
            "   ",
            "ws://generativelanguage.googleapis.com/ws",
            "http://generativelanguage.googleapis.com/ws",
            "https://generativelanguage.googleapis.com/ws",
            "wss://user:pass@generativelanguage.googleapis.com/ws",
            "wss://generativelanguage.googleapis.com@evil.example/ws",
            "wss://generativelanguage.googleapis.com:/ws",
            "wss://generativelanguage.googleapis.com/ws#fragment",
            "wss://generativelanguage.googleapis.com/bad path",
            "wss:///no-host",
            "wss://evil.example\\@generativelanguage.googleapis.com/ws",
        )
        for (url in rejected) {
            assertFalse(GeminiLiveClient.isValidGeminiWebSocketUrl(url), "expected rejection for: $url")
        }
    }

    @Test
    fun `relay outbox backoff grows exponentially and is capped`() {
        assertEquals(1_000L, GeminiLiveClient.relayBackoffMs(0))
        assertEquals(1_000L, GeminiLiveClient.relayBackoffMs(1))
        assertEquals(2_000L, GeminiLiveClient.relayBackoffMs(2))
        assertEquals(4_000L, GeminiLiveClient.relayBackoffMs(3))
        assertEquals(8_000L, GeminiLiveClient.relayBackoffMs(4))
        assertEquals(16_000L, GeminiLiveClient.relayBackoffMs(5))
        assertEquals(16_000L, GeminiLiveClient.relayBackoffMs(20))
    }
}
