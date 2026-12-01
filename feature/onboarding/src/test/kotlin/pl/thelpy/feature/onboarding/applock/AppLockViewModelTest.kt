package pl.thelpy.feature.onboarding.applock

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.data.repository.LearningPeriodRepository
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.LearningPeriod
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeLearningPeriodRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import java.time.LocalDate

/**
 * T-043: P08 app lock is on by default, the choice is stored; a phone without a screen lock is explained. Since P09 was
 * dropped (D-102) P08 completes the onboarding: the learning start is persisted by
 * [LearningPeriodRepository.ensureStarted] (first sensor window, D-036), then `onboardingCompleted` is set.
 */
internal class AppLockViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val settings = FakeSettingsRepository()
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

    private fun viewModel(learningPeriod: LearningPeriodRepository = learning) =
        AppLockViewModel(settings, learningPeriod)

    @Test
    fun lockIsOnByDefault() =
        runTest {
            viewModel().uiState.test {
                assertEquals(AppLockUiState.Content(enabled = true, deviceLockSet = true), awaitContent())
            }
        }

    @Test
    fun choiceIsStored() =
        runTest {
            val viewModel = viewModel()

            viewModel.uiState.test {
                awaitContent()
                viewModel.onEvent(AppLockEvent.EnabledChanged(false))
                assertEquals(AppLockUiState.Content(enabled = false), awaitItem())
            }
            assertFalse(settings.settingsFlow.value.appLockEnabled)

            viewModel.onEvent(AppLockEvent.EnabledChanged(true))
            assertTrue(settings.settingsFlow.value.appLockEnabled)
        }

    @Test
    fun missingDeviceLockIsReportedAndClearsOnceSet() =
        runTest {
            val viewModel = viewModel()

            viewModel.uiState.test {
                awaitContent()
                viewModel.onEvent(AppLockEvent.DeviceLockChecked(set = false))
                assertEquals(AppLockUiState.Content(enabled = true, deviceLockSet = false), awaitItem())
                // Back from the security settings with a screen lock.
                viewModel.onEvent(AppLockEvent.DeviceLockChecked(set = true))
                assertEquals(AppLockUiState.Content(enabled = true, deviceLockSet = true), awaitItem())
            }
            // The stored choice is independent of the device lock.
            assertTrue(settings.settingsFlow.value.appLockEnabled)
        }

    @Test
    fun finishPersistsTheLearningStartThenCompletesTheOnboarding() =
        runTest {
            learning.firstWindowDay = LocalDate.of(2026, 3, 2)
            settings.settingsFlow.value = AppSettings(consents = Consents(sensorData = true))
            val viewModel = viewModel()

            viewModel.effects.test {
                viewModel.onEvent(AppLockEvent.Finish)
                assertEquals(AppLockEffect.Finished, awaitItem())
            }

            val stored = settings.settingsFlow.value
            assertTrue(stored.onboardingCompleted)
            assertEquals(LocalDate.of(2026, 3, 2), stored.learningStartDate)
            assertEquals(listOf("ensureStarted"), calls)
        }

    @Test
    fun withoutSensorDataNoStartDateIsInvented() =
        runTest {
            val viewModel = viewModel()

            viewModel.effects.test {
                viewModel.onEvent(AppLockEvent.Finish)
                assertEquals(AppLockEffect.Finished, awaitItem())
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
            val viewModel = viewModel(failing)

            viewModel.effects.test {
                viewModel.onEvent(AppLockEvent.Finish)
                assertEquals(AppLockEffect.Finished, awaitItem())
            }
            assertTrue(settings.settingsFlow.value.onboardingCompleted)
        }

    @Test
    fun secondTapIsIgnored() =
        runTest {
            val viewModel = viewModel()

            viewModel.effects.test {
                viewModel.onEvent(AppLockEvent.Finish)
                viewModel.onEvent(AppLockEvent.Finish)
                assertEquals(AppLockEffect.Finished, awaitItem())
                expectNoEvents()
            }
            assertEquals(listOf("ensureStarted"), calls)
        }

    private suspend fun ReceiveTurbine<AppLockUiState>.awaitContent(): AppLockUiState {
        var state = awaitItem()
        while (state == AppLockUiState.Loading) state = awaitItem()
        return state
    }

    private companion object {
        const val LEARNING_DAYS = 7L
    }
}
