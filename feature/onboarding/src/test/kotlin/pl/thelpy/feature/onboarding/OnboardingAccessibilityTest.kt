package pl.thelpy.feature.onboarding

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.core.model.Consents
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

/** T-081 for P01–P09: every state at font scale 1 and 2, plus the semantics fixed in the accessibility pass. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w412dp-h3000dp")
internal class OnboardingAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val linked = LinkedUiState.Content(therapistName = "Marta Wiśniewska", widgets = DescribedWidgets.toList())

    private val states: Map<String, @Composable () -> Unit> =
        mapOf(
            "P01" to { WelcomeScreen(onStart = {}) },
            "P02 unchecked" to { BeforeYouStart(understood = false) },
            "P02 checked" to { BeforeYouStart(understood = true) },
            "P03 empty" to { Link(LinkUiState.Editing(code = "")) },
            "P03 filled" to { Link(LinkUiState.Editing(code = "K7M4QX")) },
            "P03 invalid" to { Link(LinkUiState.Editing("ABC123", LinkError.InvalidCode)) },
            "P03 expired" to { Link(LinkUiState.Editing("EXP123", LinkError.ExpiredCode)) },
            "P03 loading" to { Link(LinkUiState.Linking(code = "K7M4QX")) },
            "P03 connection error" to { Link(LinkUiState.Editing("K7M4QX", LinkError.Connection)) },
            "P03 rate limited" to { Link(LinkUiState.Editing("K7M4QX", LinkError.RateLimited)) },
            "P03 session expired" to { Link(LinkUiState.Editing(code = "", sessionExpired = true), back = false) },
            "P03 account deleted" to {
                Link(LinkUiState.Editing(code = "", sessionExpired = true), back = false, accountDeleted = true)
            },
            "P04 scanning" to { QrScan(QrScanState.Scanning) },
            "P04 denied" to { QrScan(QrScanState.PermissionDenied) },
            "P05" to { Linked(linked) },
            "P05 loading" to { Linked(LinkedUiState.Loading) },
            "P05 error" to { Linked(LinkedUiState.Error) },
            "P06 searching" to { Watch(WatchUiState.Searching) },
            "P06 connected" to { Watch(WatchUiState.Connected("Galaxy Watch8")) },
            "P06 not found" to { Watch(WatchUiState.NotFound) },
            "P07 default" to { Consent(ConsentsUiState.Content(Consents())) },
            "P07 blocked" to { Consent(ConsentsUiState.Content(Consents(), notificationsBlocked = true)) },
            "P08 choose" to { AppLock(AppLockUiState.Content(enabled = true)) },
            "P08 no device lock" to { AppLock(AppLockUiState.Content(enabled = true, deviceLockSet = false)) },
            "P09" to { Learning(watchReady = true) },
            "P09 no watch" to { Learning(watchReady = false) },
        )

    /** Reduced motion: a loading button draws a static arc, so the rule can idle (D-022). */
    @Before
    fun disableAnimations() {
        Settings.Global.putFloat(
            ApplicationProvider.getApplicationContext<Application>().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
    }

    @Test
    fun everyStateIsAccessible() = checkAllStates(fontScale = 1f)

    @Test
    fun everyStateIsAccessibleAtFontScale2() = checkAllStates(fontScale = LARGE_FONT_SCALE)

    @Test
    fun messagesThatAppearOnTheScreenAreAnnounced() {
        val switcher = ScreenSwitcher(composeRule, fontScale = 1f)
        val announced =
            mapOf<String, @Composable () -> Unit>(
                "Nie udało się połączyć" to { Link(LinkUiState.Editing("K7M4QX", LinkError.Connection)) },
                "Bez dostępu do aparatu" to { QrScan(QrScanState.PermissionDenied) },
                "Nie udało się pobrać ustawień" to { Linked(LinkedUiState.Error) },
                "Szukamy zegarka" to { Watch(WatchUiState.Searching) },
                "Nie widzimy zegarka" to { Watch(WatchUiState.NotFound) },
                "Powiadomienia są wyłączone" to {
                    Consent(ConsentsUiState.Content(Consents(), notificationsBlocked = true))
                },
                "Telefon nie ma ustawionej blokady" to {
                    AppLock(AppLockUiState.Content(enabled = true, deviceLockSet = false))
                },
            )
        announced.forEach { (message, content) ->
            switcher.show(content)
            composeRule.onNode(hasLiveRegion and hasText(message, substring = true)).assertExists()
        }
    }

    @Test
    fun watchStepsAreOneStopEachUnderAHeading() {
        ScreenSwitcher(composeRule, fontScale = 1f).show { Watch(WatchUiState.Searching) }

        composeRule.onNode(hasText("Jak połączyć") and isHeading).assertExists()
        composeRule
            .onNode(hasText("1") and hasText("Sparuj zegarek z telefonem w aplikacji Galaxy Wearable."))
            .assertExists()
        composeRule.onNodeWithText("Pomiń na razie").assertHasClickAction()
    }

    @Test
    fun linkedWidgetsAreOneStopEach() {
        ScreenSwitcher(composeRule, fontScale = 1f).show { Linked(linked) }

        composeRule.onNode(hasText("Połączono z: Marta Wiśniewska") and isHeading).assertExists()
        composeRule.onNode(hasText("Momenty") and hasText("Zegarek zauważa", substring = true)).assertExists()
    }

    private fun checkAllStates(fontScale: Float) {
        val switcher = ScreenSwitcher(composeRule, fontScale)
        states.forEach { (name, content) ->
            switcher.show(content)
            composeRule.assertScreenAccessible("$name @ $fontScale")
        }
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
    private fun Link(
        state: LinkUiState,
        back: Boolean = true,
        accountDeleted: Boolean = false,
    ) {
        LinkScreen(
            state = state,
            onEvent = {},
            onBack = if (back) ({}) else null,
            onScanQr = {},
            accountDeleted = accountDeleted,
        )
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
    private fun Watch(state: WatchUiState) {
        WatchScreen(state = state, onEvent = {}, onNext = {})
    }

    @Composable
    private fun Consent(state: ConsentsUiState) {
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

    @Composable
    private fun Learning(watchReady: Boolean) {
        LearningScreen(state = LearningUiState.Content(learningDays = 7, watchReady = watchReady), onEvent = {})
    }
}
