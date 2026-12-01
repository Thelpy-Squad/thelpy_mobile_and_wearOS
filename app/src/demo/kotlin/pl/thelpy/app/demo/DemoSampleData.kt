package pl.thelpy.app.demo

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.today
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.NotesRepository
import pl.thelpy.core.data.repository.RatingRepository
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.Rating
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/**
 * Demo build only (D-103): local sample data through the repositories, written once per install and only on a phone
 * without ratings or moments of its own. Four weeks of daily
 * ratings with feelings (today stays unrated, so "Oceń dzień" can be shown live), moments of the last days (described,
 * taken to the session, and one to describe) and the week's note. Nothing is sent anywhere.
 */
internal class DemoSampleData
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val ratingRepository: RatingRepository,
        private val momentRepository: MomentRepository,
        private val notesRepository: NotesRepository,
        private val clock: Clock,
    ) : DemoData {
        @Suppress("TooGenericExceptionCaught") // Sample data must never break the demo; a failure retries next start.
        override suspend fun seedOnce() {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (prefs.getBoolean(KEY_SEEDED, false)) return
            try {
                // A phone that already has the patient's own data (e.g. the field test) keeps it untouched.
                val today = clock.today()
                val ownRatings = ratingRepository.observeRatings(today.minusDays(OWN_DATA_LOOKBACK_DAYS), today).first()
                if (ownRatings.isNotEmpty() || momentRepository.moments.first().isNotEmpty()) {
                    prefs.edit().putBoolean(KEY_SEEDED, true).apply()
                    return
                }
                seed(today)
                prefs.edit().putBoolean(KEY_SEEDED, true).apply()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Unit
            }
        }

        private suspend fun seed(today: LocalDate) {
            RATINGS.forEachIndexed { index, (face, feelings) ->
                val date = today.minusDays((RATINGS.size - index).toLong())
                if (face != null) ratingRepository.save(Rating(date, face, feelings))
            }
            MOMENTS.forEach { sample ->
                val startedAt =
                    today
                        .minusDays(sample.daysAgo)
                        .atTime(sample.time)
                        .atZone(WARSAW_ZONE)
                        .toInstant()
                val moment =
                    momentRepository.record(
                        source = sample.source,
                        startedAt = startedAt,
                        detectorVersion = if (sample.source == MomentSource.WATCH) DETECTOR_VERSION else null,
                        id = "demo-${sample.daysAgo}-${sample.time}",
                    )
                val description = sample.description ?: return@forEach
                momentRepository.describe(moment.id, description, sample.feelings, sample.takeToSession)
                if (sample.takeToSession) {
                    notesRepository.addItem(momentId = moment.id, feeling = null, label = description)
                }
            }
            notesRepository.saveSection(WEEK_KEY, WEEK_TITLE, WEEK_TEXT)
            notesRepository.saveSection(TALK_KEY, TALK_TITLE, TALK_TEXT)
        }

        private data class SampleMoment(
            val daysAgo: Long,
            val time: LocalTime,
            val source: MomentSource,
            val description: String? = null,
            val feelings: Set<String> = emptySet(),
            val takeToSession: Boolean = false,
        )

        private companion object {
            const val PREFS = "thelpy_demo"
            const val KEY_SEEDED = "seeded"
            const val DETECTOR_VERSION = "demo-seed"
            const val OWN_DATA_LOOKBACK_DAYS = 365L

            // Section keys and titles of the mock config (SPEC §9.2).
            const val WEEK_KEY = "week"
            const val WEEK_TITLE = "Co się wydarzyło w tym tygodniu"
            const val WEEK_TEXT = "Dużo pracy i mało snu. W sobotę długi spacer z siostrą, po nim było lżej."
            const val TALK_KEY = "talk"
            const val TALK_TITLE = "O czym chcę porozmawiać"
            const val TALK_TEXT = "Jak mówić „nie” w pracy, gdy szef dzwoni po godzinach."

            fun day(
                face: Int?,
                vararg feelings: String,
            ): Pair<Int?, Set<String>> = face to feelings.toSet()

            /** The 28 days before today, oldest first; `null` = no rating that day. */
            val RATINGS: List<Pair<Int?, Set<String>>> =
                listOf(
                    day(3, Feelings.CALM, Feelings.TIREDNESS),
                    day(2, Feelings.UNEASE, Feelings.TIREDNESS),
                    day(null),
                    day(4, Feelings.JOY, Feelings.CLOSENESS),
                    day(4, Feelings.CALM, Feelings.GRATITUDE),
                    day(5, Feelings.JOY, Feelings.ENERGY),
                    day(3, Feelings.CALM),
                    day(2, Feelings.OVERWHELM, Feelings.FRUSTRATION),
                    day(3, Feelings.UNEASE, Feelings.HOPE),
                    day(null),
                    day(4, Feelings.RELIEF, Feelings.CALM),
                    day(4, Feelings.CURIOSITY, Feelings.ENERGY),
                    day(3, Feelings.TIREDNESS),
                    day(5, Feelings.JOY, Feelings.CLOSENESS, Feelings.GRATITUDE),
                    day(2, Feelings.SADNESS, Feelings.LONELINESS),
                    day(3, Feelings.CALM, Feelings.UNEASE),
                    day(4, Feelings.PRIDE, Feelings.CONFIDENCE),
                    day(null),
                    day(3, Feelings.TIREDNESS, Feelings.CALM),
                    day(4, Feelings.RELIEF, Feelings.HOPE),
                    day(4, Feelings.JOY, Feelings.CALM),
                    day(2, Feelings.UNEASE, Feelings.ANGER),
                    day(3, Feelings.FRUSTRATION, Feelings.RELIEF),
                    day(4, Feelings.CALM, Feelings.GRATITUDE),
                    day(5, Feelings.JOY, Feelings.ENERGY, Feelings.CLOSENESS),
                    day(3, Feelings.TIREDNESS, Feelings.CALM),
                    day(4, Feelings.CALM, Feelings.HOPE),
                    day(4, Feelings.RELIEF, Feelings.JOY),
                )

            val MOMENTS: List<SampleMoment> =
                listOf(
                    SampleMoment(
                        daysAgo = 5,
                        time = LocalTime.of(9, 12),
                        source = MomentSource.WATCH,
                        description = "Telefon od szefa przed spotkaniem",
                        feelings = setOf(Feelings.UNEASE, Feelings.ANGER),
                        takeToSession = true,
                    ),
                    SampleMoment(
                        daysAgo = 5,
                        time = LocalTime.of(14, 32),
                        source = MomentSource.MANUAL,
                        description = "Spotkanie z mamą",
                        feelings = setOf(Feelings.CLOSENESS, Feelings.TIREDNESS),
                    ),
                    SampleMoment(
                        daysAgo = 3,
                        time = LocalTime.of(18, 5),
                        source = MomentSource.WATCH,
                        description = "Zatłoczony tramwaj, spóźnienie",
                        feelings = setOf(Feelings.FRUSTRATION, Feelings.OVERWHELM),
                    ),
                    SampleMoment(
                        daysAgo = 2,
                        time = LocalTime.of(11, 40),
                        source = MomentSource.WATCH,
                        description = "Prezentacja na zajęciach",
                        feelings = setOf(Feelings.FEAR, Feelings.PRIDE),
                        takeToSession = true,
                    ),
                    SampleMoment(daysAgo = 1, time = LocalTime.of(8, 47), source = MomentSource.WATCH),
                )
        }
    }

/** Binds [DemoSampleData] in the demo build only. */
@Module
@InstallIn(SingletonComponent::class)
internal interface DemoSampleDataModule {
    @Binds
    fun demoData(impl: DemoSampleData): DemoData
}
