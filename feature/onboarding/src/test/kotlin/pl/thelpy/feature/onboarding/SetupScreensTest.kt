package pl.thelpy.feature.onboarding

import android.Manifest
import android.app.Application
import android.app.KeyguardManager
import android.app.NotificationManager
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.WatchConnection
import pl.thelpy.core.testing.fakes.repository.FakeLearningPeriodRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.fakes.repository.FakeWatchRepository
import pl.thelpy.feature.onboarding.applock.AppLockScreenRoute
import pl.thelpy.feature.onboarding.applock.AppLockViewModel
import pl.thelpy.feature.onboarding.consents.ConsentsScreenRoute
import pl.thelpy.feature.onboarding.consents.ConsentsViewModel
import pl.thelpy.feature.onboarding.watch.WatchScreenRoute
import pl.thelpy.feature.onboarding.watch.WatchViewModel

/** T-043 Compose UI tests of P06–P08 routes with the platform parts (permission, notification settings, keyguard). */
@RunWith(AndroidJUnit4::class)
internal class SetupScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val settings = FakeSettingsRepository()
    private val notificationsToggle = hasText("Powiadomienia") and isToggleable()

    @Test
    fun watchConnectedContinuesWithNext() {
        var next = 0
        val viewModel = WatchViewModel(FakeWatchRepository(WatchConnection.Connected("Galaxy Watch8")))
        composeRule.setContent { ThelpyTheme { WatchScreenRoute(onNext = { next++ }, viewModel = viewModel) } }

        composeRule.onNodeWithText("Połączono: Galaxy Watch8").assertExists()
        composeRule.onNodeWithText("Dalej").performClick()

        assertEquals(1, next)
    }

    @Test
    fun watchCanBeSkippedWhileSearching() {
        var next = 0
        val viewModel = WatchViewModel(FakeWatchRepository())
        composeRule.setContent { ThelpyTheme { WatchScreenRoute(onNext = { next++ }, viewModel = viewModel) } }

        composeRule.onNodeWithText("Szukamy zegarka…").assertExists()
        composeRule.onNodeWithText("Pomiń na razie").performClick()

        assertEquals(1, next)
    }

    @Test
    fun watchFromTheProfileHasBackAndDoneButNoSkip() {
        // D-083: P06 opened from P29 "Połącz zegarek ponownie".
        var done = 0
        var back = 0
        val connection = FakeWatchRepository()
        val viewModel = WatchViewModel(connection)
        composeRule.setContent {
            ThelpyTheme { WatchScreenRoute(onNext = { done++ }, onBack = { back++ }, viewModel = viewModel) }
        }

        composeRule.onNodeWithText("Szukamy zegarka…").assertExists()
        composeRule.onNodeWithText("Pomiń na razie").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Wróć").performClick()
        assertEquals(1, back)

        connection.connectionFlow.value = WatchConnection.Connected("Galaxy Watch8")
        composeRule.onNodeWithText("Połączono: Galaxy Watch8").assertExists()
        composeRule.onNodeWithText("Dalej").assertDoesNotExist()
        composeRule.onNodeWithText("Gotowe").performClick()
        assertEquals(1, done)
    }

    @Test
    fun grantedPermissionTurnsNotificationsOn() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        setConsents()

        composeRule.onNode(notificationsToggle).assertIsOff().performClick()

        composeRule.onNode(notificationsToggle).assertIsOn()
        assertTrue(settings.settingsFlow.value.consents.notifications)
    }

    @Test
    fun notificationsOffInTheSystemAreExplained() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        setConsents()

        composeRule.onNode(notificationsToggle).performClick()

        composeRule.onNode(notificationsToggle).assertIsOff()
        composeRule.onNodeWithText("Powiadomienia są wyłączone", substring = true).assertExists()
        composeRule.onNodeWithText("Otwórz ustawienia").assertExists()
        assertFalse(settings.settingsFlow.value.consents.notifications)
    }

    @Test
    fun sensorDataAndCountersAreStoredAndDataSentOpens() {
        var dataSent = 0
        setConsents(onOpenDataInfo = { dataSent++ })

        composeRule.onNode(hasText("Dane z czujników") and isToggleable()).performClick()
        composeRule.onNode(hasText("Liczniki momentów na serwerze") and isToggleable()).performScrollTo().performClick()
        composeRule.onNodeWithText("Co jest wysyłane").performScrollTo().performClick()

        val consents = settings.settingsFlow.value.consents
        assertTrue(consents.sensorData)
        assertTrue(consents.momentCounters)
        assertFalse(consents.notifications)
        assertEquals(1, dataSent)
    }

    @Test
    fun phoneWithoutScreenLockIsExplained() {
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(false)
        setAppLock()

        composeRule.onNodeWithText("Telefon nie ma ustawionej blokady ekranu", substring = true).assertExists()
        composeRule.onNodeWithText("Ustaw blokadę ekranu").assertExists()
    }

    @Test
    fun phoneWithScreenLockOffersTheChoiceOnly() {
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        setAppLock()

        composeRule.onNodeWithText("Ustaw blokadę ekranu").assertDoesNotExist()
        composeRule.onNode(hasText("Odblokowanie przy otwarciu") and isToggleable()).assertIsOn().performClick()
        composeRule.waitForIdle()

        assertFalse(settings.settingsFlow.value.appLockEnabled)
    }

    private fun setConsents(onOpenDataInfo: () -> Unit = {}) {
        val viewModel = ConsentsViewModel(settings)
        composeRule.setContent {
            ThelpyTheme {
                ConsentsScreenRoute(onBack = {}, onOpenDataInfo = onOpenDataInfo, onNext = {}, viewModel = viewModel)
            }
        }
    }

    private fun setAppLock() {
        val viewModel = AppLockViewModel(settings, FakeLearningPeriodRepository())
        composeRule.setContent { ThelpyTheme { AppLockScreenRoute(onBack = {}, onFinish = {}, viewModel = viewModel) } }
    }
}
