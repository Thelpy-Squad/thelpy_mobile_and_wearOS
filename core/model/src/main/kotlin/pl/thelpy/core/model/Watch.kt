@file:UseSerializers(InstantIsoSerializer::class, UuidStringSerializer::class)

package pl.thelpy.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.Duration
import java.time.Instant
import java.util.UUID

/*
 * Watch ↔ phone messages (SPEC §10.1), sent as UTF-8 JSON over the Wearable Data Layer and encoded on both ends with
 * [ThelpyWireJson] (W-003). Instants are ISO-8601 strings (`2026-03-02T08:00:00.812Z`), ids are UUID strings, field
 * names are the property names below. Golden examples: the `.example.json` files in `contracts/wear`. Raw sensor
 * data never leaves the phone after it arrives (SPEC §7.1). Contract changes are additive only (new optional fields
 * with defaults): an older phone ignores unknown fields, an older watch omits new ones.
 */

/**
 * Message on path [WatchPaths.SENSOR_BATCH]: 60 s of samples. The watch sends the pending batches together about every
 * 5 minutes. Ingestion is idempotent by [batchId]. [eda] and [motion] are omitted from the JSON when empty.
 */
@Serializable
public data class SensorBatch(
    val batchId: UUID,
    val deviceId: String,
    val sentAt: Instant,
    val ibi: List<IbiSample>,
    val eda: List<EdaSample> = emptyList(),
    val motion: List<MotionSample> = emptyList(),
)

/** One inter-beat interval: beat at [ts], [ms] since the previous beat, watch quality [status] (0 = OK). */
@Serializable
public data class IbiSample(
    val ts: Instant,
    val ms: Int,
    val status: Int,
)

/**
 * Electrodermal activity level at [ts]. [status] is the watch tracker's quality flag, passed through unchanged
 * (optional, omitted when `null`); the phone does not store it (W-003).
 */
@Serializable
public data class EdaSample(
    val ts: Instant,
    val value: Float,
    val status: Int? = null,
)

/** Accelerometer magnitude variance at [ts] (population variance over one second). */
@Serializable
public data class MotionSample(
    val ts: Instant,
    val variance: Float,
)

/** Message on path [WatchPaths.MOMENT_MARK]: the patient tapped "Oznacz moment" on the watch. */
@Serializable
public data class MomentMarkEvent(
    val id: UUID,
    val ts: Instant,
)

/** Phone → watch acknowledgement on path [WatchPaths.ACK], sent only after the batch is persisted. */
@Serializable
public data class SensorBatchAck(
    val batchId: UUID,
)

/**
 * Arousal field test (branch `feat/arousal-test`, debug builds only): phone → watch acknowledgement on
 * [WatchPaths.ACK_RAW] of one raw per-minute file received over a `ChannelClient` channel on
 * `[WatchPaths.RAW_FILE_PREFIX]<fileId>/<windowStartEpochMillis>`, sent only after the file is stored. Format of the
 * file: `uni-ml-project/docs/test-export-format.md`.
 */
@Serializable
public data class RawFileAck(
    val fileId: UUID,
)

/** Timing shared by the watch and the phone (M9). */
public object WatchTiming {
    /**
     * The watch sends all pending 60 s batches together at this interval (`WearConfig.sendIntervalMinutes` in
     * `:wear`, debug-overridable there); a moment mark is sent at once. The phone derives its staleness and
     * prompt-age thresholds from it.
     */
    public val SEND_INTERVAL: Duration = Duration.ofMinutes(5)
}

/** Data Layer message paths and capability names shared by the phone and the watch. */
public object WatchPaths {
    public const val PREFIX: String = "/thelpy"
    public const val SENSOR_BATCH: String = "$PREFIX/sensor-batch"
    public const val MOMENT_MARK: String = "$PREFIX/moment-mark"
    public const val ACK: String = "$PREFIX/ack"

    /**
     * Arousal test: channel path prefix of one raw per-minute file, `/thelpy/raw/<fileId>/<windowStartEpochMillis>`
     * (ChannelClient; too large for a message).
     */
    public const val RAW_FILE_PREFIX: String = "$PREFIX/raw/"

    /** Arousal test: [RawFileAck] path. Starts with [ACK], so the watch's existing ack listener filter receives it. */
    public const val ACK_RAW: String = "$PREFIX/ack-raw"

    /**
     * Arousal field test (debug builds only): watch → phone message with up to 120 model verdicts (UTF-8 JSON
     * `{"v":1,"verdicts":[...]}`, golden example `contracts/wear/arousal-verdicts.example.json`). Matches the phone
     * listener's `/thelpy` filter. Only debug builds of the phone handle it; release ignores the path.
     */
    public const val AROUSAL_VERDICTS: String = "$PREFIX/arousal/verdicts"

    /**
     * Arousal field test: phone → watch ack of stored verdicts `{"v":1,"t":[...]}`; starts with [ACK] (watch filter).
     */
    public const val ACK_AROUSAL_VERDICTS: String = "$ACK/arousal-verdicts"

    /** Capability the phone app declares (remote flavor `res/values/wear.xml`); the watch sends only to it. */
    public const val CAP_PHONE: String = "thelpy_phone"

    /** Capability the watch app declares; the phone shows a watch as connected only when it advertises this. */
    public const val CAP_WATCH: String = "thelpy_watch"
}

/** Watch connection state (SPEC §10.2). */
public sealed interface WatchConnection {
    public data object Disconnected : WatchConnection

    public data class Connected(
        val modelName: String,
    ) : WatchConnection
}

/**
 * What the phone shows about the watch (W-004): the [WatchConnection] plus whether data still arrives. `lastBatchAt`
 * is when the phone last stored a batch from the watch (phone clock), `null` when none is stored (none yet, or none
 * within the 7-day raw-data retention). The staleness threshold lives in `:core:data` (`WatchStaleness`).
 */
public sealed interface WatchStatus {
    /** No watch with the Thelpy watch app is reachable. */
    public data object Disconnected : WatchStatus

    /** Reachable, and the last batch is recent (or none was stored yet: the first bundle comes within minutes). */
    public data class Connected(
        val modelName: String,
        val lastBatchAt: Instant?,
    ) : WatchStatus

    /** Reachable, but no batch arrived for longer than the staleness threshold. Information, never an alarm. */
    public data class Stale(
        val modelName: String,
        val lastBatchAt: Instant,
    ) : WatchStatus
}
