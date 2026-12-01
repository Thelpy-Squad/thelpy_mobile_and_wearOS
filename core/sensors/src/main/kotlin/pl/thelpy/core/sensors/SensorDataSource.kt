package pl.thelpy.core.sensors

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.model.WatchConnection
import pl.thelpy.core.model.WatchPaths
import java.io.InputStream
import java.time.Instant
import java.util.UUID

/**
 * Where watch data comes from (SPEC §10.2): `WearSensorSource` in the remote flavor (T-062), `SimulatedSensorSource`
 * in the mock flavor (T-035a). Bound in `:app`; features never see it — they read `WatchRepository.connection` from
 * `:core:data`.
 */
public interface SensorDataSource {
    public val batches: Flow<SensorBatch>

    public val marks: Flow<MomentMarkEvent>

    public val connection: StateFlow<WatchConnection>
}

/**
 * Receives watch data inside the phone (SPEC §10.2). Declared here so the sources need no dependency on `:core:data`;
 * implemented by `SensorRepository` in `:core:data` (CLAUDE.md "Upward calls go through interfaces").
 */
public interface SensorBatchSink {
    /**
     * Persists [batch] idempotently by `batchId`. Returns `true` when the batch is handled — stored (now or by an
     * earlier call) or deliberately discarded because the patient has not given the sensor-data consent — so the source
     * may acknowledge it to the watch; `false` when it could not be stored (the watch resends it).
     */
    public suspend fun ingest(batch: SensorBatch): Boolean

    /**
     * The patient tapped "Oznacz moment" on the watch (idempotent by event id). Marks are not acknowledged: the watch
     * sends each one at most once, so a failure here is not retried.
     */
    public suspend fun mark(event: MomentMarkEvent)
}

/** Arousal test: stores raw per-minute watch files (gzip CSV) received over a channel. Implemented in `:core:data`. */
public interface RawFileSink {
    /** `false` when the arousal test is off (the source then ignores raw channels entirely). */
    public val accepts: Boolean

    /**
     * Stores the file streamed from [input] idempotently by [fileId]. `true` = handled (stored now or earlier, or
     * discarded because the sensor-data consent is off) → the source acks; `false` = not stored (no ack, the watch
     * resends).
     */
    public suspend fun storeRawFile(
        fileId: UUID,
        windowStart: Instant,
        sourceNode: String,
        input: InputStream,
    ): Boolean
}

/**
 * Arousal field test (debug builds only): handles the watch's model verdict messages ([WatchPaths.AROUSAL_VERDICTS]).
 * Declared here so the listener needs no dependency on `:app`; implemented and bound only in `:app/src/debug`
 * (`@BindsOptionalOf` in this module: release binds nothing and the path is ignored).
 */
public interface ArousalVerdictReceiver {
    /**
     * Handles one message from the watch node [sourceNodeId]. Calls [ack] at most once with the ack payload once the
     * verdicts are stored; [ack] sends it to [sourceNodeId] on [WatchPaths.ACK_AROUSAL_VERDICTS] and returns `false`
     * when the Data Layer rejected it. Garbage payloads are ignored without an ack.
     */
    public suspend fun onVerdicts(
        sourceNodeId: String,
        payload: ByteArray,
        ack: suspend (ByteArray) -> Boolean,
    )
}
