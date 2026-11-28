package pl.thelpy.core.sensors.wear

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.RawFileAck
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.model.SensorBatchAck
import pl.thelpy.core.model.WatchConnection
import pl.thelpy.core.model.WatchPaths
import pl.thelpy.core.sensors.ArousalVerdictReceiver
import pl.thelpy.core.sensors.RawFileSink
import pl.thelpy.core.sensors.SensorBatchSink
import pl.thelpy.core.sensors.SensorDataSource
import java.io.InputStream
import java.time.Instant
import java.util.UUID

/**
 * Watch data from the Galaxy Watch over the Wearable Data Layer (SPEC §10.1–10.2). Bound as [SensorDataSource] only in
 * `:app/src/remote`: the Data Layer delivers messages only between apps with the same `applicationId` and signing
 * certificate, so the `mock` flavor (`pl.thelpy.app.mock`) never gets any (it uses the simulator).
 *
 * Messages arrive through [WearSensorListenerService], which calls [onMessage]. A batch is handed to
 * [SensorBatchSink.ingest] (idempotent by `batchId`) and acknowledged to the sending watch on [WatchPaths.ACK] only
 * when the sink reports it stored — otherwise the watch keeps it and resends. A duplicate batch is stored once and
 * acknowledged again. Malformed payloads and unknown paths are dropped without an acknowledgement. A moment mark
 * ([WatchPaths.MOMENT_MARK]) is not acknowledged: the watch removes it once the Data Layer accepted the message, so
 * it arrives at most once and is not resent if the sink fails to store it; [SensorBatchSink.mark] is idempotent by
 * id, so a repeated delivery would be harmless.
 *
 * [batches] and [marks] replay nothing and emit what was already handed to the sink (informational, e.g. to trigger
 * detection); collectors must not ingest them again (it would be a harmless no-op). [connection] is
 * [WatchConnection.Connected] while a watch with the Thelpy watch app ([WatchPaths.CAP_WATCH]) is reachable.
 *
 * Arousal test: raw per-minute files arrive over channels and go through [onRawChannel], with the same
 * acknowledgement rule on [WatchPaths.ACK_RAW]. Debug-only verdict messages ([WatchPaths.AROUSAL_VERDICTS]) go to the
 * optional [ArousalVerdictReceiver], which acknowledges them through the same messenger, and only to the sending node.
 */
public class WearSensorSource internal constructor(
    private val sink: SensorBatchSink,
    private val rawSink: RawFileSink,
    private val messenger: WatchMessenger,
    nodes: WatchNodes,
    scope: CoroutineScope,
    private val verdictReceiver: ArousalVerdictReceiver? = null,
) : SensorDataSource {
    private val storedBatches = MutableSharedFlow<SensorBatch>(extraBufferCapacity = BUFFER, onBufferOverflow = DROP)
    private val receivedMarks =
        MutableSharedFlow<MomentMarkEvent>(extraBufferCapacity = BUFFER, onBufferOverflow = DROP)

    override val batches: Flow<SensorBatch> = storedBatches.asSharedFlow()

    override val marks: Flow<MomentMarkEvent> = receivedMarks.asSharedFlow()

    override val connection: StateFlow<WatchConnection> =
        nodes
            .observeReachable()
            .map { it.toConnection() }
            .distinctUntilChanged()
            // No Play Services or Data Layer API on the device: there is no watch to talk to.
            .catch { emit(WatchConnection.Disconnected) }
            .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), WatchConnection.Disconnected)

    /** Handles one Data Layer message from the node [sourceNodeId]. Main-safe; never throws (except cancellation). */
    internal suspend fun onMessage(
        sourceNodeId: String,
        path: String,
        payload: ByteArray,
    ): MessageOutcome =
        when (path) {
            WatchPaths.SENSOR_BATCH -> onBatch(sourceNodeId, payload)
            WatchPaths.MOMENT_MARK -> onMark(payload)
            WatchPaths.AROUSAL_VERDICTS -> onVerdicts(sourceNodeId, payload)
            else -> MessageOutcome.IGNORED
        }

    /**
     * Arousal test: handles one raw watch file streamed over a channel, path `<RAW_FILE_PREFIX><fileId>/<ms>`. The
     * file is acknowledged on [WatchPaths.ACK_RAW] only when the sink reports it stored. [input] is closed here when
     * the path is malformed; the caller closes it otherwise. Never throws (except cancellation).
     */
    internal suspend fun onRawChannel(
        sourceNodeId: String,
        path: String,
        input: InputStream,
    ): MessageOutcome {
        val name = parseRawPath(path)
        return when {
            name == null -> {
                runCatching { input.close() }
                MessageOutcome.MALFORMED
            }

            !rawSink.accepts -> {
                MessageOutcome.IGNORED
            }

            guarded { rawSink.storeRawFile(name.fileId, name.windowStart, sourceNodeId, input) } != true -> {
                MessageOutcome.NOT_STORED
            }

            else -> {
                acknowledgeRaw(sourceNodeId, name.fileId)
            }
        }
    }

    private suspend fun acknowledgeRaw(
        sourceNodeId: String,
        fileId: UUID,
    ): MessageOutcome {
        val ack = WatchMessageCodec.encodeRawAck(RawFileAck(fileId))
        // A lost ack only makes the watch resend the file, which is stored once (idempotent by fileId).
        val acked = guarded { messenger.send(sourceNodeId, WatchPaths.ACK_RAW, ack) } != null
        return if (acked) MessageOutcome.STORED_AND_ACKED else MessageOutcome.STORED_ACK_FAILED
    }

    /** The file id and window start of a raw channel path; `null` when the path is malformed. */
    private fun parseRawPath(path: String): RawFileName? {
        val parts = path.removePrefix(WatchPaths.RAW_FILE_PREFIX).split('/')
        val fileId = parts.firstOrNull()?.let(::canonicalUuid)
        val windowStart = parts.getOrNull(1)?.toLongOrNull()?.let(::epochMillisOrNull)
        val wellFormed = path.startsWith(WatchPaths.RAW_FILE_PREFIX) && parts.size == 2
        return if (wellFormed && fileId != null && windowStart != null) RawFileName(fileId, windowStart) else null
    }

    private suspend fun onBatch(
        sourceNodeId: String,
        payload: ByteArray,
    ): MessageOutcome {
        val batch = WatchMessageCodec.decodeBatch(payload)
        return when {
            batch == null -> MessageOutcome.MALFORMED
            guarded { sink.ingest(batch) } != true -> MessageOutcome.NOT_STORED
            else -> acknowledge(sourceNodeId, batch)
        }
    }

    private suspend fun acknowledge(
        sourceNodeId: String,
        batch: SensorBatch,
    ): MessageOutcome {
        storedBatches.tryEmit(batch)
        val ack = WatchMessageCodec.encodeAck(SensorBatchAck(batch.batchId))
        // A lost ack only makes the watch resend the batch, which is stored once (idempotent by batchId).
        val acked = guarded { messenger.send(sourceNodeId, WatchPaths.ACK, ack) } != null
        return if (acked) MessageOutcome.STORED_AND_ACKED else MessageOutcome.STORED_ACK_FAILED
    }

    private suspend fun onMark(payload: ByteArray): MessageOutcome {
        val event = WatchMessageCodec.decodeMark(payload)
        return when {
            event == null -> {
                MessageOutcome.MALFORMED
            }

            guarded { sink.mark(event) } == null -> {
                MessageOutcome.NOT_STORED
            }

            else -> {
                receivedMarks.tryEmit(event)
                MessageOutcome.MARKED
            }
        }
    }

    /**
     * Arousal test: hands a verdict message to the debug receiver, which acks it through
     * [WatchPaths.ACK_AROUSAL_VERDICTS] once stored. Without a receiver (release) the message is ignored, not acked.
     */
    private suspend fun onVerdicts(
        sourceNodeId: String,
        payload: ByteArray,
    ): MessageOutcome {
        val receiver = verdictReceiver ?: return MessageOutcome.IGNORED
        val handled =
            guarded {
                receiver.onVerdicts(sourceNodeId, payload) { bytes ->
                    guarded { messenger.send(sourceNodeId, WatchPaths.ACK_AROUSAL_VERDICTS, bytes) } != null
                }
            }
        return if (handled != null) MessageOutcome.FORWARDED else MessageOutcome.NOT_STORED
    }

    /** Runs [block]; any failure except cancellation becomes `null` (the watch resends an unacknowledged batch). */
    @Suppress("TooGenericExceptionCaught") // The sink and the Data Layer may fail in any way; none may crash the app.
    private suspend fun <T : Any> guarded(block: suspend () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    private fun List<WatchNode>.toConnection(): WatchConnection {
        val node = firstOrNull { it.nearby } ?: firstOrNull()
        return node?.let { WatchConnection.Connected(it.displayName) } ?: WatchConnection.Disconnected
    }

    private companion object {
        /** About one batch per 60 s; a slow collector loses old notifications, never data (it is already stored). */
        const val BUFFER = 16
        val DROP = BufferOverflow.DROP_OLDEST
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** A raw watch file's name in a channel path: the file id and the start of its watch minute. */
private data class RawFileName(
    val fileId: UUID,
    val windowStart: Instant,
)

/** Only the canonical lower-case form the watch writes; anything else is malformed. */
private fun canonicalUuid(text: String): UUID? =
    runCatching { UUID.fromString(text) }.getOrNull()?.takeIf { it.toString() == text }

private fun epochMillisOrNull(millis: Long): Instant? = runCatching { Instant.ofEpochMilli(millis) }.getOrNull()

/** What [WearSensorSource.onMessage] did with a message (for tests and debugging). */
internal enum class MessageOutcome {
    /** The batch is stored (now or earlier) and the ack was sent. */
    STORED_AND_ACKED,

    /** The batch is stored but the ack could not be sent; the watch will resend it. */
    STORED_ACK_FAILED,

    /**
     * The sink did not store the batch (no ack, the watch resends it), the mark (lost: marks are not resent), or the
     * debug verdict receiver threw.
     */
    NOT_STORED,

    /** A moment mark was handed to the sink. */
    MARKED,

    /** A verdict message was handed to the debug verdict receiver (which decides what to ack). */
    FORWARDED,

    /** The payload could not be decoded; dropped without an ack. */
    MALFORMED,

    /** Not a phone-bound Thelpy path (e.g. our own `/thelpy/ack`); dropped. */
    IGNORED,
}
