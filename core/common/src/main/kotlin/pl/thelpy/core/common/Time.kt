package pl.thelpy.core.common

import pl.thelpy.core.model.PartOfDay
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/*
 * Clock helpers. Business logic always uses Europe/Warsaw, whatever the zone of the injected Clock or the device
 * (CLAUDE.md "Time"), so a patient travelling abroad keeps the same session days and parts of the day.
 */

/** Business zone of the app. */
public val WARSAW_ZONE: ZoneId = ZoneId.of("Europe/Warsaw")

/** Today's calendar date in Europe/Warsaw. */
public fun Clock.today(): LocalDate = LocalDate.ofInstant(instant(), WARSAW_ZONE)

/** Now as a wall-clock time in Europe/Warsaw. */
public fun Clock.nowInWarsaw(): ZonedDateTime = instant().atZone(WARSAW_ZONE)

/** Calendar date of this instant in Europe/Warsaw. */
public fun Instant.warsawDate(): LocalDate = LocalDate.ofInstant(this, WARSAW_ZONE)

/** Part of the day of this instant in Europe/Warsaw (moment buckets). */
public fun Instant.partOfDay(): PartOfDay = PartOfDay.of(atZone(WARSAW_ZONE).toLocalTime())

/** Monday of the ISO week containing [date] (used as `{weekStart}` of `PUT /patient/moment-stats`). */
public fun weekStart(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
