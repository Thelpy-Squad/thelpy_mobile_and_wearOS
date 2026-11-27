package pl.thelpy.feature.onboarding

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.Consents
import pl.thelpy.core.testing.captureAllVariants
import pl.thelpy.feature.onboarding.applock.AppLockScreen
import pl.thelpy.feature.onboarding.applock.AppLockUiState
import pl.thelpy.feature.onboarding.beforeyoustart.BeforeYouStartScreen
import pl.thelpy.feature.onboarding.consents.ConsentsScreen
import pl.thelpy.feature.onboarding.consents.ConsentsUiState
import pl.thelpy.feature.onboarding.learning.LearningScreen
import pl.thelpy.feature.onboarding.learning.LearningUiState
import pl.thelpy.feature.onboarding.link.LinkError
import pl.thelpy.feature.onboarding.link.LinkScreen
import pl.thelpy.feature.onboarding.link.LinkUiState
import pl.thelpy.feature.onboarding.linked.DescribedWidgets
import pl.thelpy.feature.onboarding.linked.LinkedScreen
import pl.thelpy.feature.onboarding.linked.LinkedUiState
import pl.thelpy.feature.onboarding.qr.QrScanScreen
import pl.thelpy.feature.onboarding.qr.QrScanState
import pl.thelpy.feature.onboarding.watch.WatchScreen
import pl.thelpy.feature.onboarding.watch.WatchUiState
import pl.thelpy.feature.onboarding.welcome.WelcomeScreen

/**
 * T-031/T-043 baselines: every state SPEC §5.2 lists for P01–P09 (plus P03 connection error, P05 loading/error, P07
 * blocked notifications, P08 off, P09 without a watch), each in light, dark and font scale 2:
 * `src/test/screenshots/onboarding_<screen>_<state>_<variant>.png`.
 */
@RunWith(AndroidJUnit4::class)
internal class OnboardingScreenshotTest {
    /** Reduced motion: a loading button draws a static arc, so captures can idle (D-022). */
    @Before
    fun disableAnimations() {
        Settings.Global.putFloat(
            ApplicationProvider.getApplicationContext<Application>().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
    }

    @Test
    fun p01Welcome() = capture("onboarding_p01_welcome_default") { WelcomeScreen(onStart = {}) }

    @Test
    fun p02Unchecked() = capture("onboarding_p02_before_you_start_unchecked") { BeforeYouStart(understood = false) }

    @Test
    fun p02Checked() = capture("onboarding_p02_before_you_start_checked") { BeforeYouStart(understood = true) }

    @Test
    fun p03Empty() = capture("onboarding_p03_link_empty") { Link(LinkUiState.Editing(code = "")) }

    @Test
    fun p03Filled() = capture("onboarding_p03_link_filled") { Link(LinkUiState.Editing(code = "K7M4QX")) }

    @Test
    fun p03Invalid() =
        capture("onboarding_p03_link_invalid") { Link(LinkUiState.Editing("ABC123", LinkError.InvalidCode)) }

    @Test
    fun p03Expired() =
        capture("onboarding_p03_link_expired") { Link(LinkUiState.Editing("EXP123", LinkError.ExpiredCode)) }

    @Test
    fun p03Loading() = capture("onboarding_p03_link_loading") { Link(LinkUiState.Linking(code = "K7M4QX")) }

    @Test
    fun p03ConnectionError() =
        capture("onboarding_p03_link_connection_error") { Link(LinkUiState.Editing("K7M4QX", LinkError.Connection)) }

    @Test
    fun p03SessionExpired() =
        capture("onboarding_p03_link_session_expired") {
            LinkScreen(
                state = LinkUiState.Editing(code = "", sessionExpired = true),
                onEvent = {},
                onBack = null,
                onScanQr = {},
            )
        }

    @Test
    fun p03AccountDeleted() =
        capture("onboarding_p03_link_account_deleted") {
            LinkScreen(
                state = LinkUiState.Editing(code = "", sessionExpired = true),
                onEvent = {},
                onBack = null,
                onScanQr = {},
                accountDeleted = true,
            )
        }

    @Test
    fun p04Scanning() = capture("onboarding_p04_qr_scanning") { QrScan(QrScanState.Scanning) }

    @Test
    fun p04PermissionDenied() = capture("onboarding_p04_qr_permission_denied") { QrScan(QrScanState.PermissionDenied) }

    @Test
    fun p05Default() =
        capture("onboarding_p05_linked_default") {
            Linked(LinkedUiState.Content(therapistName = "Marta Wiśniewska", widgets = DescribedWidgets.toList()))
        }

    @Test
    fun p05Loading() = capture("onboarding_p05_linked_loading") { Linked(LinkedUiState.Loading) }

    @Test
    fun p05Error() = capture("onboarding_p05_linked_error") { Linked(LinkedUiState.Error) }

    @Test
    fun p06Searching() = capture("onboarding_p06_watch_searching") { Watch(WatchUiState.Searching) }

    @Test
    fun p06Connected() = capture("onboarding_p06_watch_connected") { Watch(WatchUiState.Connected("Galaxy Watch8")) }

    @Test
    fun p06NotFound() = capture("onboarding_p06_watch_not_found") { Watch(WatchUiState.NotFound) }

    @Test
    fun p06FromProfileSearching() =
        capture("onboarding_p06_watch_from_profile_searching") { Watch(WatchUiState.Searching, fromProfile = true) }

    @Test
    fun p06FromProfileNotFound() =
        capture("onboarding_p06_watch_from_profile_not_found") { Watch(WatchUiState.NotFound, fromProfile = true) }

    @Test
    fun p07Default() = capture("onboarding_p07_consents_default") { ConsentScreen(ConsentsUiState.Content(Consents())) }

    @Test
    fun p07AllOn() =
        capture("onboarding_p07_consents_all_on") {
            ConsentScreen(
                ConsentsUiState.Content(Consents(notifications = true, sensorData = true, momentCounters = true)),
            )
        }

    @Test
    fun p07NotificationsBlocked() =
        capture("onboarding_p07_consents_notifications_blocked") {
            ConsentScreen(ConsentsUiState.Content(Consents(sensorData = true), notificationsBlocked = true))
        }

    @Test
    fun p08Choose() = capture("onboarding_p08_app_lock_choose") { AppLock(AppLockUiState.Content(enabled = true)) }

    @Test
    fun p08Off() = capture("onboarding_p08_app_lock_off") { AppLock(AppLockUiState.Content(enabled = false)) }

    @Test
    fun p08SetDeviceLock() =
        capture("onboarding_p08_app_lock_set_device_lock") {
            AppLock(AppLockUiState.Content(enabled = true, deviceLockSet = false))
        }

    @Test
    fun p09Default() =
        capture("onboarding_p09_learning_default") {
            LearningScreen(state = LearningUiState.Content(learningDays = 7, watchReady = true), onEvent = {})
        }

    @Test
    fun p09NoWatch() =
        capture("onboarding_p09_learning_no_watch") {
            LearningScreen(state = LearningUiState.Content(learningDays = 7, watchReady = false), onEvent = {})
        }

    private fun capture(
        name: String,
        content: @Composable () -> Unit,
    ) {
        captureAllVariants(name) { ThelpyTheme { content() } }
    }

    @Composable
    private fun BeforeYouStart(understood: Boolean) {
        BeforeYouStartScreen(
            understood = understood,
            onUnderstoodChange = {},
            onBack = {},
            onOpenHelp = {},
            onNext = {},
        )
    }

    @Composable
    private fun Link(state: LinkUiState) {
        LinkScreen(state = state, onEvent = {}, onBack = {}, onScanQr = {})
    }

    @Composable
    private fun QrScan(state: QrScanState) {
        QrScanScreen(state = state, onBack = {}, onEnterCode = {}, onOpenSettings = {})
    }

    @Composable
    private fun Linked(state: LinkedUiState) {
        LinkedScreen(state = state, onEvent = {}, onNext = {})
    }

    @Composable
    private fun Watch(
        state: WatchUiState,
        fromProfile: Boolean = false,
    ) {
        WatchScreen(state = state, onEvent = {}, onNext = {}, onBack = if (fromProfile) ({}) else null)
    }

    @Composable
    private fun ConsentScreen(state: ConsentsUiState) {
        ConsentsScreen(
            state = state,
            onEvent = {},
            onNotificationsChange = {},
            onOpenNotificationSettings = {},
            onOpenDataInfo = {},
            onBack = {},
            onNext = {},
        )
    }

    @Composable
    private fun AppLock(state: AppLockUiState) {
        AppLockScreen(state = state, onEvent = {}, onOpenSecuritySettings = {}, onBack = {}, onNext = {})
    }
}
