package pl.thelpy.app.debug

import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.today
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.NotesRepository
import pl.thelpy.core.data.repository.RatingRepository
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.Rating
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject

/**
 * "Wypełnij przykładowymi danymi" (SPEC §9.2 debug seed) — local data only, through the repositories:
 * - moments: Tuesday 09:12 (watch, described "Telefon od szefa", niepokój + złość, taken to the session),
 *   Tuesday 14:32 (manual, "Spotkanie z mamą"), Wednesday 08:47 (watch, to describe) — the most recent Tuesday and
 *   Wednesday up to today;
 * - ratings for the 6 days before today with faces 3, 2, none, 4, 4, 5 (oldest first; today stays unrated).
 *
 * Idempotent: moment ids are derived from their date and time, ratings are one per day.
 */
internal class DebugSampleData
    @Inject
    constructor(
        private val momentRepository: MomentRepository,
        private val ratingRepository: RatingRepository,
        private val notesRepository: NotesRepository,
        private val clock: Clock,
    ) {
        suspend fun seed() {
            val today = clock.today()
            val tuesday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.TUESDAY))
            val wednesday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.WEDNESDAY))

            val call = moment(MomentSource.WATCH, tuesday, CALL_TIME)
            momentRepository.describe(
                id = call.id,
                description = CALL_DESCRIPTION,
                feelings = setOf(Feelings.UNEASE, Feelings.ANGER),
                takeToSession = true,
            )
            notesRepository.removeItemsForMoment(call.id)
            notesRepository.addItem(momentId = call.id, feeling = null, label = CALL_DESCRIPTION)

            val mother = moment(MomentSource.MANUAL, tuesday, MOTHER_TIME)
            momentRepository.describe(mother.id, MOTHER_DESCRIPTION, feelings = emptySet(), takeToSession = false)

            moment(MomentSource.WATCH, wednesday, UNDESCRIBED_TIME)

            RATING_FACES.forEachIndexed { index, face ->
                val date = today.minusDays((RATING_FACES.size - index).toLong())
                if (face != null) ratingRepository.save(Rating(date, face, feelings = emptySet()))
            }
        }

        private suspend fun moment(
            source: MomentSource,
            date: LocalDate,
            time: LocalTime,
        ): Moment =
            momentRepository.record(
                source = source,
                startedAt = date.atTime(time).atZone(WARSAW_ZONE).toInstant(),
                detectorVersion = if (source == MomentSource.WATCH) DETECTOR_VERSION else null,
                id = "seed-$date-$time",
            )

        companion object {
            const val CALL_DESCRIPTION = "Telefon od szefa"
            const val MOTHER_DESCRIPTION = "Spotkanie z mamą"
            val CALL_TIME: LocalTime = LocalTime.of(9, 12)
            val MOTHER_TIME: LocalTime = LocalTime.of(14, 32)
            val UNDESCRIBED_TIME: LocalTime = LocalTime.of(8, 47)

            /** Marks seeded watch moments (no detector produced them). */
            const val DETECTOR_VERSION = "debug-seed"

            /** Faces of the 6 days before today, oldest first; `null` = no rating that day. */
            val RATING_FACES: List<Int?> = listOf(3, 2, null, 4, 4, 5)
        }
    }
