package pl.thelpy.core.model

import java.time.Instant
import java.util.UUID

/*
 * Watch → phone messages (SPEC §10.1), sent as JSON over the Wearable Data Layer. Raw sensor data never leaves
 * the phone after it arrives (SPEC §7.1). JSON parsing lives in `:core:sensors`.
 */

/** Message on path [WatchPaths.SENSOR_BATCH], about one per 60 s. Ingestion is idempotent by [batchId]. */
public data class SensorBatch(
    val batchId: UUID,
    val deviceId: String,
    val sentAt: Instant,
    val ibi: List<IbiSample>,
    val eda: List<EdaSample>,
    val motion: List<MotionSample>,
)

/** One inter-beat interval: beat at [ts], [ms] since the previous beat, watch quality [status] (0 = OK). */
public data class IbiSample(
    val ts: Instant,
    val ms: Int,
    val status: Int,
)

/** Electrodermal activity level at [ts]. */
public data class EdaSample(
    val ts: Instant,
    val value: Float,
)

/** Accelerometer magnitude variance at [ts]. */
public data class MotionSample(
    val ts: Instant,
    val variance: Float,
)

/** Message on path [WatchPaths.MOMENT_MARK]: the patient tapped "Oznacz moment" on the watch tile. */
public data class MomentMarkEvent(
    val id: UUID,
    val ts: Instant,
)

/** Phone → watch acknowledgement on path [WatchPaths.ACK], sent only after the batch is persisted. */
public data class SensorBatchAck(
    val batchId: UUID,
)

/** Data Layer message paths shared by the phone and the watch. */
public object WatchPaths {
    public const val PREFIX: String = "/thelpy"
    public const val SENSOR_BATCH: String = "$PREFIX/sensor-batch"
    public const val MOMENT_MARK: String = "$PREFIX/moment-mark"
    public const val ACK: String = "$PREFIX/ack"
}

/** Watch connection state (SPEC §10.2). */
public sealed interface WatchConnection {
    public data object Disconnected : WatchConnection

    public data class Connected(
        val modelName: String,
    ) : WatchConnection
}
