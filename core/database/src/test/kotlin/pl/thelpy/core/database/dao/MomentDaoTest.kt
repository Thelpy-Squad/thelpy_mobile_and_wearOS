package pl.thelpy.core.database.dao

import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.thelpy.core.database.DatabaseTest
import pl.thelpy.core.database.model.MomentBucketEntity
import pl.thelpy.core.database.model.MomentEntity
import pl.thelpy.core.database.model.SyncState
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.PartOfDay
import java.time.LocalDate

class MomentDaoTest : DatabaseTest() {
    private val watchMoment =
        MomentEntity(
            id = "moment-1",
            startedAt = T0,
            source = MomentSource.WATCH,
            status = MomentStatus.TO_DESCRIBE,
            description = null,
            takeToSession = false,
            detectorVersion = "naive-1",
        )
    private val manualMoment =
        MomentEntity(
            id = "moment-2",
            startedAt = t0Plus(7_200),
            source = MomentSource.MANUAL,
            status = MomentStatus.DESCRIBED,
            description = "Rozmowa z szefem",
            takeToSession = true,
            detectorVersion = null,
        )
    private val monday = LocalDate.of(2026, 3, 2)

    @Test
    fun momentsAreSavedWithFeelingsAndFilteredByStatus() =
        runTest {
            val dao = db.momentDao()
            dao.save(watchMoment, emptySet())
            dao.save(manualMoment, setOf(Feelings.UNEASE, Feelings.ANGER))

            val all = dao.observeAll().first()
            assertEquals(listOf("moment-2", "moment-1"), all.map { it.moment.id })
            assertEquals(
                setOf(Feelings.UNEASE, Feelings.ANGER),
                all
                    .first()
                    .feelings
                    .map { it.feeling }
                    .toSet(),
            )
            assertEquals(listOf(watchMoment), dao.observeByStatus(MomentStatus.TO_DESCRIBE).first().map { it.moment })
        }

    @Test
    fun describingAMomentUpdatesObservers() =
        runTest {
            val dao = db.momentDao()
            dao.save(watchMoment, emptySet())

            dao.observe("moment-1").test {
                assertEquals(MomentStatus.TO_DESCRIBE, awaitItem()?.moment?.status)

                val described = watchMoment.copy(status = MomentStatus.DESCRIBED, description = "Korek w drodze")
                dao.save(described, setOf(Feelings.FRUSTRATION))

                val updated = awaitItem()
                assertEquals(described, updated?.moment)
                assertEquals(listOf(Feelings.FRUSTRATION), updated?.feelings?.map { it.feeling })
            }
        }

    @Test
    fun latestStartAndCountsForRateLimiting() =
        runTest {
            val dao = db.momentDao()
            assertNull(dao.latestStartedAt())
            dao.save(watchMoment, emptySet())
            dao.save(manualMoment, emptySet())
            dao.save(watchMoment.copy(id = "moment-3", startedAt = t0Plus(86_400)), emptySet())

            assertEquals(t0Plus(86_400), dao.latestStartedAt())
            assertEquals(1, dao.countBetween(MomentSource.WATCH, T0, t0Plus(86_400)))
            assertEquals(1, dao.countBetween(MomentSource.MANUAL, T0, t0Plus(86_400)))
        }

    @Test
    fun deleteCascadesToFeelings() =
        runTest {
            val dao = db.momentDao()
            dao.save(manualMoment, setOf(Feelings.SHAME))

            assertEquals(1, dao.delete("moment-2"))

            assertNull(dao.observe("moment-2").first())
            dao.save(manualMoment, emptySet())
            assertEquals(emptyList<Any>(), dao.observe("moment-2").first()?.feelings)
        }

    @Test
    fun bucketIncrementsAndOutbox() =
        runTest {
            val dao = db.momentBucketDao()
            dao.increment(monday, PartOfDay.MORNING, MomentSource.WATCH)
            dao.increment(monday, PartOfDay.MORNING, MomentSource.WATCH)
            dao.increment(monday, PartOfDay.EVENING, MomentSource.MANUAL)

            assertEquals(
                listOf(
                    MomentBucketEntity(monday, PartOfDay.EVENING, MomentSource.MANUAL, 1, SyncState.PENDING),
                    MomentBucketEntity(monday, PartOfDay.MORNING, MomentSource.WATCH, 2, SyncState.PENDING),
                ),
                dao.pending(),
            )

            assertEquals(1, dao.markSynced(monday, PartOfDay.MORNING, MomentSource.WATCH, uploadedCount = 2))
            assertEquals(listOf(PartOfDay.EVENING), dao.pending().map { it.partOfDay })

            dao.increment(monday, PartOfDay.MORNING, MomentSource.WATCH)
            assertEquals(3, dao.pending().single { it.partOfDay == PartOfDay.MORNING }.count)
        }

    @Test
    fun staleUploadDoesNotMarkBucketSynced() =
        runTest {
            val dao = db.momentBucketDao()
            dao.increment(monday, PartOfDay.MIDDAY, MomentSource.WATCH)
            val uploaded = dao.pending().single()
            dao.increment(monday, PartOfDay.MIDDAY, MomentSource.WATCH)

            assertEquals(0, dao.markSynced(monday, PartOfDay.MIDDAY, MomentSource.WATCH, uploaded.count))

            assertEquals(2, dao.pending().single().count)
        }

    @Test
    fun bucketsBetweenDates() =
        runTest {
            val dao = db.momentBucketDao()
            dao.increment(monday.minusDays(1), PartOfDay.NIGHT, MomentSource.WATCH)
            dao.increment(monday, PartOfDay.NIGHT, MomentSource.WATCH)
            dao.increment(monday.plusDays(6), PartOfDay.AFTERNOON, MomentSource.MANUAL)

            val week = dao.observeBetween(monday, monday.plusDays(6)).first()

            assertEquals(listOf(monday, monday.plusDays(6)), week.map { it.date })
        }
}
