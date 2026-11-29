package pl.thelpy.wear.sensing

import com.samsung.android.service.health.tracking.data.DataPoint
import com.samsung.android.service.health.tracking.data.ValueKey
import java.time.Instant

/**
 * The thin adapter from Samsung Health Sensor SDK data points to our readings (W-010, M9 brief §3). With
 * [SamsungTrackerBackend] the only code that touches SDK types. Key names are the SDK 1.4.1 API (`ValueKey.*Set`).
 * Nothing is filtered: statuses are passed through for the phone's cleaning (`:core:sensing`).
 */
internal object SamsungDataPoints {
    /**
     * Raw accelerometer counts per g. The SDK delivers ACCELEROMETER_X/Y/Z as raw integers; Samsung's sample code
     * converts them with `9.81 / (16383.75 / 4.0)` (±4 g range). Unconfirmed on the Watch 8: device check
     * "accelerometer scale" (at rest the magnitude must be about 9.8 m/s²).
     */
    const val ACCEL_RAW_PER_G: Float = 16383.75f / 4f
    const val GRAVITY: Float = 9.81f

    fun readings(
        kind: TrackerKind,
        points: List<DataPoint>,
    ): List<SensorReading> =
        points.mapNotNull { point ->
            when (kind) {
                TrackerKind.HEART_RATE -> heartRate(point)

                TrackerKind.EDA -> eda(point)

                TrackerKind.ACCELEROMETER -> accelerometer(point)

                TrackerKind.PPG -> ppg(point)

                TrackerKind.ANDROID_ACCELEROMETER,
                TrackerKind.GYROSCOPE,
                TrackerKind.GRAVITY,
                TrackerKind.PRESSURE,
                TrackerKind.LIGHT,
                TrackerKind.STEP_COUNTER,
                TrackerKind.HEART_RATE_ANDROID,
                TrackerKind.PPG_RAW,
                -> null
            }
        }

    /**
     * One HeartRateSet data point: its timestamp for every interval of IBI_LIST, in list order, each with its entry
     * of IBI_STATUS_LIST. The SDK gives both lists the same length; should one ever be longer, its extra entries are
     * dropped (an interval without a status cannot be judged by the phone). HEART_RATE and HEART_RATE_STATUS are
     * carried along when the point has them (arousal test).
     */
    fun heartRate(point: DataPoint): HrReading {
        val ibis: List<Int> = point.valueOrNull(ValueKey.HeartRateSet.IBI_LIST).orEmpty()
        val statuses: List<Int> = point.valueOrNull(ValueKey.HeartRateSet.IBI_STATUS_LIST).orEmpty()
        val count = minOf(ibis.size, statuses.size)
        return HrReading(
            ts = point.ts(),
            ibiMs = ibis.take(count),
            ibiStatus = statuses.take(count),
            bpm = point.valueOrNull(ValueKey.HeartRateSet.HEART_RATE),
            hrStatus = point.valueOrNull(ValueKey.HeartRateSet.HEART_RATE_STATUS),
        )
    }

    /** PPG_CONTINUOUS green (arousal test): the ADC value and its status; `null` when the point has no green value. */
    fun ppg(point: DataPoint): PpgReading? {
        val green: Int = point.valueOrNull(ValueKey.PpgSet.PPG_GREEN) ?: return null
        return PpgReading(ts = point.ts(), green = green, status = point.valueOrNull(ValueKey.PpgSet.GREEN_STATUS))
    }

    /**
     * EdaSet: SKIN_CONDUCTANCE and STATUS passed through (no STATUS → `null`, omitted on the wire); `null` when the
     * point has no finite conductance (the phone would reject the whole batch).
     */
    fun eda(point: DataPoint): EdaReading? {
        val value: Float = point.valueOrNull(ValueKey.EdaSet.SKIN_CONDUCTANCE)?.takeIf { it.isFinite() } ?: return null
        val status: Int? = point.valueOrNull(ValueKey.EdaSet.STATUS)
        return EdaReading(ts = point.ts(), value = value, status = status)
    }

    /** AccelerometerSet: raw x/y/z → m/s² ([ACCEL_RAW_PER_G]); `null` when an axis is missing. */
    fun accelerometer(point: DataPoint): AccelReading? {
        val x: Int? = point.valueOrNull(ValueKey.AccelerometerSet.ACCELEROMETER_X)
        val y: Int? = point.valueOrNull(ValueKey.AccelerometerSet.ACCELEROMETER_Y)
        val z: Int? = point.valueOrNull(ValueKey.AccelerometerSet.ACCELEROMETER_Z)
        return if (x == null || y == null || z == null) {
            null
        } else {
            AccelReading(point.ts(), x = x.toMetersPerSecond2(), y = y.toMetersPerSecond2(), z = z.toMetersPerSecond2())
        }
    }

    private fun DataPoint.ts(): Instant = Instant.ofEpochMilli(timestamp)

    /**
     * The value of [key], `null` when the point does not carry it. SDK 1.4.1's `getValue` dereferences the map entry
     * without a check, so a missing key throws NullPointerException instead of returning `null`.
     */
    @Suppress("TooGenericExceptionCaught", "SwallowedException") // See above: the SDK's way of saying "absent".
    private fun <T> DataPoint.valueOrNull(key: ValueKey<T>): T? =
        try {
            getValue(key)
        } catch (e: NullPointerException) {
            null
        }

    private fun Int.toMetersPerSecond2(): Float = this * GRAVITY / ACCEL_RAW_PER_G
}
