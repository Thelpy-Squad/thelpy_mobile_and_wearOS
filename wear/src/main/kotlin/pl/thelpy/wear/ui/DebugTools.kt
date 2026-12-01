package pl.thelpy.wear.ui

import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import kotlinx.coroutines.flow.Flow
import pl.thelpy.wear.sensing.TrackerKind

/**
 * The debug part of the status screen (W-011), bound only in debug builds (src/debug); release builds have no
 * binding, so `Optional<DebugTools>` is empty there and neither the data nor the panel exists. Counts and timings
 * only, never a sensor value.
 */
internal interface DebugTools {
    /** Samples per minute, dropped counters and the send interval; updates while collected. */
    fun observe(): Flow<DebugInfo>

    /** Override of the send interval, one of `WearConfig.debugSendIntervalChoicesMinutes`. */
    suspend fun setSendIntervalMinutes(minutes: Long)

    /** Adds the debug panel's items to the status list. */
    fun ScalingLazyListScope.debugItems(
        info: DebugInfo,
        onSetSendInterval: (Long) -> Unit,
    )
}

/** What the debug panel shows. */
internal data class DebugInfo(
    /** Readings per tracker in the last full minute. */
    val samplesPerMinute: Map<TrackerKind, Int>,
    /** Batches deleted after 24 h without reaching the phone. */
    val droppedBatches: Long,
    /** Moment marks deleted after 24 h without reaching the phone. */
    val droppedMarks: Long,
    /** The send interval in use (the override, or 5 min). */
    val sendIntervalMinutes: Long,
    /** Arousal field test (D-099): model verdicts the Data Layer accepted for the phone. A count only. */
    val sentVerdicts: Long = 0,
)
