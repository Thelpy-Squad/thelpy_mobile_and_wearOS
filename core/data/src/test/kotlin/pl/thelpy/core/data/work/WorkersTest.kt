package pl.thelpy.core.data.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.data.Fixtures
import pl.thelpy.core.data.battery.PhoneBatteryLog
import pl.thelpy.core.data.json
import pl.thelpy.core.data.problem
import pl.thelpy.core.data.repository.LocalArousalTestRepository
import pl.thelpy.core.data.repository.LocalMomentRepository
import pl.thelpy.core.data.repository.LocalSensorRepository
import pl.thelpy.core.data.repository.OfflineFirstConfigRepository
import pl.thelpy.core.data.repository.OfflineFirstTaskRepository
import pl.thelpy.core.data.sensing.DetectionRequester
import pl.thelpy.core.data.sync.MomentStatsUploader
import pl.thelpy.core.data.sync.SyncRequester
import pl.thelpy.core.data.sync.TaskCompletionUploader
import pl.thelpy.core.database.model.EdaSampleEntity
import pl.thelpy.core.database.model.IbiSampleEntity
import pl.thelpy.core.database.model.MotionSampleEntity
import pl.thelpy.core.database.model.SensorBatchReceiptEntity
import pl.thelpy.core.database.model.SyncState
import pl.thelpy.core.datastore.AuthTokens
import pl.thelpy.core.datastore.StoredSession
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.sensing.SignalPipeline
import pl.thelpy.core.testing.fakes.FakeSessionStore
import pl.thelpy.core.testing.fakes.FakeSettingsStore
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/** Workers built with `TestListenableWorkerBuilder` and a factory wiring the real repositories (in-memory Room). */
class WorkersTest : DataTest() {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val sessionStore =
        FakeSessionStore(StoredSession("patient-27", "P-27", AuthTokens("a", "r", Instant.EPOCH)))
    private val settingsStore = FakeSettingsStore(AppSettings(consents = Consents(momentCounters = true)))
    private val noSync = SyncRequester {}
    private val tasks by lazy { OfflineFirstTaskRepository(api(), db.taskDao(), db.taskCompletionDao(), noSync, io) }
    private val moments by lazy {
        LocalMomentRepository(db, db.momentDao(), db.momentBucketDao(), db.noteContentDao(), noSync, clock)
    }
    private val sensors by lazy {
        LocalSensorRepository(
            db,
            SignalPipeline(),
            moments,
            DetectionRequester {
                _,
                _,
                ->
            },
            FakeSettingsRepository(),
            PhoneBatteryLog(
                ApplicationProvider.getApplicationContext(),
                FakeArousalTestRepository(enabled = false),
                io,
            ),
            clock,
            io,
        )
    }

    private val factory =
        object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ): ListenableWorker? =
                when (workerClassName) {
                    SyncWorker::class.java.name -> {
                        SyncWorker(
                            appContext,
                            workerParameters,
                            sessionStore,
                            TaskCompletionUploader(api(), db.taskCompletionDao(), io),
                            MomentStatsUploader(api(), db.momentBucketDao(), settingsStore, io),
                        )
                    }

                    ConfigRefreshWorker::class.java.name -> {
                        ConfigRefreshWorker(
                            appContext,
                            workerParameters,
                            sessionStore,
                            OfflineFirstConfigRepository(api(), api(), api(), db.configCacheDao(), clock, io),
                            tasks,
                        )
                    }

                    RetentionWorker::class.java.name -> {
                        RetentionWorker(
                            appContext,
                            workerParameters,
                            sensors,
                            LocalArousalTestRepository(context, db, FakeSettingsRepository(), false, clock, io),
                            clock,
                        )
                    }

                    else -> {
                        null
                    }
                }
        }

    private inline fun <reified W : ListenableWorker> worker(): W =
        TestListenableWorkerBuilder<W>(context).setWorkerFactory(factory).build()

    private val monday = LocalDate.of(2026, 3, 2)

    @Test
    fun syncMarksRowsSyncedOn2xx() =
        runTest {
            respond = { request -> if (request.method == "PUT") json(204) else json(201) }
            tasks.complete(Fixtures.TASK_BREATHING_ID, monday)
            moments.record(MomentSource.WATCH, clock.instant())

            assertEquals(ListenableWorker.Result.success(), worker<SyncWorker>().doWork())

            assertEquals(listOf("POST", "PUT"), requests.map { it.method })
            assertEquals(
                SyncState.SYNCED,
                db
                    .taskCompletionDao()
                    .observeBetween(monday, monday)
                    .first()
                    .single()
                    .syncState,
            )
            assertEquals(emptyList<Any>(), db.momentBucketDao().pending())
        }

    @Test
    fun syncKeepsRowsPendingOnFailureAndRetries() =
        runTest {
            respond = { problem(503, "UNAVAILABLE") }
            tasks.complete(Fixtures.TASK_BREATHING_ID, monday)
            moments.record(MomentSource.WATCH, clock.instant())

            assertEquals(ListenableWorker.Result.retry(), worker<SyncWorker>().doWork())

            assertEquals(1, db.taskCompletionDao().pending().size)
            assertEquals(1, db.momentBucketDao().pending().size)

            // The retry succeeds once the server is back.
            respond = { request -> if (request.method == "PUT") json(204) else json(201) }
            assertEquals(ListenableWorker.Result.success(), worker<SyncWorker>().doWork())
            assertEquals(0, db.taskCompletionDao().pending().size)
            assertEquals(0, db.momentBucketDao().pending().size)
        }

    @Test
    fun syncWithoutSessionDoesNothingAndKeepsTheOutbox() =
        runTest {
            sessionStore.clear()
            tasks.complete(Fixtures.TASK_BREATHING_ID, monday)

            assertEquals(ListenableWorker.Result.success(), worker<SyncWorker>().doWork())

            assertEquals(emptyList<Any>(), requests)
            assertEquals(1, db.taskCompletionDao().pending().size)
        }

    @Test
    fun syncFailsWithoutRetryWhenTheSessionIsRejected() =
        runTest {
            respond = { problem(401, "UNAUTHORIZED") }
            tasks.complete(Fixtures.TASK_BREATHING_ID, monday)

            assertEquals(ListenableWorker.Result.failure(), worker<SyncWorker>().doWork())
            assertEquals(1, db.taskCompletionDao().pending().size)
        }

    @Test
    fun configRefreshStoresConfigAndTasks() =
        runTest {
            respond = { request -> Fixtures.configResponse(request) ?: json(200, Fixtures.TASKS) }

            assertEquals(ListenableWorker.Result.success(), worker<ConfigRefreshWorker>().doWork())

            assertEquals(3, db.configCacheDao().get()?.version)
            assertEquals(3, db.taskDao().getAll().size)
        }

    @Test
    fun configRefreshRetriesWhenOffline() =
        runTest {
            server.close()

            assertEquals(ListenableWorker.Result.retry(), worker<ConfigRefreshWorker>().doWork())
        }

    @Test
    fun retentionDeletesRawSamplesOlderThanSevenDays() =
        runTest {
            val now = clock.instant()
            val old = now.minus(Duration.ofDays(7)).minusSeconds(1)
            val recent = now.minus(Duration.ofDays(7)).plusSeconds(1)
            db.sensorBatchDao().ingest(
                SensorBatchReceiptEntity("old", old),
                listOf(IbiSampleEntity(old, 800, 0), IbiSampleEntity(recent, 800, 0)),
                listOf(EdaSampleEntity(old, 1f), EdaSampleEntity(recent, 1f)),
                listOf(MotionSampleEntity(old, 0.1f), MotionSampleEntity(recent, 0.1f)),
            )

            assertEquals(ListenableWorker.Result.success(), worker<RetentionWorker>().doWork())

            val range = old.minusSeconds(60) to now
            assertEquals(listOf(recent), db.sensorSampleDao().ibiBetween(range.first, range.second).map { it.ts })
            assertEquals(listOf(recent), db.sensorSampleDao().edaBetween(range.first, range.second).map { it.ts })
            assertEquals(listOf(recent), db.sensorSampleDao().motionBetween(range.first, range.second).map { it.ts })
            assertTrue(!db.sensorBatchDao().isStored("old"))
        }
}
