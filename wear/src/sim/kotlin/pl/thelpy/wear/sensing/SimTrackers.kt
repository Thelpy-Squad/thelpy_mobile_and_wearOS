package pl.thelpy.wear.sensing

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import java.time.Clock
import java.time.Duration

/**
 * [SensorTrackers] of the sim flavor (W-009): [SimSignals] played in real time. Every [tick] it emits the readings
 * whose timestamps passed on [clock] since the last tick, so a test drives it with a test clock and virtual time.
 * Each collection starts a new signal at the clock's current instant with the same [seed] (deterministic). A gap
 * longer than [MAX_CATCH_UP] (the process was frozen) is skipped, like a watch that was asleep.
 */
internal class SimTrackers(
    private val clock: Clock,
    private val seed: Long,
    private val tick: Duration = TICK,
) : SensorTrackers {
    private val state = MutableStateFlow(allTrackers(TrackerHealth.Off))

    override val health: StateFlow<Map<TrackerKind, TrackerHealth>> = state.asStateFlow()

    override fun readings(): Flow<SensorReading> =
        flow {
            val signals = SimSignals(seed, clock.instant())
            state.value = allTrackers(TrackerHealth.Running)
            try {
                while (true) {
                    delay(tick.toMillis())
                    val now = clock.instant()
                    if (Duration.between(signals.cursor, now) > MAX_CATCH_UP) signals.skipTo(now)
                    signals.readingsUntil(now).forEach { emit(it) }
                }
            } finally {
                state.value = allTrackers(TrackerHealth.Off)
            }
        }

    companion object {
        val TICK: Duration = Duration.ofSeconds(1)
        val MAX_CATCH_UP: Duration = Duration.ofMinutes(1)

        /** Seed of the installed sim app: every collection plays the same day. */
        const val DEFAULT_SEED: Long = 27
    }
}
