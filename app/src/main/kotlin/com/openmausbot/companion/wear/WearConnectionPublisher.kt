package com.openmausbot.companion.wear

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.openmausbot.companion.core.Connection
import java.nio.charset.StandardCharsets
import java.util.concurrent.CancellationException
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The three Wearable Data Layer operations the publisher needs, behind a
 * suspend interface so JVM tests can substitute a fake and production can use
 * Play Services ([PlayServicesWearTransport]).
 *
 * Each method returns `true` when the operation completed successfully and
 * `false` when the platform reported a failure. Throwing is also allowed:
 * [WearConnectionPublisher] treats a non-cancellation exception as failure and
 * rethrows cancellation.
 */
interface WearConnectionTransport {
    suspend fun put(payload: WearConnectionPayload): Boolean
    suspend fun delete(): Boolean
    suspend fun sendMessage(nodeId: String, path: String, body: ByteArray): Boolean
}

/**
 * Owns connection-info sync state for the phone side of the Wear OS companion.
 *
 * Dedupe, clear suppression and force-republish live here, guarded by one
 * [Mutex], so repeated session emissions or status changes do not rewrite the
 * watch's DataItem. The publisher never logs a payload or token and never puts
 * the token in an exception.
 *
 * Usage:
 * - [publish] the active connection with the token read from the token store;
 *   unchanged content returns [PublishOutcome.SKIPPED_UNCHANGED] without a
 *   transport call.
 * - [clear] when the phone has no active connection or the session is Unpaired;
 *   consecutive clears are suppressed.
 * - `publish(..., force = true)` when the watch sends a sync request, because
 *   the watch may have lost its DataItem.
 */
class WearConnectionPublisher(
    private val transport: WearConnectionTransport,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    /** Production wiring: real Play Services Data Layer transport. */
    constructor(context: Context) : this(PlayServicesWearTransport(context))

    enum class PublishOutcome {
        /** The DataItem was written on the watch side. */
        PUBLISHED,

        /** Same content is already published; the transport was not called. */
        SKIPPED_UNCHANGED,

        /** Invalid payload, or the transport reported a failure/exception. */
        FAILED,
    }

    enum class ClearOutcome {
        /** The delete reached the transport successfully. */
        CLEARED,

        /** Already cleared and nothing has been published since; no transport call. */
        ALREADY_CLEARED,

        /** The transport reported a failure/exception; a later clear may retry. */
        FAILED,
    }

    private val mutex = Mutex()

    /** Fingerprint of the content most recently confirmed published, if any. */
    private var publishedFingerprint: String? = null

    /** True after a successful [clear] and until a later successful [publish]. */
    private var cleared: Boolean = false

    /**
     * Validate [connection] plus [token], then publish unless the same content
     * is already known to be on the watch. [force] bypasses only the dedupe
     * check, stamping the payload with a fresh [clock] timestamp.
     */
    suspend fun publish(
        connection: Connection,
        token: String,
        force: Boolean = false,
    ): PublishOutcome = mutex.withLock {
        val payload = WearConnectionPayload.fromConnection(connection, token, clock())
            ?: return@withLock PublishOutcome.FAILED
        val fingerprint = payload.fingerprint()
        if (!force && publishedFingerprint == fingerprint) {
            return@withLock PublishOutcome.SKIPPED_UNCHANGED
        }

        val succeeded = try {
            transport.put(payload)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            false
        }

        if (succeeded) {
            publishedFingerprint = fingerprint
            cleared = false
            PublishOutcome.PUBLISHED
        } else {
            // A failed forced publish means the watch asked because it no
            // longer has the item: forget the old fingerprint so the next
            // ordinary emission retries instead of trusting stale state.
            if (force) publishedFingerprint = null
            PublishOutcome.FAILED
        }
    }

    /**
     * Delete the phone-published DataItem (wildcard path [WearConnectionContract.DATA_PATH]).
     * The first clear always calls the transport; consecutive clears are
     * suppressed until a publish succeeds again. A failed delete does not
     * mark the publisher cleared, so a later emission can retry.
     */
    suspend fun clear(): ClearOutcome = mutex.withLock {
        if (cleared && publishedFingerprint == null) {
            return@withLock ClearOutcome.ALREADY_CLEARED
        }

        val succeeded = try {
            transport.delete()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            false
        }

        if (succeeded) {
            publishedFingerprint = null
            cleared = true
            ClearOutcome.CLEARED
        } else {
            ClearOutcome.FAILED
        }
    }

    /**
     * Send a UTF-8 [status] body to [nodeId] on [WearConnectionContract.STATUS_PATH].
     * Returns `true` only when the transport confirmed the send; any
     * non-cancellation failure becomes `false`.
     */
    suspend fun replyStatus(nodeId: String, status: String): Boolean {
        if (nodeId.isBlank()) return false
        val body = status.toByteArray(StandardCharsets.UTF_8)
        return try {
            transport.sendMessage(nodeId, WearConnectionContract.STATUS_PATH, body)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Play Services implementation of [WearConnectionTransport].
 *
 * Clients are created lazily so constructing the Application and the publisher
 * never touches Play Services until something actually syncs. The Data Item is
 * built with the exact contract keys/types and marked urgent; delete uses the
 * wildcard-host data URI for our path to remove only that data item, across
 * every node. No payload or token is logged.
 */
class PlayServicesWearTransport(context: Context) : WearConnectionTransport {
    private val appContext: Context = context.applicationContext

    private val dataClient: DataClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Wearable.getDataClient(appContext)
    }

    private val messageClient: MessageClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Wearable.getMessageClient(appContext)
    }

    override suspend fun put(payload: WearConnectionPayload): Boolean {
        val request = PutDataMapRequest.create(WearConnectionContract.DATA_PATH)
        request.dataMap.apply {
            putInt(WearConnectionContract.KEY_VERSION, payload.version)
            putString(WearConnectionContract.KEY_CONNECTION_ID, payload.connectionId)
            putString(WearConnectionContract.KEY_BASE_URL, payload.baseUrl)
            putString(WearConnectionContract.KEY_SERVER_NAME, payload.serverName)
            putString(WearConnectionContract.KEY_TOKEN, payload.token)
            putLong(WearConnectionContract.KEY_UPDATED_AT, payload.updatedAt)
        }
        val putRequest = request.asPutDataRequest()
        putRequest.setUrgent()
        return dataClient.putDataItem(putRequest).awaitSuccess()
    }

    override suspend fun delete(): Boolean {
        // Wildcard host matches the phone-created DataItem at this path no
        // matter which node the watch is; the watch keeps only MANUAL data if
        // it sees the PHONE_SYNC item disappear.
        val uri = Uri.parse("wear://*${WearConnectionContract.DATA_PATH}")
        return dataClient.deleteDataItems(uri).awaitSuccess()
    }

    override suspend fun sendMessage(nodeId: String, path: String, body: ByteArray): Boolean =
        messageClient.sendMessage(nodeId, path, body).awaitSuccess()
}

/**
 * Await a Play Services [Task] without adding a coroutines-play-services
 * dependency. Success, failure and cancellation all resume with a boolean;
 * cancellation of the awaiting coroutine simply stops observing the Task.
 */
private suspend fun <T> Task<T>.awaitSuccess(): Boolean = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener { task ->
        val success = runCatching { task.isSuccessful }.getOrDefault(false)
        if (continuation.isActive) {
            continuation.resume(success)
        }
    }
}
