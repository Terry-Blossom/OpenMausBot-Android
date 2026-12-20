package com.openmausbot.companion.wear

import com.openmausbot.companion.core.Connection
import com.openmausbot.companion.core.TokenStore
import java.util.concurrent.CancellationException

/**
 * Pure request logic for [WearConnectionRequestService].
 *
 * The service supplies the session's current values, its shared token store and
 * the application publisher; everything here is plain Kotlin so the
 * synced/unpaired/unavailable/force matrix is a JVM unit test. No path logs a
 * token or puts one in a return value, and cancellation is always rethrown.
 */
class WearConnectionRequestHandler(
    private val tokenStore: TokenStore,
    private val publisher: WearConnectionPublisher,
) {
    /**
     * Handle one sync request from the watch and reply to [nodeId] (when
     * present) on [WearConnectionContract.STATUS_PATH]. Returns the status
     * string that was sent or attempted, one of the contract constants.
     */
    suspend fun handle(
        connection: Connection?,
        unpaired: Boolean,
        nodeId: String?,
    ): String {
        val status = try {
            resolveStatus(connection, unpaired)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            WearConnectionContract.STATUS_UNAVAILABLE
        }
        reply(nodeId, status)
        return status
    }

    /** Best-effort `unavailable` reply; returns whether the send succeeded. */
    suspend fun replyUnavailable(nodeId: String?): Boolean {
        if (nodeId.isNullOrBlank()) return false
        return try {
            publisher.replyStatus(nodeId, WearConnectionContract.STATUS_UNAVAILABLE)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun resolveStatus(connection: Connection?, unpaired: Boolean): String {
        if (unpaired || connection == null) {
            // Delete the phone-published DataItem so the watch clears only its
            // PHONE_SYNC source (a manual pairing stays untouched).
            publisher.clear()
            return WearConnectionContract.STATUS_UNPAIRED
        }

        return when (val stored = tokenStore.read(connection.id)) {
            is TokenStore.ReadResult.Found -> {
                if (stored.token.isBlank()) {
                    WearConnectionContract.STATUS_UNAVAILABLE
                } else {
                    when (publisher.publish(connection, stored.token, force = true)) {
                        WearConnectionPublisher.PublishOutcome.PUBLISHED,
                        WearConnectionPublisher.PublishOutcome.SKIPPED_UNCHANGED,
                        -> WearConnectionContract.STATUS_SYNCED
                        WearConnectionPublisher.PublishOutcome.FAILED ->
                            WearConnectionContract.STATUS_UNAVAILABLE
                    }
                }
            }

            TokenStore.ReadResult.Missing,
            is TokenStore.ReadResult.Unavailable,
            -> WearConnectionContract.STATUS_UNAVAILABLE
        }
    }

    private suspend fun reply(nodeId: String?, status: String) {
        if (nodeId.isNullOrBlank()) return
        try {
            publisher.replyStatus(nodeId, status)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // Best effort: the watch may ask again.
        }
    }
}
