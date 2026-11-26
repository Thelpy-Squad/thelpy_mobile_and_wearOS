package pl.thelpy.core.data.repository

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.data.battery.PhoneBatteryLog
import pl.thelpy.core.data.sensing.DetectionRequester
import pl.thelpy.core.data.sync.SyncRequester
import pl.thelpy.core.database.model.SensorWindowEntity
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.LearningPeriod
import pl.thelpy.core.sensing.NaiveStressDetector
import pl.thelpy.core.sensing.SignalPipeline
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

/** D-084: the debug menu's baseline from the last 24 h of watch data, on the real repositories (in-memory Room). */
class BaselineShortcutTest : DataTest() {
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
    private val shortcut by lazy { DefaultBaselineShortcut(sensors, settings, config, NaiveStressDetector(), clock) }

    private val today = LocalDate.of(2026, 3, 5)

    /** [count] valid windows every 30 s from [start] (Warsaw) with the given RMSSD and heart rate. */
    private suspend fun windows(
        start: LocalDateTime,
        rmssd: Double,
        meanHr: Double,
        count: Int,
    ) {
        val from: Instant = start.atZone(WARSAW_ZONE).toInstant()
        db.sensorWindowDao().upsertWindows(
            (0 until count).map { i ->
                val jitter = (i % 5) - 2.0
                SensorWindowEntity(from.plusSeconds(i * 30L), rmssd + jitter, meanHr + jitter, null, 0.01, valid = true)
            },
        )
    }

    @Test
    fun halfAnHourOfRecentDataGivesABaselineAndEndsTheLearningPeriod() =
        runTest {
            // Two days ago: outside the last 24 h, must not count.
            windows(today.minusDays(2).atTime(8, 0), rmssd = 20.0, meanHr = 95.0, count = 80)
            windows(today.atTime(10, 0), rmssd = 40.0, meanHr = 70.0, count = 60)
            clock.setTo(today.atTime(11, 0))
            assertTrue(learningPeriod.current() is LearningPeriod.InProgress)

            val result = shortcut.fromRecentData()

            val baseline = (result as BaselineShortcutResult.Computed).baseline
            assertEquals(40.0, baseline.rmssdMedian, 0.001)
            assertEquals(70.0, baseline.hrMedian, 0.001)
            assertEquals(baseline, sensors.latestBaseline.first())
            assertEquals(today.minusDays(7), settings.settingsFlow.value.learningStartDate)
            assertTrue(learningPeriod.current() is LearningPeriod.Completed)
        }

    @Test
    fun tooLittleDataStoresNothing() =
        runTest {
            windows(today.atTime(10, 0), rmssd = 40.0, meanHr = 70.0, count = 30)
            clock.setTo(today.atTime(11, 0))

            assertEquals(BaselineShortcutResult.NotEnoughData, shortcut.fromRecentData())

            assertNull(sensors.latestBaseline.first())
            assertNull(settings.settingsFlow.value.learningStartDate)
        }
}
