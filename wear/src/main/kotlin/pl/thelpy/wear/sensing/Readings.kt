package pl.thelpy.wear.sensing

import java.time.Instant

/*
 * Plain readings from the watch trackers (M9 brief §2/§3). `SensorTrackers` (W-009) emits them; `SimTrackers` makes
 * them up, the samsung flavor's adapter (W-010) maps the Samsung Health Sensor SDK data points to them and is the only
 * code that touches SDK types. Raw sensor values: never logged in release builds.
 */

/** One reading of a tracker, at the tracker's own timestamp [ts]. */
internal sealed interface SensorReading {
    val ts: Instant
}

/**
 * One HEART_RATE_CONTINUOUS data point: one timestamp and 0–4 inter-beat intervals in ms ([ibiMs], IBI_LIST) with
 * the tracker's quality flag of each ([ibiStatus], IBI_STATUS_LIST, same length and order). Nothing is filtered on
 * the watch: every interval goes to the phone, which cleans them (`:core:sensing`).
 *
 * [bpm] and [hrStatus] are the data point's HEART_RATE and HEART_RATE_STATUS (arousal test; `null` when absent). They
 * are not part of the batches.
 */
internal data class HrReading(
    override val ts: Instant,
    val ibiMs: List<Int>,
    val ibiStatus: List<Int>,
    val bpm: Int? = null,
    val hrStatus: Int? = null,
) : SensorReading {
    init {
        require(ibiMs.size == ibiStatus.size) { "IBI list and status list must have the same length" }
    }
}

/**
 * One EDA_CONTINUOUS data point: skin conductance [value] and the tracker's [status], both passed through; [status]
 * is `null` when the data point has none (omitted on the wire).
 */
internal data class EdaReading(
    override val ts: Instant,
    val value: Float,
    val status: Int?,
) : SensorReading

/** One ACCELEROMETER_CONTINUOUS sample (about 25 Hz); reduced to a variance per second before sending. */
internal data class AccelReading(
    override val ts: Instant,
    val x: Float,
    val y: Float,
    val z: Float,
) : SensorReading

/** Android 3-axis sensor sample (arousal test): accelerometer m/s² incl. gravity, gyroscope rad/s, gravity m/s². */
internal data class ImuReading(
    override val ts: Instant,
    val kind: TrackerKind,
    val x: Float,
    val y: Float,
    val z: Float,
) : SensorReading

/**
 * Android single-value sample (arousal test): PRESSURE hPa, LIGHT lux, STEP_COUNTER cumulative steps,
 * HEART_RATE_ANDROID bpm (+ its [accuracy]).
 */
internal data class ScalarReading(
    override val ts: Instant,
    val kind: TrackerKind,
    val value: Float,
    val accuracy: Int? = null,
) : SensorReading

/**
 * Samsung "HR Raw" sensor (type 69682, 25 Hz, arousal test): its 16 values are integers carried in float bits; [values]
 * holds `Float.floatToRawIntBits` of each.
 */
internal data class PpgRawReading(
    override val ts: Instant,
    val values: List<Int>,
) : SensorReading

/** Samsung SDK PPG_CONTINUOUS (green, arousal test): ADC value and status. */
internal data class PpgReading(
    override val ts: Instant,
    val green: Int,
    val status: Int?,
) : SensorReading
