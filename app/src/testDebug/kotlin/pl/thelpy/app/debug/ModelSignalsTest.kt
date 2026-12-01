package pl.thelpy.app.debug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.app.debug.model.modelVerdict
import pl.thelpy.app.debug.model.warsaw
import java.time.LocalDate

/** [modelSignals]: every raw signal of a day, not only the list the debug menu shows (see [modelDayStats]). */
class ModelSignalsTest {
    private val today = LocalDate.of(2026, 3, 5)

    @Test
    fun returnsEveryRawSignalOfTheDayOldestFirst() {
        // Twenty-five isolated fired steps, half an hour apart, from 01:00 to 13:00.
        val verdicts =
            (0 until 25).map {
                modelVerdict(warsaw(2026, 3, 5, 1, 0).plusSeconds(HALF_HOUR_SECONDS * it), fired = true)
            }

        val signals = modelSignals(verdicts, today)

        assertEquals(25, signals.size)
        assertEquals(warsaw(2026, 3, 5, 1, 0), signals.first().t)
        assertEquals(warsaw(2026, 3, 5, 13, 0), signals.last().t)
        assertTrue(signals.zipWithNext().all { (a, b) -> a.t.isBefore(b.t) })
    }

    @Test
    fun theDebugMenuListIsTheLastTwentyOfThem() {
        val verdicts =
            (0 until 25).map {
                modelVerdict(warsaw(2026, 3, 5, 1, 0).plusSeconds(HALF_HOUR_SECONDS * it), fired = true)
            }

        val listed = modelDayStats(verdicts, today).recentSignals

        assertEquals(modelSignals(verdicts, today).takeLast(MAX_RECENT_SIGNALS).reversed(), listed)
    }

    @Test
    fun aSignalOfAnotherDayIsNotReturned() {
        val verdicts = listOf(modelVerdict(warsaw(2026, 3, 4, 23, 0), fired = true))

        assertTrue(modelSignals(verdicts, today).isEmpty())
    }

    private companion object {
        const val HALF_HOUR_SECONDS = 1_800L
    }
}
