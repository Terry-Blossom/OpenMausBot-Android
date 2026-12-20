package com.openmausbot.companion.wear

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.openmausbot.companion.OpenMausApp
import com.openmausbot.companion.core.Session
import java.util.concurrent.CancellationException
import kotlinx.coroutines.launch

/**
 * Receives the watch's sync request on [WearConnectionContract.REQUEST_PATH].
 *
 * Play Services delivers this callback on the main thread, so the work is
 * handed to the Application's process-wide scope: wait for the launch-time
 * session restore, read the active connection + token, re-publish directly to
 * the watch (or clear when unpaired), and answer on the status path. Every
 * failure stays inside the handler; nothing here logs a token.
 */
class WearConnectionRequestService : WearableListenerService() {
    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.path != WearConnectionContract.REQUEST_PATH) return
        val nodeId = messageEvent.sourceNodeId
        val app = application as? OpenMausApp ?: return
        val handler = WearConnectionRequestHandler(app.tokenStore, app.wearConnectionPublisher)

        app.appScope.launch {
            try {
                // A cold-start service can arrive before the Application's
                // launch-time restore has finished; never sync a partial state.
                app.session.awaitRestored()
                handler.handle(
                    connection = app.session.connection.value,
                    unpaired = app.session.status.value is Session.Status.Unpaired,
                    nodeId = nodeId,
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                handler.replyUnavailable(nodeId)
            }
        }
    }
}
