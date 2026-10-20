package pl.thelpy.core.common

import pl.thelpy.core.model.Session
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

/**
 * Session-day and cycle rules (SPEC §1 glossary, PLAN T-021/T-052).
 *
 * - A **session day** is the calendar day in Europe/Warsaw on which a session starts.
 * - A session counts as *past* from its start instant on: at 17:00 sharp the session at 17:00 is no longer
 *   the next one, and the note cycle is archived.
 * - A **cycle** runs from the start of the previous session (inclusive) to the start of the next one (exclusive).
 *
 * All comparisons use [Instant]s and dates are derived with the Europe/Warsaw rules, so DST changes (last Sunday of
 * March and October) shift nothing. The session list does not need to be sorted.
 */
public class SessionCalendar(
    private val clock: Clock,
) {
    public fun today(): LocalDate = clock.today()

    /** The earliest session starting strictly after [at]. */
    public fun nextSession(
        sessions: List<Session>,
        at: Instant = clock.instant(),
    ): Session? = sessions.filter { it.startsAt.isAfter(at) }.minByOrNull { it.startsAt }

    /** The latest session that started at or before [at]. */
    public fun previousSession(
        sessions: List<Session>,
        at: Instant = clock.instant(),
    ): Session? = sessions.filter { !it.startsAt.isAfter(at) }.maxByOrNull { it.startsAt }

    /** The first session starting on [date] (Europe/Warsaw), whether it already started or not. */
    public fun sessionOn(
        sessions: List<Session>,
        date: LocalDate = today(),
    ): Session? = sessions.filter { it.startsAt.warsawDate() == date }.minByOrNull { it.startsAt }

    public fun isSessionDay(
        sessions: List<Session>,
        date: LocalDate = today(),
    ): Boolean = sessionOn(sessions, date) != null

    /** The cycle that contains [at]. */
    public fun cycleAt(
        sessions: List<Session>,
        at: Instant = clock.instant(),
    ): Cycle = Cycle(previousSession = previousSession(sessions, at), nextSession = nextSession(sessions, at))
}

/**
 * The period between two sessions. [start] is `null` before the first known session, [end] is `null` when no
 * further session is scheduled.
 */
public data class Cycle(
    val previousSession: Session?,
    val nextSession: Session?,
) {
    public val start: Instant? get() = previousSession?.startsAt
    public val end: Instant? get() = nextSession?.startsAt

    /** `start <= instant < end`, open-ended where a bound is `null`. */
    public operator fun contains(instant: Instant): Boolean {
        val afterStart = start?.let { !instant.isBefore(it) } ?: true
        val beforeEnd = end?.let { instant.isBefore(it) } ?: true
        return afterStart && beforeEnd
    }
}
