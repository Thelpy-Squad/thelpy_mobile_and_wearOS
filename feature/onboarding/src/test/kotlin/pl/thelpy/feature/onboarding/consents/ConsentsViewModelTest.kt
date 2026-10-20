package pl.thelpy.feature.onboarding.consents

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository

/** T-043: P07 stores every consent in `AppSettings.consents`; a denied notification permission is explained. */
internal class ConsentsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val settings = FakeSettingsRepository()

    private fun consents(): Consents = settings.settingsFlow.value.consents

    @Test
    fun allConsentsStartOff() =
        runTest {
            ConsentsViewModel(settings).uiState.test {
                assertEquals(ConsentsUiState.Content(Consents()), awaitContent())
            }
        }

    @Test
    fun sensorDataAndMomentCountersAreStored() =
        runTest {
            val viewModel = ConsentsViewModel(settings)

            viewModel.onEvent(ConsentsEvent.SensorDataChanged(true))
            viewModel.onEvent(ConsentsEvent.MomentCountersChanged(true))
            assertEquals(Consents(notifications = false, sensorData = true, momentCounters = true), consents())

            viewModel.onEvent(ConsentsEvent.MomentCountersChanged(false))
            assertEquals(Consents(notifications = false, sensorData = true, momentCounters = false), consents())
        }

    @Test
    fun grantedPermissionTurnsNotificationsOn() =
        runTest {
            val viewModel = ConsentsViewModel(settings)

            viewModel.uiState.test {
                awaitContent()
                viewModel.onEvent(ConsentsEvent.NotificationPermissionResult(granted = true))
                assertEquals(ConsentsUiState.Content(Consents(notifications = true)), awaitContent())
            }
            viewModel.onEvent(ConsentsEvent.NotificationsOff)
            assertFalse(consents().notifications)
        }

    @Test
    fun deniedPermissionKeepsNotificationsOffAndExplains() =
        runTest {
            val viewModel = ConsentsViewModel(settings)

            viewModel.uiState.test {
                awaitContent()
                viewModel.onEvent(ConsentsEvent.NotificationPermissionResult(granted = false))
                assertEquals(
                    ConsentsUiState.Content(Consents(notifications = false), notificationsBlocked = true),
                    awaitContent(),
                )

                // Back from the system settings with notifications allowed: the wish is fulfilled.
                // Two sources change one after the other (flag, then settings); only the final state matters.
                viewModel.onEvent(ConsentsEvent.NotificationPermissionChecked(granted = true))
                assertEquals(ConsentsUiState.Content(Consents(notifications = true)), viewModel.uiState.value)
                cancelAndIgnoreRemainingEvents()
            }
            assertTrue(consents().notifications)
        }

    @Test
    fun revokedPermissionTurnsTheConsentOff() =
        runTest {
            settings.settingsFlow.value = AppSettings(consents = Consents(notifications = true))
            val viewModel = ConsentsViewModel(settings)

            viewModel.uiState.test {
                awaitContent()
                viewModel.onEvent(ConsentsEvent.NotificationPermissionChecked(granted = false))
                assertEquals(
                    ConsentsUiState.Content(Consents(notifications = false), notificationsBlocked = true),
                    viewModel.uiState.value,
                )
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun resumeWithoutAnyWishChangesNothing() =
        runTest {
            val viewModel = ConsentsViewModel(settings)

            viewModel.onEvent(ConsentsEvent.NotificationPermissionChecked(granted = false))
            viewModel.onEvent(ConsentsEvent.NotificationPermissionChecked(granted = true))

            assertEquals(AppSettings(), settings.settingsFlow.value)
            viewModel.uiState.test { assertEquals(ConsentsUiState.Content(Consents()), awaitContent()) }
        }

    private suspend fun ReceiveTurbine<ConsentsUiState>.awaitContent(): ConsentsUiState {
        var state = awaitItem()
        while (state == ConsentsUiState.Loading) state = awaitItem()
        return state
    }
}
