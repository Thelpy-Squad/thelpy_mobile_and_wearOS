package pl.thelpy.feature.onboarding.learning

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.data.repository.LearningPeriodRepository
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.LearningPeriod
import pl.thelpy.core.model.WatchConnection
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeLearningPeriodRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.fakes.repository.FakeWatchRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import java.time.LocalDate

/**
 * T-043: P09 shows the learning length from the config and completes the onboarding: the learning start is persisted by
 * [LearningPeriodRepository.ensureStarted] (first sensor window, D-036), then `onboardingCompleted` is set.
 */
internal class LearningViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val config = FakeConfigRepository(initial = TestData.config)
    private val settings = FakeSettingsRepository()
    private val watch = FakeWatchRepository()
    private val calls = mutableListOf<String>()

    /** Behaves like the real repository when the watch already sent a window on [firstWindowDay]. */
    private val learning =
        object : LearningPeriodRepository by FakeLearningPeriodRepository() {
            var firstWindowDay: LocalDate? = null

            override suspend fun ensureStarted(): LearningPeriod {
                calls += "ensureStarted"
                val day = firstWindowDay ?: return LearningPeriod.NotStarted
                settings.update { if (it.learningStartDate == null) it.copy(learningStartDate = day) else it }
                return LearningPeriod.InProgress(day, day.plusDays(LEARNING_DAYS))
            }
        }

    private fun viewModel() = LearningViewModel(config, watch, settings, learning)

    @Test
    fun learningLengthComesFromTheConfig() =
        runTest {
            config.configFlow.value = TestData.config.copy(learningPeriodDays = 5)

            viewModel().uiState.test {
                assertEquals(LearningUiState.Content(learningDays = 5, watchReady = false), awaitContent())
            }
        }

    @Test
    fun withoutConfigTheDefaultWeekIsShown() =
        runTest {
            config.configFlow.value = null

            viewModel().uiState.test {
                assertEquals(
                    LearningUiState.Content(LearningPeriodRepository.DEFAULT_LEARNING_PERIOD_DAYS, watchReady = false),
                    awaitContent(),
                )
            }
        }

    @Test
    fun watchIsReadyOnlyWhenConnectedAndSensorDataAllowed() =
        runTest {
            watch.connectionFlow.value = WatchConnection.Connected("Galaxy Watch8")

            viewModel().uiState.test {
                assertEquals(false, (awaitContent() as LearningUiState.Content).watchReady)
                settings.update { it.copy(consents = Consents(sensorData = true)) }
                assertEquals(true, (awaitItem() as LearningUiState.Content).watchReady)
                watch.connectionFlow.value = WatchConnection.Disconnected
                assertEquals(false, (awaitItem() as LearningUiState.Content).watchReady)
            }
        }

    @Test
    fun finishPersistsTheLearningStartThenCompletesTheOnboarding() =
        runTest {
            learning.firstWindowDay = LocalDate.of(2026, 3, 2)
            settings.settingsFlow.value = AppSettings(consents = Consents(sensorData = true))
            val viewModel = viewModel()

            viewModel.effects.test {
                viewModel.onEvent(LearningEvent.Finish)
                assertEquals(LearningEffect.Finished, awaitItem())
            }

            val stored = settings.settingsFlow.value
            assertTrue(stored.onboardingCompleted)
            assertEquals(LocalDate.of(2026, 3, 2), stored.learningStartDate)
            assertEquals(Consents(sensorData = true), stored.consents)
            assertEquals(listOf("ensureStarted"), calls)
        }

    @Test
    fun withoutSensorDataNoStartDateIsInvented() =
        runTest {
            val viewModel = viewModel()

            viewModel.effects.test {
                viewModel.onEvent(LearningEvent.Finish)
                assertEquals(LearningEffect.Finished, awaitItem())
            }

            assertTrue(settings.settingsFlow.value.onboardingCompleted)
            assertEquals(null, settings.settingsFlow.value.learningStartDate)
        }

    @Test
    fun failingLearningStartDoesNotBlockThePatient() =
        runTest {
            val failing =
                object : LearningPeriodRepository by FakeLearningPeriodRepository() {
                    override suspend fun ensureStarted(): LearningPeriod = error("database closed")
                }
            val viewModel = LearningViewModel(config, watch, settings, failing)

            viewModel.effects.test {
                viewModel.onEvent(LearningEvent.Finish)
                assertEquals(LearningEffect.Finished, awaitItem())
            }
            assertTrue(settings.settingsFlow.value.onboardingCompleted)
        }

    @Test
    fun secondTapIsIgnored() =
        runTest {
            val viewModel = viewModel()

            viewModel.effects.test {
                viewModel.onEvent(LearningEvent.Finish)
                viewModel.onEvent(LearningEvent.Finish)
                assertEquals(LearningEffect.Finished, awaitItem())
                expectNoEvents()
            }
            assertEquals(listOf("ensureStarted"), calls)
        }

    private suspend fun ReceiveTurbine<LearningUiState>.awaitContent(): LearningUiState {
        var state = awaitItem()
        while (state == LearningUiState.Loading) state = awaitItem()
        return state
    }

    private companion object {
        const val LEARNING_DAYS = 7L
    }
}
