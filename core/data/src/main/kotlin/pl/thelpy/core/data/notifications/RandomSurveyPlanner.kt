package pl.thelpy.core.data.notifications

import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.model.MomentPromptSettings
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.Random

/** One planned random prompt: its row id (`random-<date>-<index>`) and the instant it is due. */
internal data class PlannedSurvey(
    val id: String,
    val at: Instant,
)

/**
 * Random survey prompts of one day (arousal field test). About [PER_DAY_FIRST] a day for the first [FIRST_DAYS] days
 * after the install date (day 0 = install date), then [PER_DAY_LATER], between [WAKING_START] and [WAKING_END] Warsaw
 * time, outside the quiet hours and at least [MIN_GAP] apart. The times come from a generator seeded by [seed] and the
 * day, so a day's plan is the same every time it is planned. Pure: no clock, no storage.
 *
 * The day's times and ids depend only on the seed and the date. Quiet hours only remove prompts: the rest keep their
 * ids and times, so changing the quiet hours never moves a prompt onto the id of an answered one.
 */
internal object RandomSurveyPlanner {
    val WAKING_START: LocalTime = LocalTime.of(8, 0)
    val WAKING_END: LocalTime = LocalTime.of(21, 0)
    val MIN_GAP: Duration = Duration.ofMinutes(45)
    const val FIRST_DAYS: Long = 14
    const val PER_DAY_FIRST: Int = 6
    const val PER_DAY_LATER: Int = 3

    /** Seed of the reminder plan: a constant, so a day's plan does not move when reminders are planned again. */
    const val SEED: Long = 0x7E57L

    private const val MAX_ATTEMPTS = 2000
    private const val SECONDS_PER_MINUTE = 60L

    /** `0x9E3779B97F4A7C15` (the 64-bit golden-ratio multiplier) as a signed `Long`. */
    private const val GOLDEN_GAMMA: Long = -0x61C8864680B583EBL

    /**
     * Planned prompts of [date], sorted by time. The index in the id is the place in the full day's plan, so an id
     * can be missing when quiet hours removed its prompt. Empty before [installDate].
     */
    fun plan(
        date: LocalDate,
        installDate: LocalDate,
        quiet: MomentPromptSettings,
        seed: Long,
    ): List<PlannedSurvey> {
        if (date.isBefore(installDate)) return emptyList()
        val count = if (date.isBefore(installDate.plusDays(FIRST_DAYS))) PER_DAY_FIRST else PER_DAY_LATER
        val allowed =
            (WAKING_START.toSecondOfDay() / SECONDS_PER_MINUTE until WAKING_END.toSecondOfDay() / SECONDS_PER_MINUTE)
                .map { it.toInt() }
        val random = Random(seed xor (date.toEpochDay() * GOLDEN_GAMMA))
        return pick(count, allowed, random)
            .withIndex()
            .filter { !quiet.isQuiet(minuteOfDay(it.value)) }
            .map { (index, minute) ->
                PlannedSurvey(
                    id = "random-$date-$index",
                    at = date.atTime(minuteOfDay(minute)).atZone(WARSAW_ZONE).toInstant(),
                )
            }
    }

    /**
     * Up to [count] distinct minutes of [allowed], pairwise [MIN_GAP] apart, sorted. Each try draws a whole set at
     * random, up to [MAX_ATTEMPTS] tries; when no set fits, one fewer is tried, down to none.
     */
    private fun pick(
        count: Int,
        allowed: List<Int>,
        random: Random,
    ): List<Int> {
        val gapMinutes = MIN_GAP.toMinutes().toInt()
        for (n in minOf(count, allowed.size) downTo 1) {
            repeat(MAX_ATTEMPTS) {
                val minutes = allowed.shuffled(random).take(n).sorted()
                if (minutes.zipWithNext().all { (a, b) -> b - a >= gapMinutes }) return minutes
            }
        }
        return emptyList()
    }

    private fun minuteOfDay(minute: Int): LocalTime = LocalTime.ofSecondOfDay(minute * SECONDS_PER_MINUTE)
}
