package pl.thelpy.app.lock

import app.cash.turbine.test
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Duration

/**
 * T-071: the lock applies after onboarding when it is on; the prompt opens by itself once per lock while the activity
 * is resumed; cancel, lockouts and failures keep the lock screen with "Odblokuj"; no screen lock means no lock.
 */
internal class AppLockViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = TestClock()
    private val appLock = AppLock(clock)
    private val authenticator = FakeDeviceAuthenticator().apply { deviceSecure = true }
    private val settings = FakeSettingsRepository(AppSettings(onboardingCompleted = true))

    private fun viewModel() = AppLockViewModel(appLock, authenticator, settings)

    private suspend fun AppLockViewModel.state(): AppLockUiState =
        uiState.filter { it != AppLockUiState.Loading }.first()

    @Test
    fun coldStartAfterOnboardingIsLocked() =
        runTest {
            viewModel().uiState.test {
                assertEquals(AppLockUiState.Locked(LockStatus.WAITING), awaitItem())
            }
        }

    @Test
    fun duringOnboardingThereIsNoLock_andCompletingItDoesNotLock() =
        runTest {
            settings.settingsFlow.value = AppSettings(onboardingCompleted = false)
            val viewModel = viewModel()
            viewModel.uiState.test {
                assertEquals(AppLockUiState.Unlocked, awaitItem())
                settings.update { it.copy(onboardingCompleted = true) } // P09
                expectNoEvents()
            }
        }

    @Test
    fun lockTurnedOffMeansUnlocked_andTurningItOnDoesNotLockRightAway() =
        runTest {
            settings.settingsFlow.value = AppSettings(onboardingCompleted = true, appLockEnabled = false)
            val viewModel = viewModel()
            viewModel.uiState.test {
                assertEquals(AppLockUiState.Unlocked, awaitItem())
                settings.update { it.copy(appLockEnabled = true) } // P29
                expectNoEvents()
            }
        }

    @Test
    fun promptOpensOnResume_andSuccessUnlocks() =
        runTest {
            val viewModel = viewModel()
            viewModel.uiState.test {
                awaitItem()
                viewModel.effects.test {
                    viewModel.onEvent(AppLockEvent.HostResumed)
                    assertEquals(AppLockEffect.ShowPrompt, awaitItem())
                    viewModel.onEvent(AppLockEvent.HostPaused)
                    viewModel.onEvent(AppLockEvent.HostResumed) // the open prompt is not shown twice
                    expectNoEvents()
                }
                viewModel.onEvent(AppLockEvent.AuthFinished(AuthResult.Success))
                assertEquals(AppLockUiState.Unlocked, awaitItem())
            }
        }

    @Test
    fun noPromptWhileTheActivityIsNotResumed() =
        runTest {
            val viewModel = viewModel()
            viewModel.effects.test {
                viewModel.onEvent(AppLockEvent.HostStarted)
                assertEquals(AppLockUiState.Locked(LockStatus.WAITING), viewModel.state())
                expectNoEvents()
            }
        }

    @Test
    fun withoutAScreenLockThereIsNoPrompt_andTheAppOpens() =
        runTest {
            authenticator.deviceSecure = false
            val viewModel = viewModel()
            viewModel.effects.test {
                viewModel.onEvent(AppLockEvent.HostResumed)
                assertEquals(AppLockUiState.Unlocked, viewModel.state())
                expectNoEvents()
            }
        }

    @Test
    fun cancelKeepsTheLockScreen_andUnlockOpensThePromptAgain() =
        runTest {
            val viewModel = viewModel()
            viewModel.effects.test {
                viewModel.onEvent(AppLockEvent.HostResumed)
                awaitItem()
                viewModel.onEvent(AppLockEvent.AuthFinished(AuthResult.Canceled))
                assertEquals(AppLockUiState.Locked(LockStatus.CANCELED), viewModel.state())

                // Back in the app (e.g. the prompt was the only thing that paused it): no prompt by itself.
                viewModel.onEvent(AppLockEvent.HostPaused)
                viewModel.onEvent(AppLockEvent.HostResumed)
                expectNoEvents()

                viewModel.onEvent(AppLockEvent.UnlockClicked)
                assertEquals(AppLockEffect.ShowPrompt, awaitItem())
                assertEquals(AppLockUiState.Locked(LockStatus.WAITING), viewModel.state())
            }
        }

    @Test
    fun lockoutsAndFailuresAreShown() =
        runTest {
            val viewModel = viewModel()
            viewModel.onEvent(AppLockEvent.HostResumed)
            viewModel.onEvent(AppLockEvent.AuthFinished(AuthResult.LockedOut))
            assertEquals(AppLockUiState.Locked(LockStatus.LOCKED_OUT), viewModel.state())
            viewModel.onEvent(AppLockEvent.AuthFinished(AuthResult.LockedOutPermanent))
            assertEquals(AppLockUiState.Locked(LockStatus.LOCKED_OUT_PERMANENT), viewModel.state())
            viewModel.onEvent(AppLockEvent.AuthFinished(AuthResult.Failed))
            assertEquals(AppLockUiState.Locked(LockStatus.FAILED), viewModel.state())
        }

    @Test
    fun screenLockRemovedDuringThePromptOpensTheApp() =
        runTest {
            val viewModel = viewModel()
            viewModel.onEvent(AppLockEvent.HostResumed)
            viewModel.onEvent(AppLockEvent.AuthFinished(AuthResult.NoDeviceLock))
            assertEquals(AppLockUiState.Unlocked, viewModel.state())
        }

    @Test
    fun fiveMinutesInTheBackgroundLockAgain_andThePromptOpensOnReturn() =
        runTest {
            appLock.unlock()
            val viewModel = viewModel()
            viewModel.onEvent(AppLockEvent.HostStarted)
            viewModel.onEvent(AppLockEvent.HostResumed)
            assertEquals(AppLockUiState.Unlocked, viewModel.state())

            viewModel.effects.test {
                viewModel.onEvent(AppLockEvent.HostPaused)
                viewModel.onEvent(AppLockEvent.HostStopped)
                clock.advanceBy(Duration.ofMinutes(5))
                viewModel.onEvent(AppLockEvent.HostStarted)
                assertEquals(AppLockUiState.Locked(LockStatus.WAITING), viewModel.state())
                expectNoEvents()
                viewModel.onEvent(AppLockEvent.HostResumed)
                assertEquals(AppLockEffect.ShowPrompt, awaitItem())
            }
        }

    @Test
    fun shortBackgroundStaysUnlocked() =
        runTest {
            appLock.unlock()
            val viewModel = viewModel()
            viewModel.onEvent(AppLockEvent.HostStopped)
            clock.advanceBy(Duration.ofMinutes(4))
            viewModel.onEvent(AppLockEvent.HostStarted)
            assertEquals(AppLockUiState.Unlocked, viewModel.state())
        }

    @Test
    fun aLockoutIsRetriedByItselfAfterReturningToTheApp() =
        runTest {
            val viewModel = viewModel()
            viewModel.effects.test {
                viewModel.onEvent(AppLockEvent.HostResumed)
                awaitItem()
                viewModel.onEvent(AppLockEvent.AuthFinished(AuthResult.LockedOut))
                viewModel.onEvent(AppLockEvent.HostPaused)
                viewModel.onEvent(AppLockEvent.HostStopped)
                viewModel.onEvent(AppLockEvent.HostStarted)
                assertEquals(AppLockUiState.Locked(LockStatus.WAITING), viewModel.state())
                viewModel.onEvent(AppLockEvent.HostResumed)
                assertEquals(AppLockEffect.ShowPrompt, awaitItem())
            }
        }
}
