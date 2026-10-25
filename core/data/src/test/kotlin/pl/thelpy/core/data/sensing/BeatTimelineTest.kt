package pl.thelpy.core.data.sensing

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.thelpy.core.model.IbiSample
import java.time.Instant

/** D-092: beats of one watch data point share its time; each one gets its own end time back. */
class BeatTimelineTest {
    private val t = Instant.parse("2026-10-25T14:20:16.410Z")

    @Test
    fun aRunOfEqualTimestampsEndsAtThatTime_eachBeatAtItsOwnEnd() {
        val run = listOf(IbiSample(t, 800, 0), IbiSample(t, 900, -1), IbiSample(t, 700, 0))

        val rebuilt = BeatTimeline.rebuild(run)

        assertEquals(listOf(t.minusMillis(1_600), t.minusMillis(700), t), rebuilt.map { it.ts })
        // Order, intervals and statuses are kept.
        assertEquals(run.map { it.ms to it.status }, rebuilt.map { it.ms to it.status })
    }

    @Test
    fun separateRunsAndSingleBeatsAreRebuiltIndependently() {
        val next = t.plusMillis(1_700)
        val single = next.plusMillis(900)
        val ibi =
            listOf(IbiSample(t, 800, 0), IbiSample(t, 900, 0)) +
                listOf(IbiSample(next, 850, 0), IbiSample(next, 850, 0)) +
                IbiSample(single, 900, 0)

        val rebuilt = BeatTimeline.rebuild(ibi)

        assertEquals(
            listOf(t.minusMillis(900), t, next.minusMillis(850), next, single),
            rebuilt.map { it.ts },
        )
    }

    @Test
    fun artefactIntervalsShiftEarlierBeatsByAtMostTheCap() {
        val ibi = listOf(IbiSample(t, 800, 0), IbiSample(t, 65_535, -1), IbiSample(t, -5, -1))

        val rebuilt = BeatTimeline.rebuild(ibi)

        assertEquals(
            listOf(t.minusMillis(BeatTimeline.MAX_SHIFT_MS), t, t),
            rebuilt.map { it.ts },
        )
    }

    @Test
    fun emptyStaysEmpty() {
        assertEquals(emptyList<IbiSample>(), BeatTimeline.rebuild(emptyList()))
    }
}
