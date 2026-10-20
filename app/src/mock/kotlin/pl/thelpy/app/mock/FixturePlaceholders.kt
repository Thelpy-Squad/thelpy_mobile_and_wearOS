package pl.thelpy.app.mock

import pl.thelpy.core.common.nowInWarsaw
import pl.thelpy.core.common.today
import pl.thelpy.core.common.weekStart
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject

/**
 * Resolves the date placeholders of fixtures at request time with the injected [Clock] (Europe/Warsaw,
 * SPEC §9.1):
 *
 * - `{{today}}`, `{{today-1}}` … `{{today-30}}`: dates.
 * - `{{nextSessionAt}}`: next Thursday 17:00 with offset, or today 17:00 if today is Thursday before 17:00.
 * - `{{nextThursday}}`: the date of `{{nextSessionAt}}`. `{{prevSessionAt}}`: one week before it.
 * - `{{weekStart}}`: Monday of the current week.
 * - `{{todaySessionAt}}`, `{{lastWeekSessionAt}}`: today 17:00 and the same time a week earlier
 *   (`session-day` scenario).
 *
 * An unknown placeholder fails loudly, so a typo in a fixture breaks the strict-decode test instead of the app.
 */
internal class FixturePlaceholders
    @Inject
    constructor(
        private val clock: Clock,
    ) {
        fun resolve(text: String): String =
            PLACEHOLDER.replace(text) { match ->
                val (key, minusDays) = match.destructured
                require(minusDays.isEmpty() || key == "today") { "Only {{today-N}} takes an offset: ${match.value}" }
                value(key, minusDays.toLongOrNull() ?: 0L)
            }

        private fun value(
            key: String,
            minusDays: Long,
        ): String =
            when (key) {
                "today" -> {
                    require(minusDays <= MAX_DAYS_BACK) { "{{today-N}} supports N <= $MAX_DAYS_BACK" }
                    clock.today().minusDays(minusDays).toString()
                }

                "nextThursday" -> {
                    nextSessionAt().toLocalDate().toString()
                }

                "nextSessionAt" -> {
                    nextSessionAt().format()
                }

                "prevSessionAt" -> {
                    nextSessionAt().minusWeeks(1).format()
                }

                "weekStart" -> {
                    weekStart(clock.today()).toString()
                }

                "todaySessionAt" -> {
                    todaySessionAt().format()
                }

                "lastWeekSessionAt" -> {
                    todaySessionAt().minusWeeks(1).format()
                }

                else -> {
                    throw IllegalArgumentException("Unknown fixture placeholder {{$key}}")
                }
            }

        private fun todaySessionAt(): ZonedDateTime = clock.nowInWarsaw().with(SESSION_TIME)

        private fun nextSessionAt(): ZonedDateTime {
            val now = clock.nowInWarsaw()
            val today = now.with(SESSION_TIME)
            return if (now.dayOfWeek == DayOfWeek.THURSDAY && now.isBefore(today)) {
                today
            } else {
                today.with(TemporalAdjusters.next(DayOfWeek.THURSDAY))
            }
        }

        // ZonedDateTime arithmetic keeps 17:00 local across DST changes; the offset follows.
        private fun ZonedDateTime.format(): String = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(toOffsetDateTime())

        private companion object {
            // Closing braces must be escaped: Android's ICU regex rejects a bare `}` (the JVM accepts it).
            val PLACEHOLDER = Regex("""\{\{(\w+)(?:-(\d+))?\}\}""")
            val SESSION_TIME: LocalTime = LocalTime.of(17, 0)
            const val MAX_DAYS_BACK = 30L
        }
    }
