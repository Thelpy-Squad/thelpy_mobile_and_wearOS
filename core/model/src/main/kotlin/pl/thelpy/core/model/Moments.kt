package pl.thelpy.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

public enum class MomentSource { WATCH, MANUAL }

public enum class MomentStatus { TO_DESCRIBE, DESCRIBED }

/** A stress moment. Local only — only [MomentBucket] counts leave the phone (SPEC §7.1). */
public data class Moment(
    val id: String,
    val startedAt: Instant,
    val source: MomentSource,
    val status: MomentStatus,
    val description: String?,
    /** Keys from [Feelings]. */
    val feelings: Set<String>,
    val takeToSession: Boolean,
    /** `StressDetector.version` for [MomentSource.WATCH] moments, `null` for manual ones. */
    val detectorVersion: String?,
)

/**
 * Part of the day used for moment counts (SPEC §7.2). Each part starts at [startHour] (inclusive) and ends at
 * [endHour] (exclusive); [NIGHT] wraps around midnight (22:00–06:00).
 */
public enum class PartOfDay(
    public val startHour: Int,
    public val endHour: Int,
) {
    NIGHT(startHour = 22, endHour = 6),
    MORNING(startHour = 6, endHour = 10),
    MIDDAY(startHour = 10, endHour = 14),
    AFTERNOON(startHour = 14, endHour = 18),
    EVENING(startHour = 18, endHour = 22),
    ;

    public companion object {
        /** The part of the day of a wall-clock [time] (the caller converts instants to Europe/Warsaw first). */
        public fun of(time: LocalTime): PartOfDay {
            val hour = time.hour
            return entries.firstOrNull { it != NIGHT && hour >= it.startHour && hour < it.endHour } ?: NIGHT
        }
    }
}

/** The only moment data uploaded: how many moments of a [source] happened on [date] during [partOfDay]. */
public data class MomentBucket(
    val date: LocalDate,
    val partOfDay: PartOfDay,
    val source: MomentSource,
    val count: Int,
)
