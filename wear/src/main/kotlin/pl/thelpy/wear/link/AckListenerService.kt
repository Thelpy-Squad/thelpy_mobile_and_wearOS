package pl.thelpy.wear.link

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.runBlocking
import pl.thelpy.core.model.WatchPaths
import pl.thelpy.wear.outbox.BatchOutbox
import pl.thelpy.wear.outbox.RawOutbox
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

/**
 * An ack on [WatchPaths.ACK] deletes exactly the acked batch; an ack on [WatchPaths.ACK_RAW] deletes exactly the acked
 * raw file (arousal test). Another path goes to the [AckRoute] with that exact path (debug: the model's verdict acks;
 * release binds none). Anything else is ignored.
 */
internal class AckHandler
    @Inject
    constructor(
        private val outbox: BatchOutbox,
        private val rawOutbox: RawOutbox,
        private val routes: Set<@JvmSuppressWildcards AckRoute> = emptySet(),
    ) {
        /** `true` when [payload] acked a pending batch or raw file (now deleted). */
        suspend fun onMessage(
            path: String,
            payload: ByteArray,
        ): Boolean =
            when (path) {
                WatchPaths.ACK -> acknowledgeBatch(payload)
                WatchPaths.ACK_RAW -> acknowledgeRawFile(payload)
                else -> routes.firstOrNull { it.path == path }?.onAck(payload) == true
            }

        private suspend fun acknowledgeBatch(payload: ByteArray): Boolean =
            WireMessages.decodeAck(payload)?.let { outbox.acknowledge(it.batchId) } == true

        private suspend fun acknowledgeRawFile(payload: ByteArray): Boolean =
            WireMessages.decodeRawAck(payload)?.let { rawOutbox.acknowledge(it.fileId) } == true
    }
