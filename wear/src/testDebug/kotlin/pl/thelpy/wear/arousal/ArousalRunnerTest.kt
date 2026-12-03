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
import pl.thelpy.wear.arousal.engine.RawBuffer
import pl.thelpy.wear.raw.BatteryState
import pl.thelpy.wear.sensing.AccelReading
import pl.thelpy.wear.sensing.HrReading
import pl.thelpy.wear.sensing.PpgReading
import pl.thelpy.wear.sensing.SensorReading
import java.io.File
import java.time.Instant
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

class ArousalRunnerTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun aVerdictAppearsOnlyOnceItsLagHasPassed() =
        runTest {
            val rig = Rig(folder.newFolder())
            rig.play(accel(0, 60_000), untilMs = FIRST_DUE_MS - 1)
            assertTrue(rig.queue.stored.isEmpty())

            rig.advanceTo(FIRST_DUE_MS)
            assertEquals(listOf(TEST_EPOCH_MS + RawBuffer.WINDOW_MS), rig.queue.stored.map { it.t })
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
            // Inter-beat intervals write raw rows (minutes) but no model input. The reading at 10 s starts the warm-up;
            // the one at 170 s is in the minute that starts at 120 s, so the steps at 180 s and 210 s are worn.
            val readings =
                listOf(
                    10_000L to hr(10_000, bpm = null, status = null),
                    170_000L to hr(170_000, bpm = null, status = null),
                )
            val rig = Rig(folder.newFolder())
            rig.play(readings, untilMs = 240_000)
            assertEquals(listOf(180_000L, 210_000L), rig.queue.stored.map { it.t - TEST_EPOCH_MS })
            assertTrue(rig.queue.stored.all { it.worn })
        }

    @Test
    fun wornMeansAnArrivalMinuteStartsWithinNinetySecondsBeforeTheStep() =
        runTest {
            val rig = Rig(folder.newFolder())
            // A reading at 0 starts the warm-up. The samples of the minute that starts at 120 s make the steps worn
            // for 150 s to 210 s, not for 240 s on (its window still holds samples, so it is computed unworn).
            val starter: List<Pair<Long, SensorReading>> = listOf(0L to accelAt(0L))
            rig.play(starter + accel(120_000, 180_000), untilMs = 270_000)
            val wornByStep = rig.queue.stored.associate { (it.t - TEST_EPOCH_MS) to it.worn }
            assertEquals(
                mapOf(
                    150_000L to true,
                    180_000L to true,
                    210_000L to true,
                    240_000L to false,
                ),
                wornByStep,
            )
        }

    @Test
    fun onWristNeedsAValidHeartRateInTheMinuteBeforeTheStep() =
        runTest {
            val verdicts = onWristVerdicts(listOf(120_000L to hr(120_000, 72, 1)), BATTERY_ON_WRIST)
            assertTrue(verdicts.getValue(150_000L).onWrist)
            assertTrue(verdicts.getValue(180_000L).onWrist) // the heart rate at t - 60 s is included
            assertFalse(verdicts.getValue(210_000L).onWrist)
        }

    @Test
    fun onWristExcludesAHeartRateExactlyAtTheStep() =
        runTest {
            val verdicts = onWristVerdicts(listOf(180_000L to hr(180_000, 72, 1)), BATTERY_ON_WRIST)
            assertFalse(verdicts.getValue(180_000L).onWrist)
            assertTrue(verdicts.getValue(210_000L).onWrist)
        }

    @Test
    fun onWristIsFalseWhileCharging() =
        runTest {
            val verdicts =
                onWristVerdicts(listOf(120_000L to hr(120_000, 72, 1)), BatteryState(80, charging = true))
            assertTrue(verdicts.isNotEmpty())
            assertTrue(verdicts.values.none { it.onWrist })
        }

    @Test
    fun onWristTreatsAnUnknownBatteryAsNotCharging() =
        runTest {
            val verdicts = onWristVerdicts(listOf(120_000L to hr(120_000, 72, 1)), battery = null)
            assertTrue(verdicts.getValue(150_000L).onWrist)
        }

    @Test
    fun onWristIgnoresHeartRatesWithoutAValidBpmOrStatus() =
        runTest {
            val withoutBpm = onWristVerdicts(listOf(120_000L to hr(120_000, bpm = null, status = 1)), BATTERY_ON_WRIST)
            val zeroBpm = onWristVerdicts(listOf(120_000L to hr(120_000, bpm = 0, status = 1)), BATTERY_ON_WRIST)
            val badStatus = onWristVerdicts(listOf(120_000L to hr(120_000, bpm = 72, status = 0)), BATTERY_ON_WRIST)
            listOf(withoutBpm, zeroBpm, badStatus).forEach { verdicts ->
                assertTrue(verdicts.isNotEmpty())
                assertTrue(verdicts.values.none { it.onWrist })
            }
        }

    @Test
    fun aVerdictCarriesTheRoundedHeartRateOfItsWindow() =
        runTest {
            val rig = Rig(folder.newFolder())
            rig.play(ppg(0, PPG_UNTIL_MS), untilMs = PPG_UNTIL_MS + ArousalRunner.LAG_MS)
            val hr =
                rig.queue.stored
                    .single { it.t - TEST_EPOCH_MS == 150_000L }
                    .hrBpm ?: error("no heart rate")
            assertTrue("$hr bpm", abs(hr - KNOWN_BPM) < BPM_TOLERANCE)
            assertEquals(hr, Math.round(hr * 10.0) / 10.0, 0.0)
        }

    @Test
    fun aVerdictWithoutPpgHasNoHeartRate() =
        runTest {
            val verdicts = onWristVerdicts(emptyList<Pair<Long, SensorReading>>(), BATTERY_ON_WRIST)
            assertTrue(verdicts.isNotEmpty())
            assertTrue(verdicts.values.all { it.hrBpm == null })
        }

    @Test
    fun theProbabilityDoesNotDependOnOnWrist() =
        runTest {
            val heartRate = listOf(120_000L to hr(120_000, 72, 1))
            val onWrist = onWristVerdicts(heartRate, BATTERY_ON_WRIST)
            val charging = onWristVerdicts(heartRate, BatteryState(80, charging = true))
            assertTrue(onWrist.getValue(150_000L).onWrist)
            assertFalse(charging.getValue(150_000L).onWrist)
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

            // The restart starts a new warm-up: its first verdict comes 150 s after 900 s, due 30 s later.
            rig.play(accel(900_000, 900_200), untilMs = 1_080_000)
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
            rig.play(listOf(0L to accelAt(59_000)), untilMs = 179_000)
            assertTrue(rig.runner.isRunning)
            // The reading is in the window of the first whole step (150 s), which is computed at 180 s.
            rig.advanceTo(180_000)
            assertEquals(listOf(150_000L), rig.queue.stored.map { it.t - TEST_EPOCH_MS })
        }

    @Test
    fun aFailedAddIsCountedAndTheNextStepIsStillStored() =
        runTest {
            val rig = Rig(folder.newFolder())
            rig.queue.failAdds = 1
            rig.play(accel(0, 150_000), untilMs = 210_000)
            assertTrue(rig.runner.isRunning)
            assertTrue(rig.log.messages.contains("arousal step failed: failed=1"))
            assertTrue(rig.log.messages.any { it.startsWith("arousal steps") && it.contains(" failed=1 ") })
            assertEquals(
                listOf(TEST_EPOCH_MS + 180_000L),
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
    fun aModelSourceThatThrowsKeepsTheRunnerOff() =
        runTest {
            val rig = Rig(folder.newFolder(), model = CountingModelSource { throw RuntimeException("test model") })
            rig.play(accel(0, 60_000), untilMs = 120_000)
            assertFalse(rig.runner.isRunning)
            assertTrue(rig.queue.stored.isEmpty())
            assertTrue(rig.log.messages.contains("arousal model not loaded: RuntimeException"))

            rig.play(accel(300_000, 300_040), untilMs = 360_000)
            assertFalse(rig.runner.isRunning)
            assertEquals(1, rig.model.reads)
        }

    @Test
    fun thePersonBaselineSurvivesARunnerRestart() =
        runTest {
            val dir = folder.newFolder()
            val columns = personColumns()
            val first = Rig(dir)
            first.play(accel(0, 400_000) + heartRateEvery30s(0, 400_000), untilMs = 580_000)
            assertTrue(first.queue.stored.size >= MIN_COMPUTED_STEPS)

            val before = storedRows(dir, columns)
            val anchor = FilePdevStore(dir, columns).anchorMs()
            assertTrue(before.size >= MIN_COMPUTED_STEPS)
            assertNotNull(anchor)

            val second = Rig(dir)
            second.play(accel(600_000, 700_000) + heartRateEvery30s(600_000, 700_000), untilMs = 800_000)
            val after = storedRows(dir, columns)
            assertTrue(after.size > before.size)
            assertEquals(before, after.take(before.size))
            assertEquals(anchor, FilePdevStore(dir, columns).anchorMs())
        }

    @Test
    fun stepsOffTheWristDoNotGrowTheBaselineStoreButOnWristStepsDo() =
        runTest {
            val dir = folder.newFolder()
            val columns = personColumns()
            // Charging, with heart rates: verdicts are queued, but no step is on the wrist, so none is recorded.
            val charging = Rig(dir, initialBattery = BatteryState(80, charging = true))
            charging.play(accel(0, 400_000) + heartRateEvery30s(0, 400_000), untilMs = 420_000)
            assertFalse(charging.queue.stored.isEmpty())
            assertTrue(charging.queue.stored.none { it.onWrist })
            assertEquals(0, FilePdevStore(dir, columns).rowCount)

            // Not charging, but no valid heart rate: still off the wrist.
            val bare = Rig(dir)
            bare.play(accel(420_000, 820_000), untilMs = 840_000)
            assertFalse(bare.queue.stored.isEmpty())
            assertTrue(bare.queue.stored.none { it.onWrist })
            assertEquals(0, FilePdevStore(dir, columns).rowCount)

            // Not charging, with heart rates: the steps are on the wrist and are recorded.
            val worn = Rig(dir)
            worn.play(accel(840_000, 1_240_000) + heartRateEvery30s(840_000, 1_240_000), untilMs = 1_260_000)
            assertTrue(worn.queue.stored.any { it.onWrist })
            assertTrue(FilePdevStore(dir, columns).rowCount > 0)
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

            // Still running with no new readings: the steps are still in the warm-up, so nothing is stored and no
            // anchor is set.
            rig.advanceTo(480_000)
            assertTrue(rig.queue.stored.isEmpty())
            assertNull(FilePdevStore(dir, columns).anchorMs())

            rig.play(accel(480_000, 540_000), untilMs = 600_000)
            assertFalse(rig.queue.stored.isEmpty())
            assertNotNull(FilePdevStore(dir, columns).anchorMs())
        }

    @Test
    fun eraseDeletesEveryBaselineFileAndLeavesTheRest() =
        runTest {
            val dir = folder.newFolder()
            val rig = Rig(dir)
            rig.play(accel(0, 400_000) + heartRateEvery30s(0, 400_000), untilMs = 420_000)
            File(dir, "pdev-values.bin.tmp").writeBytes(ByteArray(1))
            File(dir, "pdev-values.bin.corrupt-1").writeBytes(ByteArray(1))
            File(dir, "verdicts.log").writeText("kept")
            listOf("pdev-meta.txt", "pdev-medians.bin", "pdev-values.bin").forEach {
                assertTrue(it, File(dir, it).exists())
            }

            rig.runner.erase()

            listOf(
                "pdev-meta.txt",
                "pdev-medians.bin",
                "pdev-values.bin",
                "pdev-values.bin.tmp",
                "pdev-values.bin.corrupt-1",
            ).forEach { assertFalse(it, File(dir, it).exists()) }
            assertTrue(File(dir, "verdicts.log").exists())
        }

    @Test
    fun anEraseBeforeAnyLoadDoesNotReadTheModel() =
        runTest {
            val dir = folder.newFolder()
            val rig = Rig(dir)
            rig.runner.erase()
            assertEquals(0, rig.model.reads)
            assertFalse(File(dir, "pdev-meta.txt").exists())
        }

    @Test
    fun anEraseAfterALoadDoesNotReadTheModelAgainAndScoringResumes() =
        runTest {
            val rig = Rig(folder.newFolder())
            rig.play(accel(0, 400_000), untilMs = 420_000)
            assertEquals(1, rig.model.reads)

            rig.runner.erase()
            rig.play(accel(420_000, 620_000), untilMs = 620_000)
            assertEquals(1, rig.model.reads)
            // Not disabled: the warm-up restarts at the erase (420 s), so the first verdict has a whole window after.
            assertFalse(rig.queue.stored.isEmpty())
            assertTrue(rig.queue.stored.minOf { it.t } - RawBuffer.WINDOW_MS >= TEST_EPOCH_MS + 420_000L)
        }

    @Test
    fun aStepWhoseWindowStartsBeforeTheFirstReadingIsNotScored() =
        runTest {
            val dir = folder.newFolder()
            val columns = personColumns()
            val rig = Rig(dir)
            // The first reading is at 10 s, so the first whole window starts at 10 s: the step at 180 s, due at 210 s.
            // The heart rates make the steps on the wrist, so they are recorded.
            rig.play(accel(FIRST_READING_MS, 209_000) + heartRateEvery30s(FIRST_READING_MS, 209_000), untilMs = 209_000)
            assertTrue(rig.queue.stored.isEmpty())
            assertEquals(0, FilePdevStore(dir, columns).rowCount)

            rig.advanceTo(210_000)
            assertEquals(listOf(TEST_EPOCH_MS + 180_000L), rig.queue.stored.map { it.t })
            assertEquals(1, FilePdevStore(dir, columns).rowCount)
        }

    @Test
    fun aClockJumpAheadSkipsTheHourAndScoresAgainAfterAFullWindow() =
        runTest {
            val rig = Rig(folder.newFolder())
            rig.play(accel(0, JUMP_AT_MS), untilMs = JUMP_AT_MS)
            assertTrue(rig.queue.stored.isNotEmpty())

            rig.clock.offsetMs = HOUR_MS
            rig.play(accel(JUMP_AT_MS, 660_000, shiftMs = HOUR_MS), untilMs = 660_000)
            assertTrue(rig.log.messages.contains("arousal clock jump: jumps=1"))
            // No catch-up: nothing for the skipped hour, between the last verdict before the jump and the new clock.
            assertTrue(rig.queue.stored.none { it.t > TEST_EPOCH_MS + JUMP_AT_MS && it.t < TEST_EPOCH_MS + HOUR_MS })
            val afterJump = rig.queue.stored.filter { it.t >= TEST_EPOCH_MS + HOUR_MS }
            assertTrue(afterJump.isNotEmpty())
            // The warm-up restarted at the re-anchor (JUMP_AT + 30 s), so the first verdict has a whole window after.
            assertTrue(afterJump.minOf { it.t } - RawBuffer.WINDOW_MS >= TEST_EPOCH_MS + HOUR_MS + JUMP_AT_MS + 30_000L)
        }

    @Test
    fun aClockJumpBackIsLoggedAndTheRunnerDoesNotSleepAnHour() =
        runTest {
            val rig = Rig(folder.newFolder())
            rig.play(accel(0, JUMP_AT_MS), untilMs = JUMP_AT_MS)
            assertTrue(rig.queue.stored.isNotEmpty())

            rig.clock.offsetMs = -HOUR_MS
            rig.play(accel(JUMP_AT_MS, 660_000, shiftMs = -HOUR_MS), untilMs = 660_000)
            assertTrue(rig.log.messages.contains("arousal clock jump: jumps=1"))
            // The verdicts resume at the new, earlier times, a whole window after the re-anchor (JUMP_AT + 30 s).
            val resumed = rig.queue.stored.filter { it.t < TEST_EPOCH_MS }
            assertTrue(resumed.isNotEmpty())
            assertTrue(resumed.minOf { it.t } - RawBuffer.WINDOW_MS >= TEST_EPOCH_MS - HOUR_MS + JUMP_AT_MS + 30_000L)
        }

    @Test
    fun aClockMovedBackIsNoticedWithinTheDelayCap() =
        runTest {
            val rig = Rig(folder.newFolder())
            rig.play(accel(0, 100_000), untilMs = 100_000)
            assertTrue(rig.runner.isRunning)

            // The loop sleeps for its next step; the clock goes back an hour meanwhile. The next wake is within
            // STEP_MS + LAG_MS of virtual time, and the jump is seen then.
            rig.clock.offsetMs = -HOUR_MS
            rig.advanceTo(100_000 + ArousalRunner.STEP_MS + ArousalRunner.LAG_MS)
            assertTrue(rig.log.messages.contains("arousal clock jump: jumps=1"))
            assertTrue(rig.runner.isRunning)
        }

    @Test
    fun aFullPendingQueueDropsTheOldestReadingsAndKeepsTheNewest() =
        runTest {
            val rig = Rig(folder.newFolder())
            rig.play(accel(0, 60_000), untilMs = 60_000)

            // Without running the loop: the oldest readings write no rows, the newest are valid heart rates (ts 100 s).
            val oldest = hr(60_000, bpm = null, status = null, ibi = emptyList())
            val newest = hr(100_000, 72, 1)
            repeat(ArousalRunner.MAX_PENDING) { rig.runner.onReading(oldest) }
            repeat(10) { rig.runner.onReading(newest) }

            rig.advanceTo(90_000)
            assertTrue(
                rig.log.messages
                    .last()
                    .endsWith(" dropped=10"),
            )

            // The newest heart rates survived the cap: the step at 150 s (window from 0) sees one in its minute.
            rig.advanceTo(180_000)
            val verdict = rig.queue.stored.single { it.t == TEST_EPOCH_MS + 150_000L }
            assertTrue(verdict.onWrist)
        }

    @Test
    fun aFailureInTheLoopStopsTheRunnerWithoutAnExceptionAndLaterReadingsAreIgnored() =
        runTest {
            val rig = Rig(folder.newFolder())
            rig.play(accel(0, 60_000), untilMs = 60_000)
            assertTrue(rig.runner.isRunning)

            // The loop wakes at 90 s and reads the clock, which throws: the body fails inside the loop.
            rig.clock.broken = true
            rig.advanceTo(90_000)
            assertFalse(rig.runner.isRunning)
            assertEquals(
                listOf("arousal runner stopped: IllegalStateException"),
                rig.log.messages.filter { it.startsWith("arousal runner stopped") },
            )

            // Disabled: the reading is ignored before the clock is read, and no loop starts.
            rig.runner.onReading(accelAt(90_000))
            rig.advanceTo(400_000)
            assertFalse(rig.runner.isRunning)
            assertTrue(rig.queue.stored.isEmpty())
            assertEquals(1, rig.model.reads)
        }

    @Test
    fun anIdleStopSendsWhatIsPending() =
        runTest {
            val rig = Rig(folder.newFolder())
            rig.play(listOf(0L to hr(0, bpm = null, status = null, ibi = emptyList())), untilMs = 179_000)
            assertTrue(rig.runner.isRunning)
            assertEquals(0, rig.queue.sendCalls)

            // No verdict was queued, so the only send is the one the idle stop starts.
            rig.advanceTo(180_000)
            assertFalse(rig.runner.isRunning)
            assertEquals(1, rig.queue.sendCalls)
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
        const val ON_WRIST_UNTIL_MS = 240_000L
        const val FIRST_READING_MS = 10_000L
        const val JUMP_AT_MS = 420_000L
        const val HOUR_MS = 3_600_000L

        /** The first step with a verdict: t = one window (150 s) after the first reading at 0, due 30 s later. */
        val FIRST_DUE_MS = RawBuffer.WINDOW_MS + ArousalRunner.LAG_MS
        val LOG_LINE = Regex("^[a-zA-Z =_0-9:]+$")
        val BATTERY_ON_WRIST = BatteryState(80, charging = false)
        const val PPG_UNTIL_MS = 150_000L
        const val KNOWN_BPM = 72.0
        const val BPM_TOLERANCE = 1.5
    }
}

/**
 * One runner on its own virtual timeline (each rig has its own scheduler, so two rigs in one test both start at 0).
 * Virtual time 0 is [TEST_EPOCH_MS]. The clock reads that plus the virtual time and [TestArousalClock.offsetMs].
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
    val clock = TestArousalClock(scheduler)
    val runner =
        ArousalRunner(
            clock = clock,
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

/**
 * Accelerometer samples at 25 Hz from [fromMs] to [untilMs], each arriving when it is stamped plus [shiftMs]: a
 * reading's time is its arrival time on the clock, so [shiftMs] matches it to a clock that was moved.
 */
private fun accel(
    fromMs: Long,
    untilMs: Long,
    shiftMs: Long = 0L,
): List<Pair<Long, SensorReading>> =
    (fromMs until untilMs step ACCEL_PERIOD_MS).map { atMs -> atMs to accelAt(atMs + shiftMs) }

private fun accelAt(atMs: Long): AccelReading =
    AccelReading(
        instant(atMs),
        sin(atMs / SWAY_MS).toFloat(),
        (GRAVITY + SWAY * sin(atMs / TILT_MS)).toFloat(),
        (TILT_OFFSET + TILT * sin(atMs / TILT_MS)).toFloat(),
    )

/**
 * Green PPG samples at 25 Hz from [fromMs] to [untilMs] (exclusive): a 72 bpm pulse, each arriving when it is stamped.
 */
private fun ppg(
    fromMs: Long,
    untilMs: Long,
): List<Pair<Long, SensorReading>> =
    (fromMs until untilMs step PPG_PERIOD_MS).map { atMs ->
        val green = PPG_BASE + PPG_AMPLITUDE * sin(2 * PI * PULSE_HZ * atMs / 1_000.0)
        atMs to PpgReading(instant(atMs), green.roundToInt(), status = 1)
    }

/** A heart-rate data point stamped [atMs] with one inter-beat interval (or none) and the given bpm and status. */
private fun hr(
    atMs: Long,
    bpm: Int?,
    status: Int?,
    ibi: List<Int> = listOf(IBI_MS),
): HrReading = HrReading(instant(atMs), ibi, ibi.map { QUALITY_OK }, bpm, status)

/** A valid heart-rate reading every 30 s from [fromMs] to [untilMs] (exclusive): the steps between are on the wrist. */
private fun heartRateEvery30s(
    fromMs: Long,
    untilMs: Long,
): List<Pair<Long, SensorReading>> =
    (fromMs until untilMs step HR_PERIOD_MS).map { atMs -> atMs to hr(atMs, bpm = 72, status = 1) }

private fun instant(atMs: Long): Instant = Instant.ofEpochMilli(TEST_EPOCH_MS + atMs)

private const val HR_PERIOD_MS: Long = 30_000L
private const val ACCEL_PERIOD_MS: Long = 40L
private const val PPG_PERIOD_MS: Long = 40L
private const val PULSE_HZ: Double = 1.2
private const val PPG_BASE: Double = 50_000.0
private const val PPG_AMPLITUDE: Double = 1_000.0
private const val SWAY_MS: Double = 700.0
private const val TILT_MS: Double = 300.0
private const val GRAVITY: Double = 9.6
private const val SWAY: Double = 0.3
private const val TILT_OFFSET: Double = 0.2
private const val TILT: Double = 0.1
private const val IBI_MS: Int = 800
private const val QUALITY_OK: Int = 0
