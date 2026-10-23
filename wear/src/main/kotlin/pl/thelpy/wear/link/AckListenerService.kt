package pl.thelpy.wear.link

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.runBlocking
import pl.thelpy.core.model.WatchPaths
import pl.thelpy.wear.outbox.BatchOutbox
import javax.inject.Inject

/**
 * Receives the phone's acks (M9 brief §4): manifest intent filter `MESSAGE_RECEIVED`, scheme `wear`, any host,
 * path prefix `/thelpy/ack`. Thin:
 * the work is in [AckHandler]. The callback runs on a Play Services binder thread, so blocking until the delete is
 * stored is fine and keeps the service alive until then.
 */
@AndroidEntryPoint
internal class AckListenerService : WearableListenerService() {
    @Inject lateinit var acks: AckHandler

    override fun onMessageReceived(event: MessageEvent) {
        runBlocking { acks.onMessage(event.path, event.data) }
    }
}

/** An ack on [WatchPaths.ACK] deletes exactly the acked batch; anything else is ignored. */
internal class AckHandler
    @Inject
    constructor(
        private val outbox: BatchOutbox,
    ) {
        /** `true` when [payload] acked a pending batch (now deleted). */
        suspend fun onMessage(
            path: String,
            payload: ByteArray,
        ): Boolean {
            val ack = (if (path == WatchPaths.ACK) WireMessages.decodeAck(payload) else null) ?: return false
            return outbox.acknowledge(ack.batchId)
        }
    }
