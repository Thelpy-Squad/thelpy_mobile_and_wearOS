package pl.thelpy.wear.arousal.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** The person baseline against a plain re-implementation of pdev._step_baseline (steps mode). */
internal class PersonBaselineTest {
    private val columns = listOf("a", "b", "c")

    @Test
    fun matchesTheReferenceAcrossGapsAndRefreshes() {
        val times = steps()
        val values = randomValues(times.size, seed = 7)
        for (refreshMs in listOf(REFRESH_3_MIN, REFRESH_60_MIN)) {
            val baseline = PersonBaseline(columns, MIN_PRIOR, refreshMs, InMemoryPdevStore())
            val actual = times.indices.map { baseline.deviationsAndRecord(times[it], values[it], record = true) }
            val expected = reference(times, values, MIN_PRIOR, refreshMs)
            for (i in times.indices) assertSameValues(expected[i], actual[i])
        }
    }

    @Test
    fun theFirstSlotIsAllMissing() {
        val times = steps()
        val values = randomValues(times.size, seed = 3)
        val baseline = PersonBaseline(columns, MIN_PRIOR, REFRESH_3_MIN, InMemoryPdevStore())
        val anchor = minuteOf(times.first())
        val firstSlot = times.indices.takeWhile { times[it] - anchor < REFRESH_3_MIN }
        assertTrue(firstSlot.size > 1)
        for (i in firstSlot) {
            assertTrue(baseline.deviationsAndRecord(times[i], values[i], record = true).all { it.isNaN() })
        }
    }

    @Test
    fun anchorIsTheFlooredMinute() {
        val store = InMemoryPdevStore()
        val baseline = PersonBaseline(columns, MIN_PRIOR, REFRESH_3_MIN, store)
        baseline.deviationsAndRecord(START_MS, doubleArrayOf(1.0, 2.0, 3.0), record = true)
        assertEquals(minuteOf(START_MS), store.anchorMs())
        assertEquals(0L, minuteOf(START_MS) % MINUTE_MS)
    }

    @Test
    fun aRepeatedTimeIsNotRecordedTwice() {
        val store = InMemoryPdevStore()
        val baseline = PersonBaseline(columns, MIN_PRIOR, REFRESH_3_MIN, store)
        val values = doubleArrayOf(1.0, 2.0, 3.0)
        baseline.deviationsAndRecord(START_MS, values, record = true)
        baseline.deviationsAndRecord(START_MS, values, record = true)
        baseline.deviationsAndRecord(START_MS - STEP_MS, values, record = true)
        assertEquals(1, store.rowCount)
    }

    @Test
    fun aSmallBackwardStepIsSkippedAsJitter() {
        val store = InMemoryPdevStore()
        val baseline = PersonBaseline(columns, MIN_PRIOR, REFRESH_3_MIN, store)
        val values = doubleArrayOf(1.0, 2.0, 3.0)
        baseline.deviationsAndRecord(START_MS, values, record = true)
        baseline.deviationsAndRecord(START_MS + STEP_MS, values, record = true)
        baseline.deviationsAndRecord(START_MS + STEP_MS - 5 * MINUTE_MS, values, record = true)
        baseline.deviationsAndRecord(START_MS + STEP_MS - PersonBaseline.CLOCK_TOLERANCE_MS, values, record = true)
        assertEquals(2, store.rowCount)
        assertEquals(START_MS + STEP_MS, store.timeAt(1))
        assertEquals(0, baseline.clockResets)
    }

    @Test
    fun aBackwardClockJumpDropsTheRowsAfterItAndCarriesOn() {
        val times = steps()
        val values = randomValues(times.size, seed = 5)
        val jumpAt = times[BEFORE_GAP - 1] - HOUR_MS
        val jumpValues = randomValues(1, seed = 6).single()
        val after = (1..AFTER_JUMP).map { jumpAt + it * STEP_MS }
        val afterValues = randomValues(after.size, seed = 8)
        val prefix = (0 until BEFORE_GAP).filter { times[it] < jumpAt }
        for (refreshMs in listOf(REFRESH_3_MIN, REFRESH_60_MIN)) {
            val store = InMemoryPdevStore()
            val baseline = PersonBaseline(columns, MIN_PRIOR, refreshMs, store)
            (0 until BEFORE_GAP).forEach { baseline.deviationsAndRecord(times[it], values[it], record = true) }
            val actual =
                listOf(baseline.deviationsAndRecord(jumpAt, jumpValues, record = true)) +
                    after.indices.map { baseline.deviationsAndRecord(after[it], afterValues[it], record = true) }

            val reference = PersonBaseline(columns, MIN_PRIOR, refreshMs, InMemoryPdevStore())
            prefix.forEach { reference.deviationsAndRecord(times[it], values[it], record = true) }
            val expected =
                listOf(reference.deviationsAndRecord(jumpAt, jumpValues, record = true)) +
                    after.indices.map { reference.deviationsAndRecord(after[it], afterValues[it], record = true) }

            assertEquals(1, baseline.clockResets)
            assertEquals(prefix.size + 1 + after.size, store.rowCount)
            assertEquals(jumpAt, store.timeAt(prefix.size))
            for (i in expected.indices) assertSameValues(expected[i], actual[i])
        }
    }

    @Test
    fun aClockJumpBeforeEveryRowSetsTheAnchorAnew() {
        val store = InMemoryPdevStore()
        val baseline = PersonBaseline(columns, MIN_PRIOR, REFRESH_3_MIN, store)
        val values = doubleArrayOf(1.0, 2.0, 3.0)
        baseline.deviationsAndRecord(START_MS, values, record = true)
        val back = START_MS - HOUR_MS + 1_234L
        baseline.deviationsAndRecord(back, values, record = true)
        assertEquals(1, baseline.clockResets)
        assertEquals(1, store.rowCount)
        assertEquals(back, store.timeAt(0))
        assertEquals(minuteOf(back), store.anchorMs())
    }

    @Test
    fun deviationsAreStillReturnedForAStepThatIsNotRecorded() {
        val store = InMemoryPdevStore()
        val baseline = PersonBaseline(columns, 1, REFRESH_3_MIN, store)
        baseline.deviationsAndRecord(START_MS, doubleArrayOf(1.0, 2.0, 3.0), record = true)
        val later = START_MS + REFRESH_3_MIN
        baseline.deviationsAndRecord(later, doubleArrayOf(4.0, 5.0, 6.0), record = true)
        val again = baseline.deviationsAndRecord(later, doubleArrayOf(9.0, 9.0, 9.0), record = true)
        assertEquals(2, store.rowCount)
        // the slot of `later` has the single earlier value 1.0 in column a
        assertEquals(9.0 - 1.0, again[0], 0.0)
    }

    @Test
    fun offWristStepsNeverChangeTheMedians() {
        val times = steps()
        val values = randomValues(times.size, seed = 13)
        val reference = PersonBaseline(columns, MIN_PRIOR, REFRESH_3_MIN, InMemoryPdevStore())
        val expected = times.indices.map { reference.deviationsAndRecord(times[it], values[it], record = true) }

        val baseline = PersonBaseline(columns, MIN_PRIOR, REFRESH_3_MIN, InMemoryPdevStore())
        val extreme = DoubleArray(columns.size) { EXTREME_VALUE }
        val actual =
            times.indices.map { i ->
                val deviations = baseline.deviationsAndRecord(times[i], values[i], record = true)
                baseline.deviationsAndRecord(times[i] + OFF_WRIST_OFFSET_MS, extreme, record = false)
                deviations
            }
        for (i in times.indices) assertSameValues(expected[i], actual[i])
    }

    @Test
    fun anOffWristStepIsScoredAgainstTheCurrentMediansAndNotRecorded() {
        val store = InMemoryPdevStore()
        val baseline = PersonBaseline(columns, 1, REFRESH_3_MIN, store)
        baseline.deviationsAndRecord(START_MS, doubleArrayOf(1.0, 2.0, 3.0), record = true)
        val deviations =
            baseline.deviationsAndRecord(START_MS + REFRESH_3_MIN, doubleArrayOf(10.0, 20.0, 30.0), record = false)
        assertArrayEquals(doubleArrayOf(9.0, 18.0, 27.0), deviations, 0.0)
        assertEquals(1, store.rowCount)
    }

    @Test
    fun minPriorCountsOnlyTheOnWristValues() {
        val baseline = PersonBaseline(columns, 3, REFRESH_60_MIN, InMemoryPdevStore())
        baseline.deviationsAndRecord(START_MS, doubleArrayOf(1.0, 1.0, 1.0), record = true)
        baseline.deviationsAndRecord(START_MS + STEP_MS, doubleArrayOf(2.0, 2.0, 2.0), record = true)
        val extreme = DoubleArray(columns.size) { EXTREME_VALUE }
        // Twenty off-wrist steps in the first hour: they count for nothing towards minPrior.
        repeat(OFF_WRIST_STEPS) { i ->
            baseline.deviationsAndRecord(START_MS + (i + 2) * STEP_MS, extreme, record = false)
        }

        // Two on-wrist values are fewer than minPrior, so the next slot has no medians yet.
        val nextHour = START_MS + REFRESH_60_MIN
        val twoOnWrist = baseline.deviationsAndRecord(nextHour, doubleArrayOf(3.0, 3.0, 3.0), record = true)
        assertTrue(twoOnWrist.all { it.isNaN() })

        // The third on-wrist value (3.0) makes the median of 1, 2, 3 (2.0) available to the slot after.
        val afterNextHour = START_MS + 2 * REFRESH_60_MIN
        val threeOnWrist =
            baseline.deviationsAndRecord(afterNextHour, doubleArrayOf(5.0, 5.0, 5.0), record = true)
        assertArrayEquals(doubleArrayOf(3.0, 3.0, 3.0), threeOnWrist, 0.0)
    }

    @Test
    fun theStoreGrowsOnlyOnOnWristSteps() {
        val times = steps()
        val values = randomValues(times.size, seed = 17)
        val store = InMemoryPdevStore()
        val baseline = PersonBaseline(columns, MIN_PRIOR, REFRESH_3_MIN, store)
        var recorded = 0
        times.indices.forEach { i ->
            val onWrist = i % 3 != 1
            baseline.deviationsAndRecord(times[i], values[i], record = onWrist)
            if (onWrist) recorded++
            assertEquals("after step $i", recorded, store.rowCount)
        }
        assertTrue(recorded < times.size)
    }

    @Test
    fun aSlotThatStartsDuringAnOffWristRunUsesTheOnWristRowsBeforeIt() {
        val store = InMemoryPdevStore()
        val baseline = PersonBaseline(columns, MIN_PRIOR, REFRESH_3_MIN, store)
        // Ten on-wrist steps, then an off-wrist run of thirty-one steps. The slot that starts at the 11th step is
        // taken by the off-wrist run; its medians come from the ten on-wrist rows before it (1 to 10, median 5.5).
        for (k in 0 until ON_WRIST_BEFORE_RUN) {
            baseline.deviationsAndRecord(START_MS + k * STEP_MS, DoubleArray(columns.size) { k + 1.0 }, record = true)
        }
        val extreme = DoubleArray(columns.size) { EXTREME_VALUE }
        val offWrist =
            (ON_WRIST_BEFORE_RUN..OFF_WRIST_LAST_STEP).associateWith { k ->
                baseline.deviationsAndRecord(START_MS + k * STEP_MS, extreme, record = false)
            }
        assertArrayEquals(
            DoubleArray(columns.size) { EXTREME_VALUE - MEDIAN_OF_TEN },
            offWrist.getValue(FIRST_SLOT_IN_RUN),
            0.0,
        )

        val back =
            baseline.deviationsAndRecord(
                START_MS + (OFF_WRIST_LAST_STEP + 1) * STEP_MS,
                DoubleArray(columns.size) { 7.0 },
                record = true,
            )
        assertArrayEquals(DoubleArray(columns.size) { 7.0 - MEDIAN_OF_TEN }, back, 0.0)
        assertEquals(ON_WRIST_BEFORE_RUN + 1, store.rowCount)
    }

    @Test
    fun valueCountMustMatchTheColumns() {
        val baseline = PersonBaseline(columns, MIN_PRIOR, REFRESH_3_MIN, InMemoryPdevStore())
        assertThrows(IllegalArgumentException::class.java) {
            baseline.deviationsAndRecord(START_MS, doubleArrayOf(1.0), record = true)
        }
    }

    private fun steps(): List<Long> =
        (0 until BEFORE_GAP).map { START_MS + it * STEP_MS } +
            (0 until AFTER_GAP).map { START_MS + GAP_MS + it * STEP_MS }

    private fun minuteOf(tMs: Long): Long = tMs.floorDiv(MINUTE_MS) * MINUTE_MS

    private fun randomValues(
        count: Int,
        seed: Int,
    ): List<DoubleArray> {
        val random = Random(seed)
        return List(count) {
            DoubleArray(columns.size) {
                if (random.nextDouble() < MISSING_SHARE) Double.NaN else random.nextDouble() * SCALE
            }
        }
    }

    /**
     * `_step_baseline` written out: each step minus the median of the finite values of every earlier step that is
     * before the start of its refresh slot.
     */
    private fun reference(
        times: List<Long>,
        values: List<DoubleArray>,
        minPrior: Int,
        refreshMs: Long,
    ): List<DoubleArray> {
        val anchor = minuteOf(times.first())
        return times.indices.map { i ->
            val boundary = anchor + (times[i] - anchor).floorDiv(refreshMs) * refreshMs
            val prior = times.indices.filter { times[it] < boundary }
            DoubleArray(columns.size) { c ->
                val finite = prior.map { values[it][c] }.filter { it.isFinite() }.sorted()
                val median =
                    when {
                        finite.size < minPrior -> Double.NaN
                        finite.size % 2 == 1 -> finite[finite.size / 2]
                        else -> (finite[finite.size / 2 - 1] + finite[finite.size / 2]) / 2.0
                    }
                values[i][c] - median
            }
        }
    }

    /** Equal values, or both NaN. */
    private fun assertSameValues(
        expected: DoubleArray,
        actual: DoubleArray,
    ) {
        assertEquals(expected.size, actual.size)
        for (c in expected.indices) {
            val e = expected[c]
            val a = actual[c]
            if (e.isNaN()) {
                assertTrue("column $c should be NaN", a.isNaN())
            } else {
                assertEquals("column $c", e, a, 0.0)
            }
        }
    }

    private companion object {
        const val MIN_PRIOR = 5
        const val MINUTE_MS = 60_000L
        const val HOUR_MS = 3_600_000L
        const val STEP_MS = 30_000L
        const val REFRESH_3_MIN = 3 * MINUTE_MS
        const val REFRESH_60_MIN = 60 * MINUTE_MS
        const val GAP_MS = 5 * 3_600_000L
        const val BEFORE_GAP = 400
        const val AFTER_GAP = 300
        const val AFTER_JUMP = 50
        const val START_MS = 1_700_000_000_000L + 17_000L
        const val MISSING_SHARE = 0.1
        const val SCALE = 10.0
        const val EXTREME_VALUE = 1_000_000.0
        const val OFF_WRIST_OFFSET_MS = 10_000L
        const val OFF_WRIST_STEPS = 20
        const val ON_WRIST_BEFORE_RUN = 10
        const val OFF_WRIST_LAST_STEP = 40
        const val FIRST_SLOT_IN_RUN = 11
        const val MEDIAN_OF_TEN = 5.5
    }
}
