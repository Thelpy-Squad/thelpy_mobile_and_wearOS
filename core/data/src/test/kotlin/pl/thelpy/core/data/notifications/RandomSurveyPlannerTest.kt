package pl.thelpy.core.data.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.model.MomentPromptSettings
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

/** [RandomSurveyPlanner]: counts, waking hours, quiet hours, gaps and determinism. Pure, no Android. */
class RandomSurveyPlannerTest {
    private val install = LocalDate.of(2026, 3, 2)
    private val defaultQuiet = quiet(start = LocalTime.of(22, 0), end = LocalTime.of(7, 0))
    private val noQuiet = quiet(start = LocalTime.MIDNIGHT, end = LocalTime.MIDNIGHT)

    private fun quiet(
        start: LocalTime,
        end: LocalTime,
    ) = MomentPromptSettings(dailyPromptLimit = 3, onlyRecord = false, quietHoursStart = start, quietHoursEnd = end)

    private fun plan(
        date: LocalDate,
        quiet: MomentPromptSettings = defaultQuiet,
    ) = RandomSurveyPlanner.plan(date, install, quiet, RandomSurveyPlanner.SEED)

    private fun times(plan: List<PlannedSurvey>): List<LocalTime> = plan.map { it.at.atZone(WARSAW_ZONE).toLocalTime() }

    @Test
    fun sixADayForTheFirstFourteenDays_thenThree() {
        assertEquals(6, plan(install).size)
        assertEquals(6, plan(install.plusDays(13)).size)
        assertEquals(3, plan(install.plusDays(14)).size)
    }

    @Test
    fun beforeTheInstallDate_nothing() {
        assertTrue(plan(install.minusDays(1)).isEmpty())
    }

    @Test
    fun sameInputs_sameDay() {
        assertEquals(plan(install.plusDays(5)), plan(install.plusDays(5)))
    }

    @Test
    fun idsAreDateAndIndex_inTimeOrder() {
        val day = plan(install.plusDays(20))
        assertEquals((0 until 3).map { "random-2026-03-22-$it" }, day.map { it.id })
        assertEquals(day.sortedBy { it.at }, day)
    }

    @Test
    fun insideWakingHours_outsideQuietHours_andAtLeast45MinutesApart() {
        val wakingStart = LocalTime.of(8, 0)
        val wakingEnd = LocalTime.of(21, 0)
        for (offset in 0L..60L) {
            val times = times(plan(install.plusDays(offset)))
            times.forEach { assertTrue(it >= wakingStart && it < wakingEnd) }
            times.zipWithNext().forEach { (a, b) -> assertTrue(Duration.between(a, b) >= Duration.ofMinutes(45)) }
            assertTrue(times.none { defaultQuiet.isQuiet(it) })
        }
    }

    /** Quiet hours only remove prompts now: the count can drop below the day's plan, never rise above it. */
    @Test
    fun quietHoursThatWrapMidnight_leaveOnlyTheMiddleOfTheDay() {
        val wrapping = quiet(start = LocalTime.of(20, 0), end = LocalTime.of(9, 0))
        for (offset in 0L..20L) {
            val times = times(plan(install.plusDays(offset), wrapping))
            assertTrue(times.all { it >= LocalTime.of(9, 0) && it < LocalTime.of(20, 0) })
            assertTrue(times.size <= if (offset < 14) 6 else 3)
        }
    }

    @Test
    fun quietHoursCoveringMostOfTheDay_leaveAtMostOnePrompt() {
        val mostly = quiet(start = LocalTime.of(8, 0), end = LocalTime.of(20, 50))
        val day = times(plan(install.plusDays(20), mostly))
        // Only 20:50–21:00 is left: one prompt fits there, two cannot be 45 minutes apart.
        assertTrue(day.size <= 1)
        assertTrue(day.all { it >= LocalTime.of(20, 50) && it < LocalTime.of(21, 0) })
    }

    @Test
    fun changingQuietHours_keepsTheIdsAndTimesOfTheRemainingPrompts() {
        val midday = quiet(start = LocalTime.of(12, 0), end = LocalTime.of(15, 0))
        var removed = 0
        for (offset in 0L..20L) {
            val full = plan(install.plusDays(offset), noQuiet)
            val rest = plan(install.plusDays(offset), midday)
            assertTrue(rest.all { it in full })
            assertTrue(times(rest).none { it >= LocalTime.of(12, 0) && it < LocalTime.of(15, 0) })
            removed += full.size - rest.size
        }
        // The check is not vacuous: the midday quiet hours do remove some prompts over these days.
        assertTrue(removed > 0)
    }

    @Test
    fun quietHoursAcrossMidnight_removeThePromptsBefore9_andKeepTheRest() {
        val night = quiet(start = LocalTime.of(22, 0), end = LocalTime.of(9, 0))
        for (offset in 0L..20L) {
            val full = plan(install.plusDays(offset), noQuiet)
            val expected = full.filter { it.at.atZone(WARSAW_ZONE).toLocalTime() >= LocalTime.of(9, 0) }
            assertEquals(expected, plan(install.plusDays(offset), night))
        }
    }

    @Test
    fun quietHoursCoveringTheWholeWakingWindow_nothing() {
        assertTrue(plan(install, quiet(start = LocalTime.of(6, 0), end = LocalTime.of(22, 0))).isEmpty())
    }
}
