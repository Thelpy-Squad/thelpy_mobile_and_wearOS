package pl.thelpy.wear

import java.time.Duration

/** Timing of the watch app (M9 brief §4): 60 s batches, a bundled send about every 5 minutes, 24 h outbox. */
internal object WearConfig {
    /**
     * Interval of the bundled send: pending batches go to the phone together once the oldest data is this old.
     * Release builds always use it; debug builds may override it (`SendIntervalSource`, 1/5/15 min).
     */
    const val SEND_INTERVAL_MINUTES: Long = 5

    val sendInterval: Duration = Duration.ofMinutes(SEND_INTERVAL_MINUTES)

    /** Choices of the debug-only send-interval override (W-011 debug status). */
    val debugSendIntervalChoicesMinutes: List<Long> = listOf(1, 5, 15)

    /** One [pl.thelpy.core.model.SensorBatch] covers this much wall-clock time. */
    val batchWindow: Duration = Duration.ofSeconds(60)

    /** Unsent batches and marks older than this are deleted (and counted as dropped). */
    val outboxRetention: Duration = Duration.ofHours(24)
}
