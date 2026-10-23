package pl.thelpy.feature.settings.profile

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.model.WatchConnection
import pl.thelpy.core.model.WatchStatus
import pl.thelpy.core.model.WidgetType
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.fakes.repository.FakeWatchRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import java.time.Instant

class ProfileViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val config = FakeConfigRepository(TestData.config)
    private val watch = FakeWatchRepository(WatchConnection.Connected("Galaxy Watch8"))
    private val settings = FakeSettingsRepository(AppSettings(consents = Consents(notifications = true)))
    private val viewModel by lazy { ProfileViewModel(config, watch, settings) }

    @Test
    fun showsTheTherapistWidgetsConsentsWatchAndLock() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel.uiState.test {
                val content = awaitContent()
                assertEquals("Marta Wiśniewska", content.therapistName)
                assertEquals("P-27", content.alias)
                assertFalse(content.therapyEnded)
                assertEquals(
                    listOf(WidgetType.MOMENTS, WidgetType.WELLBEING_RATING, WidgetType.HOMEWORK, WidgetType.NOTES),
                    content.widgets,
                )
                assertTrue(content.showMomentSettings)
                assertEquals(Consents(notifications = true), content.consents)
                assertEquals("Galaxy Watch8", content.watchModel)
                assertTrue(content.appLockEnabled)
            }
        }

    @Test
    fun reservedWidgetsAreHiddenAndP19NeedsTheMomentsWidget() =
        runTest(mainDispatcherRule.testDispatcher) {
            config.configFlow.value =
                TestData.config.copy(widgets = setOf(WidgetType.WELLBEING_RATING, WidgetType.INSIGHT))
            watch.connectionFlow.value = WatchConnection.Disconnected
            viewModel.uiState.test {
                val content = awaitContent()
                assertEquals(listOf(WidgetType.WELLBEING_RATING), content.widgets)
                assertFalse(content.showMomentSettings)
                assertNull(content.watchModel)
            }
        }

    @Test
    fun staleWatchIsShownOnlyWithTheSensorDataConsent() =
        runTest(mainDispatcherRule.testDispatcher) {
            settings.update { it.copy(consents = Consents(sensorData = true)) }
            watch.statusOverride.value = WatchStatus.Stale("Galaxy Watch8", Instant.parse("2026-03-02T08:00:00Z"))
            viewModel.uiState.test {
                val stale = awaitContent()
                assertEquals("Galaxy Watch8", stale.watchModel)
                assertTrue(stale.watchStale)

                // Without the consent the phone stores no watch data, so "no new data" is expected, not shown.
                settings.update { it.copy(consents = Consents(sensorData = false)) }
                val withoutConsent = awaitContentWhere { !it.consents.sensorData }
                assertFalse(withoutConsent.watchStale)
                assertEquals("Galaxy Watch8", withoutConsent.watchModel)

                settings.update { it.copy(consents = Consents(sensorData = true)) }
                assertTrue(awaitContentWhere { it.consents.sensorData }.watchStale)
                watch.statusOverride.value =
                    WatchStatus.Connected("Galaxy Watch8", Instant.parse("2026-03-02T08:20:00Z"))
                val fresh = awaitContentWhere { !it.watchStale }
                assertEquals("Galaxy Watch8", fresh.watchModel)
            }
        }

    @Test
    fun withoutConfigThereIsNoTherapistAndNoWidget() =
        runTest(mainDispatcherRule.testDispatcher) {
            config.configFlow.value = null
            viewModel.uiState.test {
                val content = awaitContent()
                assertNull(content.therapistName)
                assertEquals(emptyList<WidgetType>(), content.widgets)
            }
        }

    @Test
    fun therapyEndedIsShown() =
        runTest(mainDispatcherRule.testDispatcher) {
            config.configFlow.value = TestData.config.copy(therapyStatus = TherapyStatus.ENDED)
            viewModel.uiState.test { assertTrue(awaitContent().therapyEnded) }
        }

    @Test
    fun togglesAreStoredAtOnce() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel.uiState.test {
                awaitContent()
                viewModel.onEvent(ProfileEvent.SensorDataChanged(true))
                viewModel.onEvent(ProfileEvent.MomentCountersChanged(true))
                viewModel.onEvent(ProfileEvent.AppLockChanged(false))
                viewModel.onEvent(ProfileEvent.NotificationsOff)
                val content = awaitContentWhere { !it.appLockEnabled && !it.consents.notifications }
                assertEquals(
                    Consents(notifications = false, sensorData = true, momentCounters = true),
                    content.consents,
                )
                cancelAndIgnoreRemainingEvents()
            }
            val stored = settings.settings.first()
            assertEquals(Consents(notifications = false, sensorData = true, momentCounters = true), stored.consents)
            assertFalse(stored.appLockEnabled)
        }

    @Test
    fun deniedNotificationPermissionKeepsTheConsentOffAndExplains() =
        runTest(mainDispatcherRule.testDispatcher) {
            settings.settingsFlow.value = AppSettings()
            viewModel.uiState.test {
                awaitContent()
                viewModel.onEvent(ProfileEvent.NotificationPermissionResult(granted = false))
                val blocked = awaitContentWhere { it.notificationsBlocked }
                assertFalse(blocked.consents.notifications)

                // Allowed in the system settings, back on P29: the consent follows.
                viewModel.onEvent(ProfileEvent.NotificationPermissionChecked(granted = true))
                val allowed = awaitContentWhere { !it.notificationsBlocked && it.consents.notifications }
                assertTrue(allowed.consents.notifications)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun revokedNotificationPermissionTurnsTheConsentOff() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel.uiState.test {
                assertTrue(awaitContent().consents.notifications)
                viewModel.onEvent(ProfileEvent.NotificationPermissionChecked(granted = false))
                val content = awaitContentWhere { it.notificationsBlocked }
                assertFalse(content.consents.notifications)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun missingScreenLockIsReported() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel.uiState.test {
                assertTrue(awaitContent().deviceLockSet)
                viewModel.onEvent(ProfileEvent.DeviceLockChecked(set = false))
                assertFalse(awaitContentWhere { !it.deviceLockSet }.deviceLockSet)
                cancelAndIgnoreRemainingEvents()
            }
        }

    private suspend fun ReceiveTurbine<ProfileUiState>.awaitContent(): ProfileUiState.Content =
        awaitContentWhere { true }

    private suspend fun ReceiveTurbine<ProfileUiState>.awaitContentWhere(
        predicate: (ProfileUiState.Content) -> Boolean,
    ): ProfileUiState.Content {
        while (true) {
            val item = awaitItem()
            if (item is ProfileUiState.Content && predicate(item)) return item
        }
    }
}
