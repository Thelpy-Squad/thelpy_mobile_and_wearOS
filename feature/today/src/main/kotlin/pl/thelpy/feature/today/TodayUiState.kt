package pl.thelpy.feature.today

import java.time.LocalDate
import java.time.LocalTime

/** State of P10 Dziś. */
internal sealed interface TodayUiState {
    /** The therapist's config has not been read yet. */
    data object Loading : TodayUiState

    /** No cached config and the refresh failed (offline before the first sync). */
    data object Error : TodayUiState

    /**
     * Dziś from the config: [cards] for the enabled widgets only (fixed SPEC order: rating, moments, tasks, notes).
     * When [therapyEnded] the screen shows the P32 banner, the cards have no actions and [canMarkMoment] is `false`.
     * [week] (Monday to Sunday of this week, with the rating widget only) is the strip of the calendar card under the
     * rating card (D-097); it opens the read-only calendar, also after the therapy ended.
     */
    data class Content(
        val greeting: TodayGreeting,
        val session: TodaySession?,
        val therapyEnded: Boolean,
        val learning: Boolean,
        val cards: List<TodayCard>,
        val canMarkMoment: Boolean,
        val week: List<TodayWeekDay> = emptyList(),
    ) : TodayUiState
}

/** "Dzień dobry" (05:00–17:59) or "Dobry wieczór" (otherwise), Europe/Warsaw. */
internal enum class TodayGreeting { Day, Evening }

/** The session shown on the card: today's session on session day, otherwise the next one. */
internal data class TodaySession(
    val date: LocalDate,
    val time: LocalTime,
    /** Calendar days from today (0 = today). */
    val daysUntil: Long,
    /** Session day: the therapist sees the session view today. */
    val viewToday: Boolean,
    val therapistName: String,
)

/** A day of the calendar card's week strip: the rating face (`null` = none) and whether a session is on it. */
internal data class TodayWeekDay(
    val date: LocalDate,
    val face: Int?,
    val session: Boolean,
)

/** One widget card of Dziś with its live data. */
internal sealed interface TodayCard {
    /** [face] of today's rating (1–5), `null` before rating. */
    data class Rating(
        val face: Int?,
    ) : TodayCard

    data class Moments(
        val toDescribe: Int,
        val learning: Boolean,
    ) : TodayCard

    /** Today's homework: [done] of [total] due today. */
    data class Tasks(
        val done: Int,
        val total: Int,
    ) : TodayCard

    /** The beginning of the first non-empty section of the active note, `null` when nothing is written. */
    data class Notes(
        val snippet: String?,
    ) : TodayCard
}

/** User actions on P10; navigation events are handled by the route, the rest by [TodayViewModel]. */
internal sealed interface TodayEvent {
    data object OpenHelp : TodayEvent

    data object OpenProfile : TodayEvent

    data object OpenRating : TodayEvent

    data object OpenMoments : TodayEvent

    data object OpenTherapy : TodayEvent

    data object OpenNotes : TodayEvent

    data object OpenCalendar : TodayEvent

    data object MarkMoment : TodayEvent

    data object Retry : TodayEvent
}

/** One-off effects of [TodayViewModel]. */
internal sealed interface TodayEffect {
    /** P20: snackbar "Zapisano moment z {HH:mm}" with "Opisz". */
    data class MomentMarked(
        val momentId: String,
        val time: LocalTime,
    ) : TodayEffect

    data object MarkMomentFailed : TodayEffect
}
