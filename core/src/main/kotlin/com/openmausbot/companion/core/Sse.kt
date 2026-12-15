package com.openmausbot.companion.core

import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

data class SSEEvent(val id: String? = null, val data: String)

/** One decode failure, reduced to fields that can never carry message content. */
data class SseDecodeFailure(val kind: String?, val errorType: String)

data class SseDiagnosticsSnapshot(
    val totalFailures: Long,
    val recent: List<SseDecodeFailure>,
)

/**
 * Process-wide, content-free diagnostics for frames the stream could not
 * decode. The raw JSON is only inspected for a safe `kind` token and is never
 * stored, logged, or exposed.
 */
object SseDiagnostics {
    const val MAX_RECENT = 20
    private val KNOWN_KINDS = setOf(
        "hello",
        "message",
        "message.patch",
        "thread",
        "bot",
        "bot.deleted",
        "bot.queued",
        "group",
        "group.deleted",
        "departmentMeta",
        "sections",
        "notify",
        "screen",
        "computer",
        "config",
        "runtime",
        "device.tool_request",
    )
    private val SAFE_ERROR = Regex("^[A-Za-z0-9_.$]{1,80}$")

    /**
     * Frames larger than this are not parsed a second time just to name their
     * kind: a broken giant is already counted, and a second parse is the cost
     * the diagnostics must never add.
     */
    internal const val MAX_SAFE_KIND_JSON_CHARS = 65_536

    private val totalFailures = AtomicLong(0)
    private val recent = ArrayDeque<SseDecodeFailure>()
    private val lock = Any()

    @Volatile
    var observer: ((SseDecodeFailure) -> Unit)? = null

    internal fun safeKindFrom(rawJson: String): String? = runCatching {
        if (rawJson.length > MAX_SAFE_KIND_JSON_CHARS) return null
        val objectValue = CompanionJson.parseToJsonElement(rawJson) as? JsonObject ?: return null
        val primitive = objectValue["kind"] as? JsonPrimitive ?: return null
        if (!primitive.isString) return null
        primitive.content.takeIf(KNOWN_KINDS::contains)
    }.getOrNull()

    fun recordFailure(kind: String?, error: Throwable?) {
        val safeKind = kind?.takeIf(KNOWN_KINDS::contains)
        val rawErrorType = error?.javaClass?.simpleName ?: "DecodeError"
        val safeErrorType = rawErrorType.takeIf(SAFE_ERROR::matches) ?: "DecodeError"
        val failure = SseDecodeFailure(kind = safeKind, errorType = safeErrorType)
        totalFailures.incrementAndGet()
        synchronized(lock) {
            recent.addLast(failure)
            while (recent.size > MAX_RECENT) recent.removeFirst()
        }
        runCatching { observer?.invoke(failure) }
    }

    fun snapshot(): SseDiagnosticsSnapshot {
        val copy = synchronized(lock) { recent.toList() }
        return SseDiagnosticsSnapshot(totalFailures.get(), copy)
    }

    fun reset() {
        totalFailures.set(0)
        synchronized(lock) { recent.clear() }
    }
}

/** A line-oriented parser whose empty input line is the SSE event terminator. */
class SSEParser {
    private val fields = mutableListOf<Pair<String, String>>()

    fun line(raw: String): SSEEvent? {
        val line = raw.removeSuffix("\r")
        if (line.isEmpty()) {
            val event = event(fields)
            fields.clear()
            return event
        }
        if (line.startsWith(':')) return null
        val colon = line.indexOf(':')
        if (colon < 0) return null
        var value = line.substring(colon + 1)
        if (value.startsWith(' ')) value = value.drop(1)
        fields += line.substring(0, colon) to value
        return null
    }

    /** Discards an event that never received its terminating blank line. */
    fun reset() {
        fields.clear()
    }

    companion object {
        internal fun event(fields: List<Pair<String, String>>): SSEEvent? {
            var id: String? = null
            val data = mutableListOf<String>()
            fields.forEach { (name, value) ->
                when (name) {
                    "id" -> id = value
                    "data" -> data += value
                }
            }
            return data.takeIf { it.isNotEmpty() }?.let { SSEEvent(id, it.joinToString("\n")) }
        }
    }
}

/**
 * Malformed JSON drops one frame; unknown frame kinds decode as [Frame.Unknown]
 * and keep the stream alive.
 */
fun eventStream(
    request: Request,
    client: OkHttpClient,
): Flow<StreamFrame> = callbackFlow {
    val call = client.newCall(request)
    val responseRef = AtomicReference<Response?>(null)
    val reader = launch(Dispatchers.IO) {
        try {
            val response = call.execute()
            responseRef.set(response)
            if (response.code != 200) throw APIError.Status(response.code)
            val body = response.body ?: throw APIError.Transport("The computer sent an empty event stream.")
            val source = body.source()
            val parser = SSEParser()

            while (isActive) {
                val line = source.readUtf8Line() ?: break
                val event = parser.line(line) ?: continue
                val decoded = runCatching {
                    CompanionJson.decodeFromString<StreamFrame>(event.data)
                }
                val frame = decoded.getOrNull()
                if (frame == null) {
                    SseDiagnostics.recordFailure(
                        kind = SseDiagnostics.safeKindFrom(event.data),
                        error = decoded.exceptionOrNull(),
                    )
                    continue
                }
                send(frame)
            }
            parser.reset()
            close()
        } catch (_: CancellationException) {
            // A collector leaving the flow deliberately tears down the call.
        } catch (error: APIError) {
            close(error)
        } catch (error: IOException) {
            close(APIError.Transport(error.message ?: "Could not reach the computer.", error))
        } finally {
            responseRef.getAndSet(null)?.close()
        }
    }

    awaitClose {
        responseRef.getAndSet(null)?.close()
        call.cancel()
        reader.cancel()
    }
}
