package pl.thelpy.wear.arousal

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import pl.thelpy.wear.arousal.engine.FilePdevStore
import pl.thelpy.wear.arousal.engine.ModelSpec
import pl.thelpy.wear.raw.BatteryState
import pl.thelpy.wear.sensing.AccelReading
import pl.thelpy.wear.sensing.HrReading
import pl.thelpy.wear.sensing.SensorReading
import java.io.File
import java.time.Instant
import kotlin.math.sin

class ArousalRunnerTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun aVerdictAppearsOnlyOnceItsLagHasPassed() =
        runTest {
            val rig = Rig(folder.newFolder())
            rig.play(accel(0, 60_000), untilMs = ArousalRunner.STEP_MS + ArousalRunner.LAG_MS - 1)
            assertTrue(rig.queue.stored.isEmpty())

            rig.advanceTo(ArousalRunner.STEP_MS + ArousalRunner.LAG_MS)
            assertEquals(listOf(TEST_EPOCH_MS + ArousalRunner.STEP_MS), rig.queue.stored.map { it.t })
            assertTrue(rig.queue.sendCalls > 0)

            rig.play(accel(60_000, 300_000), untilMs = 330_000)
            val times = rig.queue.stored.map { it.t }
            assertTrue(times.size > 1)
            assertTrue(times.all { it % ArousalRunner.STEP_MS == 0L })
            assertTrue(times.zipWithNext().all { (earlier, later) -> earlier < later })
        }

    @Test
    fun aStepWithNoSamplesAndNoWearGivesNoVerdict() =
        runTest {
            val rig = Rig(folder.newFolder())
            // No bpm and no inter-beat interval: the data point writes no raw row, so it does not make the step worn.
            rig.play(listOf(10_000L to hr(10_000, bpm = null, status = null, ibi = emptyList())), untilMs = 200_000)
            assertTrue(rig.queue.stored.isEmpty())
            assertEquals(0, rig.queue.sendCalls)
        }

    @Test
    fun aStepWithoutSamplesButWornIsComputed() =
        runTest {
            val rig = Rig(folder.newFolder())
            // An inter-beat interval writes a raw row (a minute) but no model input.
            rig.play(listOf(10_000L to hr(10_000, bpm = null, status = null)), untilMs = 130_000)
            assertEquals(listOf(30_000L, 60_000L, 90_000L), rig.queue.stored.map { it.t - TEST_EPOCH_MS })
            assertTrue(rig.queue.stored.all { it.worn })
        }

    @Test
    fun wornMeansAnArrivalMinuteStartsWithinNinetySecondsBeforeTheStep() =
        runTest {
            val rig = Rig(folder.newFolder())
            // Samples only in the minute that starts at 0: worn for the steps 30 s to 90 s, not for 120 s on.
            rig.play(accel(0, 60_000), untilMs = 240_000)
            val wornByStep = rig.queue.stored.associate { (it.t - TEST_EPOCH_MS) to it.worn }
            assertEquals(
                mapOf(
                    30_000L to true,
                    60_000L to true,
                    90_000L to true,
                    120_000L to false,
                    150_000L to false,
                    180_000L to false,
                ),
                wornByStep,
            )
        }

    @Test
    fun onWristNeedsAValidHeartRateInTheMinuteBeforeTheStep() =
        runTest {
            val verdicts = onWristVerdicts(listOf(30_000L to hr(30_000, 72, 1)), BATTERY_ON_WRIST)
            assertTrue(verdicts.getValue(60_000L).onWrist)
            assertTrue(verdicts.getValue(90_000L).onWrist) // the heart rate at t - 60 s is included
            assertFalse(verdicts.getValue(120_000L).onWrist)
        }

    @Test
    fun onWristExcludesAHeartRateExactlyAtTheStep() =
        runTest {
            val verdicts = onWristVerdicts(listOf(90_000L to hr(90_000, 72, 1)), BATTERY_ON_WRIST)
            assertFalse(verdicts.getValue(90_000L).onWrist)
            assertTrue(verdicts.getValue(120_000L).onWrist)
        }

    @Test
    fun onWristIsFalseWhileCharging() =
        runTest {
            val verdicts = onWristVerdicts(listOf(30_000L to hr(30_000, 72, 1)), BatteryState(80, charging = true))
            assertTrue(verdicts.isNotEmpty())
            assertTrue(verdicts.values.none { it.onWrist })
        }

    @Test
    fun onWristTreatsAnUnknownBatteryAsNotCharging() =
        runTest {
            val verdicts = onWristVerdicts(listOf(30_000L to hr(30_000, 72, 1)), battery = null)
            assertTrue(verdicts.getValue(60_000L).onWrist)
        }

    @Test
    fun onWristIgnoresHeartRatesWithoutAValidBpmOrStatus() =
        runTest {
            val withoutBpm = onWristVerdicts(listOf(30_000L to hr(30_000, bpm = null, status = 1)), BATTERY_ON_WRIST)
            val zeroBpm = onWristVerdicts(listOf(30_000L to hr(30_000, bpm = 0, status = 1)), BATTERY_ON_WRIST)
            val badStatus = onWristVerdicts(listOf(30_000L to hr(30_000, bpm = 72, status = 0)), BATTERY_ON_WRIST)
            listOf(withoutBpm, zeroBpm, badStatus).forEach { verdicts ->
                assertTrue(verdicts.isNotEmpty())
                assertTrue(verdicts.values.none { it.onWrist })
            }
        }

    @Test
    fun theProbabilityDoesNotDependOnOnWrist() =
        runTest {
            val heartRate = listOf(30_000L to hr(30_000, 72, 1))
            val onWrist = onWristVerdicts(heartRate, BATTERY_ON_WRIST)
            val charging = onWristVerdicts(heartRate, BatteryState(80, charging = true))
            assertTrue(onWrist.getValue(60_000L).onWrist)
            assertFalse(charging.getValue(60_000L).onWrist)
            assertEquals(onWrist.keys, charging.keys)
            onWrist.forEach { (t, verdict) ->
                assertEquals(t.toString(), verdict.p, charging.getValue(t).p)
                assertEquals(t.toString(), verdict.fired, charging.getValue(t).fired)
            }
        }

    @Test
    fun theLoopStopsAfterThreeMinutesWithoutReadingsAndRestartsOnTheNextOne() =
        runTest {
            val rig = Rig(folder.newFolder())
            rig.play(accel(0, 60_000), untilMs = 239_000)
            assertTrue(rig.runner.isRunning)

            rig.advanceTo(240_000)
            assertFalse(rig.runner.isRunning)
            val storedAtStop = rig.queue.stored.size
            val lastBeforeStop = rig.queue.stored.maxOf { it.t }

            rig.advanceTo(840_000)
            assertEquals(storedAtStop, rig.queue.stored.size)

            rig.play(accel(900_000, 900_040), untilMs = 960_000)
            assertTrue(rig.runner.isRunning)
            val afterRestart = rig.queue.stored.drop(storedAtStop)
            assertTrue(afterRestart.isNotEmpty())
            assertTrue(afterRestart.all { it.t > lastBeforeStop })
        }

    @Test
    fun aReadingStampedMoreThanAMinuteAheadIsDropped() =
        runTest {
            val rig = Rig(folder.newFolder())
            rig.play(listOf(0L to accelAt(61_000)), untilMs = 240_000)
            assertFalse(rig.runner.isRunning)
            assertTrue(rig.queue.stored.isEmpty())
        }

    @Test
    fun aReadingStampedLessThanAMinuteAheadIsKept() =
        runTest {
            val rig = Rig(folder.newFolder())
            rig.play(listOf(0L to accelAt(59_000)), untilMs = 60_000)
            assertTrue(rig.runner.isRunning)
            // The reading's arrival minute makes the step worn, so the step is computed although its window is empty.
            assertEquals(listOf(30_000L), rig.queue.stored.map { it.t - TEST_EPOCH_MS })
        }

    @Test
    fun aFailedAddIsCountedAndTheNextStepIsStillStored() =
        runTest {
            val rig = Rig(folder.newFolder())
            rig.queue.failAdds = 1
            rig.play(accel(0, 150_000), untilMs = 150_000)
            assertTrue(rig.runner.isRunning)
            assertTrue(rig.log.messages.contains("arousal step failed: failed=1"))
            assertTrue(rig.log.messages.any { it.startsWith("arousal steps") && it.contains(" failed=1 ") })
            assertEquals(
                listOf(TEST_EPOCH_MS + 60_000L),
                rig.queue.stored
                    .take(1)
                    .map { it.t },
            )
        }

    @Test
    fun theModelLoadsOnceAcrossAnIdleStopAndARestart() =
        runTest {
            val rig = Rig(folder.newFolder())
            rig.play(accel(0, 60_000), untilMs = 240_000)
            assertFalse(rig.runner.isRunning)
            rig.play(accel(900_000, 900_040), untilMs = 960_000)
            assertTrue(rig.runner.isRunning)
            assertEquals(1, rig.model.reads)
        }

    @Test
    fun anInvalidModelGivesNoVerdictsAndNeverRetries() =
        runTest {
            val rig = Rig(folder.newFolder(), model = CountingModelSource { "{}" })
            rig.play(accel(0, 60_000), untilMs = 120_000)
            assertFalse(rig.runner.isRunning)
            assertTrue(rig.queue.stored.isEmpty())
            assertTrue(rig.log.messages.contains("arousal model not loaded: ModelSpecException"))

            rig.play(accel(300_000, 300_040), untilMs = 360_000)
            assertFalse(rig.runner.isRunning)
            assertTrue(rig.queue.stored.isEmpty())
            assertEquals(1, rig.model.reads)
        }

    @Test
    fun thePersonBaselineSurvivesARunnerRestart() =
        runTest {
            val dir = folder.newFolder()
            val columns = personColumns()
            val first = Rig(dir)
            first.play(accel(0, 400_000), untilMs = 580_000)
            assertTrue(first.queue.stored.size >= MIN_COMPUTED_STEPS)

            val before = storedRows(dir, columns)
            val anchor = FilePdevStore(dir, columns).anchorMs()
            assertTrue(before.size >= MIN_COMPUTED_STEPS)
            assertNotNull(anchor)

            val second = Rig(dir)
            second.play(accel(600_000, 700_000), untilMs = 800_000)
            val after = storedRows(dir, columns)
            assertTrue(after.size > before.size)
            assertEquals(before, after.take(before.size))
            assertEquals(anchor, FilePdevStore(dir, columns).anchorMs())
        }

    @Test
    fun eraseForgetsTheVerdictsTheBaselineAndTheBuffer() =
        runTest {
            val dir = folder.newFolder()
            val columns = personColumns()
            val rig = Rig(dir)
            rig.play(accel(0, 400_000), untilMs = 420_000)
            assertFalse(rig.queue.stored.isEmpty())
            assertNotNull(FilePdevStore(dir, columns).anchorMs())

            rig.runner.erase()
            assertTrue(rig.queue.stored.isEmpty())
            assertEquals(1, rig.queue.clearCalls)
            assertNull(FilePdevStore(dir, columns).anchorMs())
            assertEquals(0, FilePdevStore(dir, columns).rowCount)

            // Still running with no new readings: the steps are skipped, so nothing is stored and no anchor is set.
            rig.advanceTo(480_000)
            assertTrue(rig.queue.stored.isEmpty())
            assertNull(FilePdevStore(dir, columns).anchorMs())

            rig.play(accel(480_000, 540_000), untilMs = 600_000)
            assertFalse(rig.queue.stored.isEmpty())
            assertNotNull(FilePdevStore(dir, columns).anchorMs())
        }

    @Test
    fun everyLogLineCarriesCountsAndTimingsOnly() =
        runTest {
            val rig = Rig(folder.newFolder())
            rig.queue.failAdds = 1
            val heartRate = listOf(10_000L to hr(10_000, 72, 1))
            rig.play(accel(0, 150_000) + heartRate, untilMs = 200_000)
            val invalid = Rig(folder.newFolder(), model = CountingModelSource { "{}" })
            invalid.play(accel(200_000, 260_000), untilMs = 320_000)

            val messages = rig.log.messages + invalid.log.messages
            assertTrue(messages.isNotEmpty())
            messages.forEach { assertTrue(it, LOG_LINE.matches(it)) }
        }

    private fun onWristVerdicts(
        heartRate: List<Pair<Long, SensorReading>>,
        battery: BatteryState?,
    ): Map<Long, WireVerdict> {
        val rig = Rig(folder.newFolder(), initialBattery = battery)
        rig.play(accel(0, ON_WRIST_UNTIL_MS) + heartRate, untilMs = ON_WRIST_UNTIL_MS)
        return rig.queue.stored.associateBy { it.t - TEST_EPOCH_MS }
    }

    private fun personColumns(): List<String> =
        ModelSpec
            .parse(appFieldModelJson())
            .personBaseline
            ?.columns
            .orEmpty()

    /** The rows a store holds, in time order: each step's time and its values, column by column. */
    private fun storedRows(
        dir: File,
        columns: List<String>,
    ): List<Pair<Long, List<Double>>> {
        val store = FilePdevStore(dir, columns)
        return (0 until store.rowCount).map { row ->
            store.timeAt(row) to columns.indices.map { column -> store.valueAt(column, row) }
        }
    }

    private companion object {
        const val MIN_COMPUTED_STEPS = 6
        const val ON_WRIST_UNTIL_MS = 150_000L
        val LOG_LINE = Regex("^[a-zA-Z =_0-9:]+$")
        val BATTERY_ON_WRIST = BatteryState(80, charging = false)
    }
}

/**
 * One runner on its own virtual timeline (each rig has its own scheduler, so two rigs in one test both start at 0).
 * Virtual time 0 is [TEST_EPOCH_MS].
 */
@OptIn(ExperimentalCoroutinesApi::class)
private class Rig(
    val dir: File,
    val model: CountingModelSource = CountingModelSource(),
    initialBattery: BatteryState? = BatteryState(80, charging = false),
) {
    private val scheduler = TestCoroutineScheduler()
    private val dispatcher = StandardTestDispatcher(scheduler)
    val queue = FakeVerdictQueue()
    val battery = FakeBatteryLevelSource(initialBattery)
    val log = RecordingArousalLog()
    val runner =
        ArousalRunner(
            clock = TestArousalClock(scheduler),
            dispatcher = dispatcher,
            scope = CoroutineScope(dispatcher + SupervisorJob()),
            model = model,
            directory = ArousalDirectory(dir),
            battery = battery,
            verdicts = queue,
            log = log,
        )

    /** Moves virtual time to [atMs] and runs what is due then. Never backwards. */
    fun advanceTo(atMs: Long) {
        val delta = atMs - scheduler.currentTime
        if (delta > 0) scheduler.advanceTimeBy(delta)
        scheduler.runCurrent()
    }

    /** Delivers [events] (each at its arrival time, in time order), then runs the clock up to [untilMs]. */
    fun play(
        events: List<Pair<Long, SensorReading>>,
        untilMs: Long,
    ) {
        events.sortedBy { it.first }.forEach { (atMs, reading) ->
            advanceTo(atMs)
            runner.onReading(reading)
        }
        advanceTo(untilMs)
    }
}

/** Accelerometer samples at 25 Hz from [fromMs] to [untilMs], each arriving when it is stamped. */
private fun accel(
    fromMs: Long,
    untilMs: Long,
): List<Pair<Long, SensorReading>> = (fromMs until untilMs step ACCEL_PERIOD_MS).map { atMs -> atMs to accelAt(atMs) }

private fun accelAt(atMs: Long): AccelReading =
    AccelReading(
        instant(atMs),
        sin(atMs / SWAY_MS).toFloat(),
        (GRAVITY + SWAY * sin(atMs / TILT_MS)).toFloat(),
        (TILT_OFFSET + TILT * sin(atMs / TILT_MS)).toFloat(),
    )

/** A heart-rate data point stamped [atMs] with one inter-beat interval (or none) and the given bpm and status. */
private fun hr(
    atMs: Long,
    bpm: Int?,
    status: Int?,
    ibi: List<Int> = listOf(IBI_MS),
): HrReading = HrReading(instant(atMs), ibi, ibi.map { QUALITY_OK }, bpm, status)

private fun instant(atMs: Long): Instant = Instant.ofEpochMilli(TEST_EPOCH_MS + atMs)

private const val ACCEL_PERIOD_MS: Long = 40L
private const val SWAY_MS: Double = 700.0
private const val TILT_MS: Double = 300.0
private const val GRAVITY: Double = 9.6
private const val SWAY: Double = 0.3
private const val TILT_OFFSET: Double = 0.2
private const val TILT: Double = 0.1
private const val IBI_MS: Int = 800
private const val QUALITY_OK: Int = 0
