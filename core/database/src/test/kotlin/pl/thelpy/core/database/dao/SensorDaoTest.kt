package pl.thelpy.core.database.dao

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.database.DatabaseTest
import pl.thelpy.core.database.model.BaselineEntity
import pl.thelpy.core.database.model.EdaSampleEntity
import pl.thelpy.core.database.model.IbiSampleEntity
import pl.thelpy.core.database.model.MotionSampleEntity
import pl.thelpy.core.database.model.SensorBatchReceiptEntity
import pl.thelpy.core.database.model.SensorWindowEntity

class SensorDaoTest : DatabaseTest() {
    private val ibi = (0 until 5).map { IbiSampleEntity(t0Plus(it.toLong()), ibiMs = 800 + it, status = 0) }
    private val eda = listOf(EdaSampleEntity(T0, 0.4f), EdaSampleEntity(t0Plus(2), 0.5f))
    private val motion = listOf(MotionSampleEntity(T0, 0.01f))

    @Test
    fun batchIsIngestedOnce() =
        runTest {
            val dao = db.sensorBatchDao()
            val receipt = SensorBatchReceiptEntity("batch-1", T0)

            assertTrue(dao.ingest(receipt, ibi, eda, motion))
            assertTrue(dao.isStored("batch-1"))
            assertFalse(
                dao.ingest(
                    receipt.copy(receivedAt = t0Plus(60)),
                    ibi.map { it.copy(ibiMs = 1) },
                    emptyList(),
                    emptyList(),
                ),
            )

            val samples = db.sensorSampleDao()
            assertEquals(ibi, samples.ibiBetween(T0, t0Plus(60)))
            assertEquals(eda, samples.edaBetween(T0, t0Plus(60)))
            assertEquals(motion, samples.motionBetween(T0, t0Plus(60)))
            assertFalse(dao.isStored("batch-2"))
        }

    @Test
    fun overlappingBatchesKeepTheFirstSample() =
        runTest {
            val dao = db.sensorBatchDao()
            dao.ingest(SensorBatchReceiptEntity("batch-1", T0), ibi.take(3), emptyList(), emptyList())
            dao.ingest(
                SensorBatchReceiptEntity("batch-2", T0),
                ibi.drop(2).map { it.copy(status = 1) },
                emptyList(),
                emptyList(),
            )

            val stored = db.sensorSampleDao().ibiBetween(T0, t0Plus(60))
            assertEquals(5, stored.size)
            assertEquals(listOf(0, 0, 0, 1, 1), stored.map { it.status })
        }

    @Test
    fun rangeQueriesAreHalfOpen() =
        runTest {
            db.sensorBatchDao().ingest(SensorBatchReceiptEntity("batch-1", T0), ibi, eda, motion)

            assertEquals(ibi.subList(1, 3), db.sensorSampleDao().ibiBetween(t0Plus(1), t0Plus(3)))
        }

    @Test
    fun retentionDeletesByTimestamp() =
        runTest {
            val batches = db.sensorBatchDao()
            batches.ingest(SensorBatchReceiptEntity("batch-old", T0), ibi, eda, motion)
            batches.ingest(SensorBatchReceiptEntity("batch-new", t0Plus(10)), emptyList(), emptyList(), emptyList())
            val samples = db.sensorSampleDao()

            // ts < T0+2: ibi 0,1 + eda 0 + motion 0
            assertEquals(4, samples.deleteRawSamplesBefore(t0Plus(2)))
            assertEquals(ibi.drop(2), samples.ibiBetween(T0, t0Plus(60)))
            assertEquals(eda.drop(1), samples.edaBetween(T0, t0Plus(60)))
            assertEquals(emptyList<MotionSampleEntity>(), samples.motionBetween(T0, t0Plus(60)))

            assertEquals(1, batches.deleteReceiptsBefore(t0Plus(10)))
            assertFalse(batches.isStored("batch-old"))
            assertTrue(batches.isStored("batch-new"))
        }

    @Test
    fun windowsAndBaselines() =
        runTest {
            val dao = db.sensorWindowDao()
            assertNull(dao.latestWindow())
            assertNull(dao.latestBaseline())
            val windows =
                (0 until 4).map {
                    SensorWindowEntity(
                        t0Plus(it * 30L),
                        rmssd = 40.0 - it,
                        meanHr = 70.0 + it,
                        edaLevel = null,
                        motion = 0.01,
                        valid = true,
                    )
                }
            dao.upsertWindows(windows)
            dao.upsertWindows(listOf(windows[3].copy(valid = false, rmssd = null, meanHr = null)))

            assertEquals(windows.subList(1, 3), dao.windowsBetween(t0Plus(30), t0Plus(90)))
            assertEquals(windows.take(2), dao.observeWindowsBetween(T0, t0Plus(60)).first())
            assertEquals(windows[3].copy(valid = false, rmssd = null, meanHr = null), dao.latestWindow())

            val first =
                BaselineEntity(T0, rmssdMedian = 42.0, rmssdMad = 5.0, hrMedian = 68.0, hrMad = 4.0, daysOfData = 7)
            val second = first.copy(computedAt = t0Plus(86_400), daysOfData = 8)
            dao.upsertBaseline(second)
            dao.upsertBaseline(first)

            assertEquals(second, dao.latestBaseline())
            assertEquals(second, dao.observeLatestBaseline().first())
        }
}
