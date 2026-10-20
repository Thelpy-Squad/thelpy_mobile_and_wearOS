package pl.thelpy.feature.onboarding.applock

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository

/** T-043: P08 app lock is on by default, the choice is stored; a phone without a screen lock is explained. */
internal class AppLockViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val settings = FakeSettingsRepository()

    @Test
    fun lockIsOnByDefault() =
        runTest {
            AppLockViewModel(settings).uiState.test {
                assertEquals(AppLockUiState.Content(enabled = true, deviceLockSet = true), awaitContent())
            }
        }

    @Test
    fun choiceIsStored() =
        runTest {
            val viewModel = AppLockViewModel(settings)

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
            val viewModel = AppLockViewModel(settings)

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

    private suspend fun ReceiveTurbine<AppLockUiState>.awaitContent(): AppLockUiState {
        var state = awaitItem()
        while (state == AppLockUiState.Loading) state = awaitItem()
        return state
    }
}
