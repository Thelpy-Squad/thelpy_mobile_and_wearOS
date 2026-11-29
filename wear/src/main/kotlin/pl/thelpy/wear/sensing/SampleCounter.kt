package pl.thelpy.wear.sensing

/**
 * Counts readings per tracker for the debug status screen ("samples/min", W-011). Only the count of readings, never
 * a value. Release builds bind a counter that does nothing (src/release); debug builds count (src/debug).
 */
internal fun interface SampleCounter {
    fun count(kind: TrackerKind)
}

/** The tracker a reading comes from. */
internal val SensorReading.kind: TrackerKind
    get() =
        when (this) {
            is HrReading -> TrackerKind.HEART_RATE
            is EdaReading -> TrackerKind.EDA
            is AccelReading -> TrackerKind.ACCELEROMETER
            is ImuReading -> kind
            is ScalarReading -> kind
            is PpgRawReading -> TrackerKind.PPG_RAW
            is PpgReading -> TrackerKind.PPG
        }
