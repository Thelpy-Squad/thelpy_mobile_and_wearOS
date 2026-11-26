package pl.thelpy.core.data.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.data.battery.PhoneBatteryLog
import pl.thelpy.core.data.repository.DefaultLearningPeriodRepository
import pl.thelpy.core.data.repository.LearningPeriodRepository
import pl.thelpy.core.data.repository.LocalMomentRepository
import pl.thelpy.core.data.repository.LocalSensorRepository
import pl.thelpy.core.data.sensing.DetectionRequester
import pl.thelpy.core.data.sync.SyncRequester
import pl.thelpy.core.database.model.SensorWindowEntity
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.LearningPeriod
import pl.thelpy.core.sensing.NaiveStressDetector
import pl.thelpy.core.sensing.SignalPipeline
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import java.time.LocalDate
import java.time.LocalDateTime

/** Baseline schedule and learning period end (T-066) on the real repositories with an in-memory database. */
class BaselineWorkerTest : DataTest() {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val settings = FakeSettingsRepository(AppSettings(consents = Consents(sensorData = true)))
    private val config = FakeConfigRepository(TestData.config.copy(learningPeriodDays = 7))
    private val sensors by lazy {
        val moments =
            LocalMomentRepository(
                db,
                db.momentDao(),
                db.momentBucketDao(),
                db.noteContentDao(),
                SyncRequester {},
                clock,
            )
        LocalSensorRepository(
            db,
            SignalPipeline(),
            moments,
            DetectionRequester {
                _,
                _,
                ->
            },
            settings,
            PhoneBatteryLog(
                ApplicationProvider.getApplicationContext(),
                FakeArousalTestRepository(enabled = false),
                io,
            ),
            clock,
            io,
        )
    }
    private val learningPeriod by lazy { DefaultLearningPeriodRepository(db, settings, config, clock) }
    private val updater by lazy { BaselineUpdater(learningPeriod, sensors, NaiveStressDetector(), clock) }

    private val factory =
        object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ): ListenableWorker? =
                if (workerClassName == BaselineWorker::class.java.name) {
                    BaselineWorker(appContext, workerParameters, updater)
                } else {
                    null
                }
        }

    private fun worker(): BaselineWorker =
        TestListenableWorkerBuilder<BaselineWorker>(context).setWorkerFactory(factory).build()

    private val monday = LocalDate.of(2026, 3, 2)
    private val learningEnd = LocalDate.of(2026, 3, 9)

    /** [count] valid windows every 30 s from 08:00 Warsaw on [date] with the given RMSSD and heart rate. */
    private suspend fun windows(
        date: LocalDate,
        rmssd: Double,
        meanHr: Double = 70.0,
        count: Int = 80,
    ) {
        val start = date.atTime(8, 0).atZone(WARSAW_ZONE).toInstant()
        db.sensorWindowDao().upsertWindows(
            (0 until count).map { i ->
                // Small spread so the MAD is not zero.
                val jitter = (i % 5) - 2.0
                SensorWindowEntity(
                    start.plusSeconds(i * 30L),
                    rmssd + jitter,
                    meanHr + jitter,
                    null,
                    0.01,
                    valid = true,
                )
            },
        )
    }

    private fun at(dateTime: LocalDateTime) = clock.setTo(dateTime)

    private suspend fun latestBaseline(): Baseline? = sensors.latestBaseline.first()

    @Test
    fun withoutSensorDataNothingHappens() =
        runTest {
            assertEquals(ListenableWorker.Result.success(), worker().doWork())

            assertEquals(BaselineUpdate.NotStarted, updater.update())
            assertNull(latestBaseline())
            assertNull(settings.settingsFlow.value.learningStartDate)
        }

    @Test
    fun duringTheLearningPeriodNoBaselineIsComputed() =
        runTest {
            windows(monday, rmssd = 40.0)
            at(LocalDateTime.of(2026, 3, 5, 3, 0))

            assertEquals(ListenableWorker.Result.success(), worker().doWork())

            assertNull(latestBaseline())
            // The learning period start is detected and persisted.
            assertEquals(monday, settings.settingsFlow.value.learningStartDate)
            assertEquals(BaselineUpdate.Learning(learningEnd), updater.update())
        }

    @Test
    fun firstBaselineAfterTheLearningPeriodUsesOnlyItsWindows() =
        runTest {
            (0L until 7L).forEach { windows(monday.plusDays(it), rmssd = 40.0) }
            // Day 8 already has data that must not enter the first baseline.
            windows(learningEnd, rmssd = 20.0, meanHr = 90.0)
            at(LocalDateTime.of(2026, 3, 10, 3, 0))

            assertEquals(ListenableWorker.Result.success(), worker().doWork())

            val baseline = checkNotNull(latestBaseline())
            assertEquals(40.0, baseline.rmssdMedian, 0.001)
            assertEquals(70.0, baseline.hrMedian, 0.001)
            assertEquals(7, baseline.daysOfData)
            assertTrue(baseline.computedAt <= learningEnd.atStartOfDay(WARSAW_ZONE).toInstant())
        }

    @Test
    fun afterwardsTheBaselineIsARolling14Days() =
        runTest {
            (0L until 7L).forEach { windows(monday.plusDays(it), rmssd = 40.0) }
            at(LocalDateTime.of(2026, 3, 9, 3, 0))
            updater.update()
            assertEquals(40.0, checkNotNull(latestBaseline()).rmssdMedian, 0.001)

            // Two and a half weeks later only the recent, lower-RMSSD days are inside the 14-day history.
            (0L until 14L).forEach { windows(LocalDate.of(2026, 3, 12).plusDays(it), rmssd = 30.0) }
            at(LocalDateTime.of(2026, 3, 26, 3, 0))

            assertEquals(ListenableWorker.Result.success(), worker().doWork())

            val baseline = checkNotNull(latestBaseline())
            assertEquals(30.0, baseline.rmssdMedian, 0.001)
            assertTrue(baseline.daysOfData <= 14)
        }

    @Test
    fun tooLittleDataKeepsThePreviousBaseline() =
        runTest {
            (0L until 7L).forEach { windows(monday.plusDays(it), rmssd = 40.0) }
            at(LocalDateTime.of(2026, 3, 9, 3, 0))
            updater.update()
            val previous = checkNotNull(latestBaseline())

            // The watch was not worn for three weeks.
            at(LocalDateTime.of(2026, 4, 1, 3, 0))

            assertEquals(BaselineUpdate.NotEnoughData, updater.update())
            assertEquals(previous, latestBaseline())
        }

    @Test
    fun aSparseLearningPeriodFallsBackToTheRollingHistory() =
        runTest {
            windows(monday, rmssd = 40.0, count = 10)
            at(LocalDateTime.of(2026, 3, 9, 3, 0))
            assertEquals(BaselineUpdate.NotEnoughData, updater.update())

            windows(LocalDate.of(2026, 3, 10), rmssd = 35.0)
            at(LocalDateTime.of(2026, 3, 11, 3, 0))

            val update = updater.update()

            assertTrue(update is BaselineUpdate.Computed)
            assertEquals(2, checkNotNull(latestBaseline()).daysOfData)
        }

    @Test
    fun aFailureEndsTheRunUntilTheNextNight() =
        runTest {
            val failing =
                object : LearningPeriodRepository {
                    override val state: Flow<LearningPeriod> = emptyFlow()

                    override suspend fun current(): LearningPeriod = throw IllegalStateException("database closed")

                    override suspend fun ensureStarted(): LearningPeriod = current()
                }
            val updater = BaselineUpdater(failing, sensors, NaiveStressDetector(), clock)
            val worker =
                TestListenableWorkerBuilder<BaselineWorker>(context)
                    .setWorkerFactory(
                        object : WorkerFactory() {
                            override fun createWorker(
                                appContext: Context,
                                workerClassName: String,
                                workerParameters: WorkerParameters,
                            ): ListenableWorker = BaselineWorker(appContext, workerParameters, updater)
                        },
                    ).build()

            assertEquals(ListenableWorker.Result.failure(), worker.doWork())
        }
}
