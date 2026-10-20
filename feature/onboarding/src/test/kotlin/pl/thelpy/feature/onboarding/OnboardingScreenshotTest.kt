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
import pl.thelpy.core.testing.captureAllVariants
import pl.thelpy.feature.onboarding.beforeyoustart.BeforeYouStartScreen
import pl.thelpy.feature.onboarding.link.LinkError
import pl.thelpy.feature.onboarding.link.LinkScreen
import pl.thelpy.feature.onboarding.link.LinkUiState
import pl.thelpy.feature.onboarding.linked.DescribedWidgets
import pl.thelpy.feature.onboarding.linked.LinkedScreen
import pl.thelpy.feature.onboarding.linked.LinkedUiState
import pl.thelpy.feature.onboarding.qr.QrScanScreen
import pl.thelpy.feature.onboarding.qr.QrScanState
import pl.thelpy.feature.onboarding.welcome.WelcomeScreen

/**
 * T-031 baselines: every state SPEC §5.2 lists for P01–P05 (plus P03 connection error and P05 loading/error), each in
 * light, dark and font scale 2: `src/test/screenshots/onboarding_<screen>_<state>_<variant>.png`.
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
}
