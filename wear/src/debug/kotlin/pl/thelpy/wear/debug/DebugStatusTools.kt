package pl.thelpy.wear.debug

import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import pl.thelpy.wear.WearConfig
import pl.thelpy.wear.arousal.VerdictOutbox
import pl.thelpy.wear.outbox.BatchOutbox
import pl.thelpy.wear.sensing.TrackerKind
import pl.thelpy.wear.ui.DebugInfo
import pl.thelpy.wear.ui.DebugTools
import java.time.Duration
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Debug builds only: the status screen's debug panel (W-011) — samples per minute of each tracker
 * ([DebugSampleRates], refreshed every [RATE_REFRESH]), the outbox's dropped counters, the model verdicts sent to the
 * phone ([VerdictOutbox], arousal test, a count only) and the send-interval override
 * ([DebugSendInterval], 1 / 5 / 15 min; WEAR_DEVICE_CHECKS B-1 "nadpisanie interwału wysyłki").
 */
@Singleton
internal class DebugStatusTools
    @Inject
    constructor(
        private val rates: DebugSampleRates,
        private val outbox: BatchOutbox,
        private val interval: DebugSendInterval,
        private val verdicts: VerdictOutbox,
    ) : DebugTools {
        override fun observe(): Flow<DebugInfo> =
            combine(
                rateTicks(),
                outbox.observeStatus(),
                interval.overrideMinutes,
                verdicts.observeSent(),
            ) { perMinute, status, override, sentVerdicts ->
                DebugInfo(
                    samplesPerMinute = perMinute,
                    droppedBatches = status.droppedBatches,
                    droppedMarks = status.droppedMarks,
                    sendIntervalMinutes = override ?: WearConfig.SEND_INTERVAL_MINUTES,
                    sentVerdicts = sentVerdicts,
                )
            }

        override suspend fun setSendIntervalMinutes(minutes: Long) {
            interval.setOverrideMinutes(minutes)
        }

        override fun ScalingLazyListScope.debugItems(
            info: DebugInfo,
            onSetSendInterval: (Long) -> Unit,
        ) {
            debugPanelItems(info, onSetSendInterval)
        }

        private fun rateTicks(): Flow<Map<TrackerKind, Int>> =
            flow {
                while (true) {
                    emit(rates.perMinute())
                    delay(RATE_REFRESH.toMillis())
                }
            }

        companion object {
            /** How often the panel re-reads the counters while the screen is visible. */
            val RATE_REFRESH: Duration = Duration.ofSeconds(10)
        }
    }
