package pl.thelpy.core.data.repository

import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.database.model.SensorWindowEntity
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.LearningPeriod
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

class LearningPeriodRepositoryTest : DataTest() {
    private val settings = FakeSettingsRepository(AppSettings())
    private val config = FakeConfigRepository(TestData.config.copy(learningPeriodDays = 7))
    private val repository by lazy { DefaultLearningPeriodRepository(db, settings, config, clock) }

    private val monday = LocalDate.of(2026, 3, 2)
    private val nextMonday = LocalDate.of(2026, 3, 9)

    private suspend fun windowAt(start: Instant) {
        db.sensorWindowDao().upsertWindows(listOf(SensorWindowEntity(start, 40.0, 70.0, null, 0.01, valid = true)))
    }

    @Test
    fun notStartedWithoutSensorData() =
        runTest {
            assertEquals(LearningPeriod.NotStarted, repository.current())
            assertEquals(LearningPeriod.NotStarted, repository.ensureStarted())
            assertEquals(null, settings.settingsFlow.value.learningStartDate)
        }

    @Test
    fun startsOnTheWarsawDayOfTheFirstWindow() =
        runTest {
            // 23:30 UTC on Sunday is 00:30 on Monday in Warsaw.
            windowAt(Instant.parse("2026-03-01T23:30:00Z"))
            windowAt(Instant.parse("2026-03-02T07:00:00Z"))

            assertEquals(LearningPeriod.InProgress(monday, nextMonday), repository.current())
        }

    @Test
    fun endsAfterTheConfiguredNumberOfCalendarDays() =
        runTest {
            windowAt(Instant.parse("2026-03-02T07:00:00Z"))

            clock.setTo(LocalDateTime.of(2026, 3, 8, 23, 59))
            assertEquals(LearningPeriod.InProgress(monday, nextMonday), repository.current())

            clock.setTo(LocalDateTime.of(2026, 3, 9, 0, 0))
            assertEquals(LearningPeriod.Completed(monday, nextMonday), repository.current())
        }

    @Test
    fun usesTheConfigLengthOrSevenDaysWithoutConfig() =
        runTest {
            windowAt(Instant.parse("2026-03-02T07:00:00Z"))

            config.configFlow.value = TestData.config.copy(learningPeriodDays = 3)
            assertEquals(LearningPeriod.InProgress(monday, LocalDate.of(2026, 3, 5)), repository.current())

            config.configFlow.value = TestData.config.copy(learningPeriodDays = 0)
            assertEquals(LearningPeriod.Completed(monday, monday), repository.current())

            config.configFlow.value = null
            assertEquals(LearningPeriod.InProgress(monday, nextMonday), repository.current())
        }

    @Test
    fun ensureStartedPersistsTheStartDateWhichThenWins() =
        runTest {
            windowAt(Instant.parse("2026-03-02T07:00:00Z"))

            repository.ensureStarted()
            assertEquals(monday, settings.settingsFlow.value.learningStartDate)

            // An earlier window arriving later (e.g. a late batch) does not move a persisted start.
            windowAt(Instant.parse("2026-02-27T07:00:00Z"))
            assertEquals(LearningPeriod.InProgress(monday, nextMonday), repository.ensureStarted())
            assertEquals(monday, settings.settingsFlow.value.learningStartDate)
        }

    @Test
    fun stateFollowsTheFirstWindowAndTheSettings() =
        runTest {
            repository.state.test {
                assertEquals(LearningPeriod.NotStarted, awaitItem())

                windowAt(Instant.parse("2026-03-02T07:00:00Z"))
                assertEquals(LearningPeriod.InProgress(monday, nextMonday), awaitItem())

                settings.update { it.copy(learningStartDate = LocalDate.of(2026, 2, 20)) }
                assertEquals(
                    LearningPeriod.Completed(LocalDate.of(2026, 2, 20), LocalDate.of(2026, 2, 27)),
                    awaitItem(),
                )
            }
            assertEquals(
                LearningPeriod.Completed(LocalDate.of(2026, 2, 20), LocalDate.of(2026, 2, 27)),
                repository.state.first(),
            )
        }
}
