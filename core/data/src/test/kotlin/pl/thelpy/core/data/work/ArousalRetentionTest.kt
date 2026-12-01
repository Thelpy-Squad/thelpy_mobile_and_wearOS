package pl.thelpy.core.data.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.data.battery.PhoneBatteryLog
import pl.thelpy.core.data.repository.LocalArousalTestRepository
import pl.thelpy.core.data.repository.LocalMomentRepository
import pl.thelpy.core.data.repository.LocalSensorRepository
import pl.thelpy.core.data.sync.SyncRequester
import pl.thelpy.core.database.model.IbiSampleEntity
import pl.thelpy.core.database.model.ModelVerdictEntity
import pl.thelpy.core.database.model.PhoneBatterySampleEntity
import pl.thelpy.core.database.model.RawWatchFileEntity
import pl.thelpy.core.database.model.SensorBatchReceiptEntity
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import pl.thelpy.core.sensing.SignalPipeline
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import java.io.File
import java.time.Duration
import java.time.Instant

/** Retention of the arousal test (30 days, battery and raw files with their files on disk) and without it (7 days). */
class ArousalRetentionTest : DataTest() {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val now = Instant.parse("2026-04-15T08:00:00Z")
    private val settings = FakeSettingsRepository(AppSettings(consents = Consents(sensorData = true)))
    private val moments by lazy {
        LocalMomentRepository(db, db.momentDao(), db.momentBucketDao(), db.noteContentDao(), SyncRequester {}, clock)
    }
    private val sensors by lazy {
        LocalSensorRepository(
            db,
            SignalPipeline(),
            moments,
            { _, _ -> },
            FakeSettingsRepository(),
            PhoneBatteryLog(context, FakeArousalTestRepository(enabled = false), io),
            clock,
            io,
        )
    }

    private fun retention(arousalTestOn: Boolean): RetentionWorker {
        val factory =
            object : WorkerFactory() {
                override fun createWorker(
                    appContext: Context,
                    workerClassName: String,
                    workerParameters: WorkerParameters,
                ): ListenableWorker? =
                    RetentionWorker(
                        appContext,
                        workerParameters,
                        sensors,
                        LocalArousalTestRepository(context, db, settings, arousalTestOn, clock, io),
                        clock,
                    )
            }
        return TestListenableWorkerBuilder<RetentionWorker>(context).setWorkerFactory(factory).build()
    }

    private fun file(name: String): File = File(context.cacheDir, name).apply { writeText("raw") }

    private fun verdict(at: Instant): ModelVerdictEntity =
        ModelVerdictEntity(
            t = at,
            probability = 0.4,
            fired = false,
            worn = true,
            onWrist = true,
            imputed = 0,
            motion = null,
            modelId = "app_field",
            modelVersion = "step7-2026-11-25",
            computeMs = 14,
            receivedAt = at,
            hrBpm = null,
        )

    private fun rawFile(
        id: String,
        windowStart: Instant,
        path: File,
    ) = RawWatchFileEntity(id, windowStart, windowStart, "node-1", path.length(), path.absolutePath)

    /**
     * A watch batch 20 days old (kept for 30 days, gone after 7), a battery reading, a raw file and a model verdict 31
     * and 10 days old.
     */
    private suspend fun seed(
        oldRaw: File,
        keptRaw: File,
    ) {
        val twentyDaysAgo = now.minus(Duration.ofDays(20))
        db.sensorBatchDao().ingest(
            SensorBatchReceiptEntity("batch-20d", twentyDaysAgo),
            listOf(IbiSampleEntity(twentyDaysAgo, 800, 0)),
            emptyList(),
            emptyList(),
        )
        db.phoneBatterySampleDao().insert(PhoneBatterySampleEntity(now.minus(Duration.ofDays(31)), 40, false))
        db.phoneBatterySampleDao().insert(PhoneBatterySampleEntity(now.minus(Duration.ofDays(10)), 41, false))
        db.rawWatchFileDao().insert(rawFile("old", now.minus(Duration.ofDays(31)), oldRaw))
        db.rawWatchFileDao().insert(rawFile("kept", now.minus(Duration.ofDays(10)), keptRaw))
        db.modelVerdictDao().insertAll(
            listOf(verdict(now.minus(Duration.ofDays(31))), verdict(now.minus(Duration.ofDays(10)))),
        )
        // A survey row is never deleted by retention.
        LocalArousalTestRepository(context, db, settings, true, clock, io)
            .onRandomPrompted("random-old", now.minus(Duration.ofDays(40)))
    }

    @Test
    fun arousalTestOn_keepsThirtyDays_andDeletesTheOldBatteryAndRawFilesWithTheirFiles() =
        runTest {
            clock.setTo(now)
            val oldRaw = file("retention-old.csv.gz")
            val keptRaw = file("retention-kept.csv.gz")
            seed(oldRaw, keptRaw)

            assertEquals(ListenableWorker.Result.success(), retention(arousalTestOn = true).doWork())

            assertFalse(oldRaw.exists())
            assertTrue(keptRaw.exists())
            val repository = LocalArousalTestRepository(context, db, settings, true, clock, io)
            assertEquals(listOf(41), repository.batteryBetween(Instant.EPOCH, now).map { it.level })
            assertEquals(listOf("kept"), repository.rawFilesBetween(Instant.EPOCH, now).map { it.fileId })
            assertEquals(
                listOf(now.minus(Duration.ofDays(10))),
                repository.verdictsBetween(Instant.EPOCH, now).map { it.t },
            )
            assertEquals(listOf("random-old"), repository.allResponses().map { it.id })
            // Thirty days, not seven: the watch batch of 20 days ago is still there.
            assertEquals(1, db.sensorSampleDao().ibiBetween(Instant.EPOCH, now).size)
        }

    @Test
    fun arousalTestOff_sevenDaysForWatchData_theFieldTestTablesAreUntouched_verdictsKeepThirtyDays() =
        runTest {
            clock.setTo(now)
            val oldRaw = file("retention-off-old.csv.gz")
            val keptRaw = file("retention-off-kept.csv.gz")
            seed(oldRaw, keptRaw)

            assertEquals(ListenableWorker.Result.success(), retention(arousalTestOn = false).doWork())

            assertTrue(oldRaw.exists())
            assertTrue(keptRaw.exists())
            assertTrue(db.sensorSampleDao().ibiBetween(Instant.EPOCH, now).isEmpty())
            assertEquals(2, db.phoneBatterySampleDao().between(Instant.EPOCH, now).size)
            assertEquals(2, db.rawWatchFileDao().count())
            // The model's verdicts exist in every build (D-104): their 30 days apply with the test off too.
            assertEquals(
                listOf(now.minus(Duration.ofDays(10))),
                db.modelVerdictDao().between(Instant.EPOCH, now).map { it.t },
            )
            val oldRow = rawFile("old", now.minus(Duration.ofDays(31)), oldRaw)
            assertEquals(listOf(oldRow), db.rawWatchFileDao().before(now.minus(Duration.ofDays(30))))
        }

    @Test
    fun aMissingRawFile_doesNotStopTheRetention() =
        runTest {
            clock.setTo(now)
            val missing = File(context.cacheDir, "retention-missing.csv.gz")
            db.rawWatchFileDao().insert(rawFile("missing", now.minus(Duration.ofDays(40)), missing))

            val deleted =
                LocalArousalTestRepository(
                    context,
                    db,
                    settings,
                    true,
                    clock,
                    io,
                ).deleteDataBefore(now.minus(Duration.ofDays(30)))
            assertEquals(1, deleted)
            assertTrue(db.rawWatchFileDao().all().isEmpty())
        }

    @Test
    fun deleteDataBefore_deletesTheOldModelVerdicts_keepsTheNewerOnes_andCountsThem() =
        runTest {
            clock.setTo(now)
            val old = now.minus(Duration.ofDays(31))
            db.modelVerdictDao().insertAll(
                listOf(verdict(old), verdict(old.plusSeconds(30)), verdict(now.minus(Duration.ofDays(10)))),
            )
            val repository = LocalArousalTestRepository(context, db, settings, true, clock, io)

            assertEquals(2, repository.deleteDataBefore(now.minus(Duration.ofDays(30))))
            assertEquals(
                listOf(now.minus(Duration.ofDays(10))),
                repository.verdictsBetween(Instant.EPOCH, now).map { it.t },
            )
        }
}
