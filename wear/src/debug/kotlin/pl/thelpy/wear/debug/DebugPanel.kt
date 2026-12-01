package pl.thelpy.wear.debug

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextToggleButton
import pl.thelpy.wear.R
import pl.thelpy.wear.WearConfig
import pl.thelpy.wear.sensing.TrackerKind
import pl.thelpy.wear.ui.DebugInfo
import pl.thelpy.wear.ui.theme.WearSpacing

/**
 * Debug builds only: the debug items at the end of the status list (W-011): samples per minute of each tracker, the
 * dropped counters, the count of model verdicts sent (arousal test; a count only, never a score or a result) and the
 * send-interval override chips 1 / 5 / 15 min ("Interwał wysyłki (debug)").
 */
internal fun ScalingLazyListScope.debugPanelItems(
    info: DebugInfo,
    onSetSendInterval: (Long) -> Unit,
) {
    item(key = "debug_header") {
        ListHeader { Text(stringResource(R.string.debug_header)) }
    }
    TrackerKind.entries.forEach { kind ->
        item(key = "debug_rate_$kind") {
            DebugLine(stringResource(kind.rateText(), info.samplesPerMinute[kind] ?: 0))
        }
    }
    item(key = "debug_dropped_batches") {
        DebugLine(stringResource(R.string.debug_dropped_batches, info.droppedBatches))
    }
    item(key = "debug_dropped_marks") {
        DebugLine(stringResource(R.string.debug_dropped_marks, info.droppedMarks))
    }
    item(key = "debug_sent_verdicts") {
        DebugLine(stringResource(R.string.debug_sent_verdicts, info.sentVerdicts))
    }
    item(key = "debug_interval_label") {
        DebugLine(stringResource(R.string.debug_send_interval))
    }
    item(key = "debug_interval_choices") {
        SendIntervalChoices(selected = info.sendIntervalMinutes, onSelect = onSetSendInterval)
    }
}

@Composable
private fun DebugLine(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier = modifier.fillMaxWidth(),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun SendIntervalChoices(
    selected: Long,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(WearSpacing.xs, Alignment.CenterHorizontally),
    ) {
        WearConfig.debugSendIntervalChoicesMinutes.forEach { minutes ->
            val description = stringResource(R.string.debug_send_interval_choice, minutes)
            TextToggleButton(
                checked = minutes == selected,
                onCheckedChange = { onSelect(minutes) },
                modifier = Modifier.semantics { contentDescription = description },
            ) {
                Text(minutes.toString())
            }
        }
    }
}

private fun TrackerKind.rateText(): Int =
    when (this) {
        TrackerKind.HEART_RATE -> R.string.debug_rate_heart_rate
        TrackerKind.EDA -> R.string.debug_rate_eda
        TrackerKind.ACCELEROMETER -> R.string.debug_rate_accelerometer
        TrackerKind.PPG -> R.string.debug_rate_ppg
        TrackerKind.ANDROID_ACCELEROMETER -> R.string.debug_rate_android_accelerometer
        TrackerKind.GYROSCOPE -> R.string.debug_rate_gyroscope
        TrackerKind.GRAVITY -> R.string.debug_rate_gravity
        TrackerKind.PRESSURE -> R.string.debug_rate_pressure
        TrackerKind.LIGHT -> R.string.debug_rate_light
        TrackerKind.STEP_COUNTER -> R.string.debug_rate_step_counter
        TrackerKind.HEART_RATE_ANDROID -> R.string.debug_rate_heart_rate_android
        TrackerKind.PPG_RAW -> R.string.debug_rate_ppg_raw
    }
