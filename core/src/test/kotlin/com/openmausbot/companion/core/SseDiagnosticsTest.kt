package com.openmausbot.companion.core

import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Decode failures stay visible without turning the stream into a log of its
 * own contents: only the safe kind token and the exception class name survive.
 */
class SseDiagnosticsTest {
    private val request = Request.Builder().url("http://127.0.0.1:8810/api/events").build()

    @Test
    fun `broken and wrong-type frames are counted while the stream continues without leaking content`() = runBlocking {
        SseDiagnostics.reset()
        try {
            val secret = "sk-live-SUPER-SECRET-token-123456"
            val privateBody = "private conversation body that must never be logged"
            val body = ChunkedBody(
                listOf(
                    // malformed JSON carrying a secret and message text
                    "data: {\"kind\":\"message\",\"token\":\"$secret\",\"message\":{\"text\":\"$privateBody\"}\n\n",
                    // valid JSON with a valid kind, but the message value has the wrong type
                    "data: {\"kind\":\"message\",\"threadId\":\"t1\",\"message\":\"$secret\"}\n\n",
                    // wrong-type kind cannot be read safely as a kind token
                    "data: {\"kind\":{\"text\":\"$privateBody\"}}\n\n",
                    "data: {\"kind\":\"config\",\"seq\":9}\n\n",
                ),
            )

            val frames = eventStream(request, client(body)).toList()

            assertEquals(1, frames.size)
            assertEquals(Frame.Config, frames.single().frame)

            val snapshot = SseDiagnostics.snapshot()
            assertEquals(3, snapshot.totalFailures)
            assertEquals(3, snapshot.recent.size)
            assertEquals("message", snapshot.recent[1].kind)
            assertNull(snapshot.recent[0].kind)
            assertNull(snapshot.recent[2].kind)
            assertTrue(snapshot.recent.all { it.errorType.isNotBlank() })
            val rendered = buildString {
                append(snapshot.totalFailures)
                snapshot.recent.forEach { failure ->
                    append(failure.kind.orEmpty())
                    append(failure.errorType)
                }
            }
            assertFalse(rendered.contains(secret))
            assertFalse(rendered.contains(privateBody))
            assertFalse(rendered.contains("\"kind\""))
        } finally {
            SseDiagnostics.reset()
        }
    }

    @Test
    fun `safe kind extraction rejects invalid tokens and accepts protocol kinds`() {
        assertEquals("message", SseDiagnostics.safeKindFrom("{\"kind\":\"message\"}"))
        assertEquals("message.patch", SseDiagnostics.safeKindFrom("{\"kind\":\"message.patch\"}"))
        assertNull(SseDiagnostics.safeKindFrom("{\"kind\":42}"))
        assertNull(SseDiagnostics.safeKindFrom("{\"kind\":{\"x\":\"y\"}}"))
        assertNull(SseDiagnostics.safeKindFrom("{\"kind\":\"message with body text\"}"))
        assertNull(SseDiagnostics.safeKindFrom("{\"kind\":\"sk-live-SUPER-SECRET-token-123456\"}"))
        assertNull(SseDiagnostics.safeKindFrom("{not-json"))
    }

    @Test
    fun `an oversized frame is never parsed a second time just to name its kind`() {
        val giant = "{\"kind\":\"message\",\"text\":\"" +
            "x".repeat(SseDiagnostics.MAX_SAFE_KIND_JSON_CHARS) + "\"}"
        assertNull(SseDiagnostics.safeKindFrom(giant))
        // The boundary itself is still inspected.
        val header = "{\"kind\":\"message\"}"
        val exact = header + " ".repeat(SseDiagnostics.MAX_SAFE_KIND_JSON_CHARS - header.length)
        assertEquals("message", SseDiagnostics.safeKindFrom(exact))
    }

    @Test
    fun `the recent failure ring stays bounded while the total count keeps rising`() {
        SseDiagnostics.reset()
        try {
            repeat(SseDiagnostics.MAX_RECENT + 7) { index ->
                SseDiagnostics.recordFailure(
                    kind = "message",
                    error = IllegalArgumentException("body $index"),
                )
            }
            val snapshot = SseDiagnostics.snapshot()
            assertEquals((SseDiagnostics.MAX_RECENT + 7).toLong(), snapshot.totalFailures)
            assertEquals(SseDiagnostics.MAX_RECENT, snapshot.recent.size)
            assertNotNull(snapshot.recent.firstOrNull())
            assertTrue(snapshot.recent.all { it.errorType == "IllegalArgumentException" })
        } finally {
            SseDiagnostics.reset()
        }
    }

    private fun client(body: ResponseBody, status: Int = 200): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(status)
                .message(if (status == 200) "OK" else "Unauthorized")
                .header("Content-Type", "text/event-stream")
                .body(body)
                .build()
        }
        .build()

    private class ChunkedBody(
        chunks: List<String>,
    ) : ResponseBody() {
        val closed = AtomicBoolean(false)
        private val release = CountDownLatch(1)
        private val bytes = chunks.map { it.toByteArray() }
        private var index = 0
        private val stream: BufferedSource = object : Source {
            override fun read(sink: Buffer, byteCount: Long): Long {
                if (index < bytes.size) {
                    val next = bytes[index++]
                    sink.write(next)
                    return next.size.toLong()
                }
                return -1
            }

            override fun timeout(): Timeout = Timeout.NONE

            override fun close() {
                closed.set(true)
                release.countDown()
            }
        }.buffer()

        override fun contentType(): MediaType? = null
        override fun contentLength(): Long = -1
        override fun source(): BufferedSource = stream
    }
}
