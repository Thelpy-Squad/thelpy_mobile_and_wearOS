package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.common.AppError
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.partOfDay
import pl.thelpy.core.common.warsawDate
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.data.json
import pl.thelpy.core.data.problem
import pl.thelpy.core.data.sync.MomentStatsUploader
import pl.thelpy.core.data.sync.SyncRequester
import pl.thelpy.core.data.sync.UploadReport
import pl.thelpy.core.database.model.NoteCycleEntity
import pl.thelpy.core.database.model.NoteItemEntity
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.MomentBucket
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.PartOfDay
import pl.thelpy.core.testing.fakes.FakeSettingsStore
import java.time.Instant
import java.time.LocalDate
import java.util.Random
import java.util.concurrent.atomic.AtomicInteger

class MomentRepositoryTest : DataTest() {
    private val syncRequests = AtomicInteger()
    private val repository by lazy {
        LocalMomentRepository(
            db,
            db.momentDao(),
            db.momentBucketDao(),
            db.noteContentDao(),
            SyncRequester { syncRequests.incrementAndGet() },
            clock,
        )
    }
    private val settings = FakeSettingsStore(AppSettings(consents = Consents(momentCounters = true)))
    private val uploader by lazy { MomentStatsUploader(api(), db.momentBucketDao(), settings, io) }

    /** Tuesday 2026-03-03 09:12 Europe/Warsaw (morning). */
    private val tuesdayMorning = Instant.parse("2026-03-03T08:12:00Z")

    /** Tuesday 2026-03-03 14:32 Europe/Warsaw (afternoon). */
    private val tuesdayAfternoon = Instant.parse("2026-03-03T13:32:00Z")
    private val tuesday = LocalDate.of(2026, 3, 3)

    @Test
    fun recordedMomentIsToDescribeAndCountedInItsBucket() =
        runTest {
            val moment = repository.record(MomentSource.WATCH, tuesdayMorning, detectorVersion = "naive-1")

            assertEquals(MomentStatus.TO_DESCRIBE, moment.status)
            assertEquals(listOf(moment), repository.moments.first())
            assertEquals(listOf(moment), repository.observeMoments(MomentStatus.TO_DESCRIBE).first())
            assertEquals(
                listOf(MomentBucket(tuesday, PartOfDay.MORNING, MomentSource.WATCH, 1)),
                repository.observeBuckets(tuesday, tuesday).first(),
            )
            assertEquals(1, syncRequests.get())
        }

    @Test
    fun recordIsIdempotentById() =
        runTest {
            val first = repository.record(MomentSource.MANUAL, tuesdayMorning, id = "mark-1")
            repository.describe("mark-1", "Telefon od szefa", setOf(Feelings.UNEASE), takeToSession = true)

            val again = repository.record(MomentSource.MANUAL, tuesdayMorning, id = "mark-1")

            assertEquals(first.id, again.id)
            assertEquals("Telefon od szefa", again.description)
            assertEquals(1, repository.moments.first().size)
            assertEquals(
                1,
                repository
                    .observeBuckets(tuesday, tuesday)
                    .first()
                    .single()
                    .count,
            )
            assertEquals(1, syncRequests.get())
        }

    @Test
    fun markNowCreatesAManualMomentAtTheClock() =
        runTest {
            val moment = repository.markNow()

            assertEquals(MomentSource.MANUAL, moment.source)
            assertEquals(clock.instant(), moment.startedAt)
            assertNull(moment.detectorVersion)
        }

    @Test
    fun describeStoresTheDescriptionLocally() =
        runTest {
            val moment = repository.record(MomentSource.WATCH, tuesdayMorning)

            repository.describe(
                moment.id,
                " Telefon od szefa ",
                setOf(Feelings.UNEASE, Feelings.ANGER),
                takeToSession = true,
            )

            val described = checkNotNull(repository.observeMoment(moment.id).first())
            assertEquals(MomentStatus.DESCRIBED, described.status)
            assertEquals("Telefon od szefa", described.description)
            assertEquals(setOf(Feelings.UNEASE, Feelings.ANGER), described.feelings)
            assertTrue(described.takeToSession)
            assertEquals(emptyList<Any>(), repository.observeMoments(MomentStatus.TO_DESCRIBE).first())
        }

    @Test
    fun deleteRemovesTheMomentItsNoteItemsAndDecrementsTheBucket() =
        runTest {
            val kept = repository.record(MomentSource.MANUAL, tuesdayAfternoon)
            val deleted = repository.record(MomentSource.MANUAL, tuesdayAfternoon.plusSeconds(60))
            db.noteCycleDao().insert(NoteCycleEntity("cycle-1", sessionId = null, startedAt = tuesdayMorning))
            db.noteContentDao().insertItem(
                NoteItemEntity("item-1", "cycle-1", deleted.id, null, "Spotkanie", tuesdayAfternoon),
            )

            repository.delete(deleted.id)

            assertEquals(listOf(kept.id), repository.moments.first().map { it.id })
            assertEquals(emptyList<Any>(), db.noteContentDao().items("cycle-1"))
            assertEquals(
                listOf(MomentBucket(tuesday, PartOfDay.AFTERNOON, MomentSource.MANUAL, 1)),
                repository.observeBuckets(tuesday, tuesday).first(),
            )
            assertEquals(3, syncRequests.get())
        }

    @Test
    fun bucketsAreUploadedPerWeekWithoutTimestampsOrDescriptions() =
        runTest {
            respond = { json(204) }
            repository.record(MomentSource.WATCH, tuesdayMorning)
            repository.record(MomentSource.MANUAL, tuesdayAfternoon)
            val moment = repository.record(MomentSource.WATCH, tuesdayMorning.plusSeconds(600))
            repository.describe(moment.id, "Telefon od szefa", setOf(Feelings.UNEASE), takeToSession = false)

            assertEquals(UploadReport(uploaded = 2, dropped = 0), uploader.upload().getOrThrow())

            val request = requests.single()
            assertEquals("PUT", request.method)
            assertEquals("/patient/moment-stats/2026-03-02", request.path)
            val body = Json.parseToJsonElement(request.bodyText).jsonObject
            assertEquals(setOf("buckets"), body.keys)
            val buckets = body.getValue("buckets").jsonArray.map { it.jsonObject }
            assertTrue(buckets.all { it.keys == setOf("date", "partOfDay", "source", "count") })
            assertEquals(
                """[{"date":"2026-03-03","partOfDay":"AFTERNOON","source":"MANUAL","count":1},""" +
                    """{"date":"2026-03-03","partOfDay":"MORNING","source":"WATCH","count":2}]""",
                body.getValue("buckets").toString(),
            )
            assertTrue("Telefon" !in request.bodyText)
            assertEquals(emptyList<Any>(), db.momentBucketDao().pending())
        }

    @Test
    fun bucketsStayOnThePhoneWithoutConsent() =
        runTest {
            settings.update { it.copy(consents = Consents(momentCounters = false)) }
            repository.record(MomentSource.WATCH, tuesdayMorning)

            assertEquals(UploadReport(0, 0), uploader.upload().getOrThrow())

            assertEquals(emptyList<Any>(), requests)
            assertEquals(1, db.momentBucketDao().pending().size)
        }

    @Test
    fun failedUploadKeepsBucketsPending() =
        runTest {
            respond = { problem(500, "INTERNAL_ERROR") }
            repository.record(MomentSource.WATCH, tuesdayMorning)

            assertTrue(uploader.upload().exceptionOrNull() is AppError.Server)

            assertEquals(1, db.momentBucketDao().pending().size)
        }

    @Test
    fun aMomentInADifferentWeekIsSentToItsOwnWeek() =
        runTest {
            respond = { json(204) }
            repository.record(MomentSource.WATCH, tuesdayMorning)
            // Sunday 2026-03-08 23:30 Warsaw: still the week of Monday 2026-03-02, part of day NIGHT.
            repository.record(MomentSource.WATCH, Instant.parse("2026-03-08T22:30:00Z"))
            // Monday 2026-03-09 00:30 Warsaw: next week.
            repository.record(MomentSource.WATCH, Instant.parse("2026-03-08T23:30:00Z"))

            uploader.upload().getOrThrow()

            assertEquals(
                listOf("/patient/moment-stats/2026-03-02", "/patient/moment-stats/2026-03-09"),
                requests.map { it.path },
            )
        }

    @Test
    fun weekBucketsEqualCountsDerivedFromTheMoments_alsoAfterDeletes_andThePayloadHasNoTimestamps() =
        runTest {
            respond = { json(204) }
            val week = LocalDate.of(2026, 3, 2)
            val weekStart = week.atStartOfDay(WARSAW_ZONE).toInstant()
            val random = Random(SEED)
            val recorded =
                (0 until MOMENTS_IN_WEEK).map {
                    val at = weekStart.plusSeconds(random.nextInt(SECONDS_IN_WEEK).toLong())
                    repository.record(if (random.nextBoolean()) MomentSource.WATCH else MomentSource.MANUAL, at)
                }
            recorded.filterIndexed { index, _ -> index % 3 == 0 }.forEach { repository.delete(it.id) }

            val expected =
                repository.moments
                    .first()
                    .groupingBy { Triple(it.startedAt.warsawDate(), it.startedAt.partOfDay(), it.source) }
                    .eachCount()
            val buckets = repository.observeBuckets(week, week.plusDays(6)).first()
            assertEquals(expected, buckets.filter { it.count > 0 }.associate { it.key() to it.count })
            // A bucket emptied by deletes stays with count 0, so the server learns about the change.
            assertTrue(buckets.all { it.count >= 0 })

            uploader.upload().getOrThrow()

            val body = Json.parseToJsonElement(requests.single().bodyText).jsonObject
            val sent = body.getValue("buckets").jsonArray.map { it.jsonObject }
            assertTrue(sent.all { it.keys == setOf("date", "partOfDay", "source", "count") })
            // Dates only (YYYY-MM-DD), never instants or times of day.
            assertTrue(
                sent.all {
                    it
                        .getValue("date")
                        .jsonPrimitive.content.length == ISO_DATE_LENGTH
                },
            )
            // The backend has four parts of day: MIDDAY is sent as AFTERNOON, counts on the same key are summed.
            val expectedOnWire =
                expected.entries
                    .groupBy { (key, _) ->
                        Triple(
                            key.first,
                            if (key.second ==
                                PartOfDay.MIDDAY
                            ) {
                                PartOfDay.AFTERNOON
                            } else {
                                key.second
                            },
                            key.third,
                        )
                    }.mapValues { (_, entries) -> entries.sumOf { it.value } }
            assertEquals(
                expectedOnWire,
                sent
                    .filter { it.getValue("count").jsonPrimitive.int > 0 }
                    .associate {
                        Triple(
                            LocalDate.parse(it.getValue("date").jsonPrimitive.content),
                            PartOfDay.valueOf(it.getValue("partOfDay").jsonPrimitive.content),
                            MomentSource.valueOf(it.getValue("source").jsonPrimitive.content),
                        ) to it.getValue("count").jsonPrimitive.int
                    },
            )
        }

    private fun MomentBucket.key() = Triple(date, partOfDay, source)

    private companion object {
        const val SEED = 27L
        const val MOMENTS_IN_WEEK = 40
        const val SECONDS_IN_WEEK = 7 * 24 * 60 * 60
        const val ISO_DATE_LENGTH = 10
    }
}
