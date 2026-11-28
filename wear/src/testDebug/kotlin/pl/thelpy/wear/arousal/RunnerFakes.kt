package pl.thelpy.wear.arousal

import kotlinx.coroutines.test.TestCoroutineScheduler
import pl.thelpy.wear.raw.BatteryLevelSource
import pl.thelpy.wear.raw.BatteryState
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** A minute-aligned, 30-second-aligned epoch base: virtual time 0 of every runner test. */
internal const val TEST_EPOCH_MS: Long = 1_764_331_200_000L

/**
 * A clock that reads [TEST_EPOCH_MS] plus the virtual time of [scheduler] plus [offsetMs] (a wall-clock jump: the
 * scheduler is not moved). [broken] makes every read throw, as a failing clock would.
 */
internal class TestArousalClock(
    private val scheduler: TestCoroutineScheduler,
) : Clock() {
    var offsetMs: Long = 0L
    var broken: Boolean = false

    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId): Clock = this

    override fun instant(): Instant = Instant.ofEpochMilli(millis())

    override fun millis(): Long {
        check(!broken) { "clock broken for the test" }
        return TEST_EPOCH_MS + scheduler.currentTime + offsetMs
    }
}

/** Records what the runner queues; [failAdds] makes that many upcoming adds throw an IOException. */
internal class FakeVerdictQueue : VerdictQueue {
    /** Verdicts stored since the last [clear]. */
    val stored = mutableListOf<WireVerdict>()
    var sendCalls = 0
        private set
    var clearCalls = 0
        private set
    var failAdds = 0

    override suspend fun add(verdict: WireVerdict) {
        if (failAdds > 0) {
            failAdds--
            throw IOException("disk full")
        }
        stored.add(verdict)
    }

    override suspend fun sendPending() {
        sendCalls++
    }

    override suspend fun clear() {
        clearCalls++
        stored.clear()
    }
}

/** A battery whose state the test sets; null is an unknown battery. */
internal class FakeBatteryLevelSource(
    var state: BatteryState?,
) : BatteryLevelSource {
    override fun read(): BatteryState? = state
}

/** Keeps every message the runner logs, for checking what may be in it. */
internal class RecordingArousalLog : ArousalLog {
    val messages = mutableListOf<String>()

    override fun debug(message: String) {
        messages.add(message)
    }
}

/** The model file of the debug assets, read from the module directory (unit tests run there). */
internal fun appFieldModelJson(): String = File("src/debug/assets/arousal/app_field.json").readText()

/** Counts how often the runner reads the model. */
internal class CountingModelSource(
    private val text: () -> String = ::appFieldModelJson,
) : ArousalModelSource {
    var reads = 0
        private set

    override fun read(): String {
        reads++
        return text()
    }
}
