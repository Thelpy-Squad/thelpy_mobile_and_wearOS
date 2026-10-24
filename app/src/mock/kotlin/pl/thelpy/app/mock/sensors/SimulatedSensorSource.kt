package pl.thelpy.app.mock.sensors

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.model.WatchConnection
import pl.thelpy.core.sensors.SensorBatchSink
import pl.thelpy.core.sensors.SensorDataSource
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** How fast a scenario is played. */
internal enum class SimulationPace(
    /** Wait before each 60 s batch. */
    val batchDelay: Duration,
) {
    /** One batch per minute, timeline starts now (like the real watch). */
    REAL_TIME(SensorScenario.BATCH_LENGTH),

    /** Batches back to back, timeline ends now (moments appear within seconds, in the recent past). */
    ACCELERATED(Duration.ofMillis(ACCELERATED_BATCH_DELAY_MS)),
}

private const val ACCELERATED_BATCH_DELAY_MS = 50L

/**
 * The mock flavor's watch (SPEC §10.2): plays a [SensorScenario] and hands every batch to [SensorBatchSink], exactly
 * like `WearSensorSource` does with real watch messages, so the whole pipeline (windows → `StressDetector` → moment)
 * runs on simulated data. The default mock flavor never receives real watch data (different applicationId, SPEC §10.1);
 * only mockDebug built with `-Pthelpy.realWatch=true` binds the real watch instead (D-082).
 */
@Singleton
internal class SimulatedSensorSource
    @Inject
    constructor(
        private val sink: SensorBatchSink,
        private val clock: Clock,
    ) : SensorDataSource {
        private val batchFlow = MutableSharedFlow<SensorBatch>(extraBufferCapacity = FLOW_BUFFER)
        private val markFlow = MutableSharedFlow<MomentMarkEvent>(extraBufferCapacity = FLOW_BUFFER)
        private val connectionState = MutableStateFlow<WatchConnection>(WatchConnection.Connected(MODEL_NAME))

        override val batches: Flow<SensorBatch> = batchFlow.asSharedFlow()
        override val marks: Flow<MomentMarkEvent> = markFlow.asSharedFlow()
        override val connection: StateFlow<WatchConnection> = connectionState.asStateFlow()

        /**
         * Plays [scenario] at [pace] (suspends until the last batch; cancel to stop). Returns the number of batches
         * the sink stored. [onProgress] gets the number of batches sent so far.
         */
        suspend fun play(
            scenario: SensorScenario,
            pace: SimulationPace = SimulationPace.ACCELERATED,
            onProgress: (sent: Int) -> Unit = {},
        ): Int {
            val now = clock.instant().truncatedTo(ChronoUnit.MINUTES)
            val start: Instant =
                when (pace) {
                    SimulationPace.REAL_TIME -> now
                    SimulationPace.ACCELERATED -> now.minus(scenario.duration)
                }
            var stored = 0
            scenario.batches(start).forEachIndexed { index, batch ->
                delay(pace.batchDelay.toMillis())
                if (sink.ingest(batch)) stored++
                batchFlow.tryEmit(batch)
                onProgress(index + 1)
            }
            return stored
        }

        /** "Oznacz moment" on the simulated watch tile: a MANUAL moment now. */
        suspend fun mark() {
            val event = MomentMarkEvent(UUID.randomUUID(), clock.instant())
            sink.mark(event)
            markFlow.tryEmit(event)
        }

        fun setConnected(connected: Boolean) {
            connectionState.value =
                if (connected) WatchConnection.Connected(MODEL_NAME) else WatchConnection.Disconnected
        }

        companion object {
            const val MODEL_NAME = "Galaxy Watch8 (symulator)"
            private const val FLOW_BUFFER = 16

            /**
             * Resting baseline matching the simulated signal (IBI 800 ± 25 ms ⇒ about 75 bpm, RMSSD about 35 ms),
             * with MADs wide enough that rest never qualifies. Seeded instead of simulating the 7 learning days.
             */
            fun simulatedBaseline(computedAt: Instant): Baseline =
                Baseline(
                    computedAt = computedAt,
                    rmssdMedian = 35.0,
                    rmssdMad = 6.0,
                    hrMedian = 75.0,
                    hrMad = 3.0,
                    daysOfData = 7,
                )
        }
    }
