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
 */
internal data class HrReading(
    override val ts: Instant,
    val ibiMs: List<Int>,
    val ibiStatus: List<Int>,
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
