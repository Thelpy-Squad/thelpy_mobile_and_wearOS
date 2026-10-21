package pl.thelpy.feature.today

import android.app.Application
import android.provider.Settings
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.testing.captureAllVariants

/**
 * SPEC §5.2 P10 states (+ P20 snackbar), each light, dark and font scale 2 (T-081/T-082):
 * `src/test/screenshots/today_<state>_<variant>.png`.
 */
@RunWith(AndroidJUnit4::class)
class TodayScreenshotTest {
    @Before
    fun disableAnimations() {
        Settings.Global.putFloat(
            ApplicationProvider.getApplicationContext<Application>().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
    }

    /** No rating yet: light, dark and font scale 2. */
    @Test
    fun noRating() = captureAllVariants("today_no_rating") { Today(TodayPreviewData.noRating) }

    @Test
    fun rated() = captureAllVariants("today_rated") { Today(TodayPreviewData.rated) }

    @Test
    fun learning() = captureAllVariants("today_learning") { Today(TodayPreviewData.learning) }

    @Test
    fun singleWidget() = captureAllVariants("today_single_widget") { Today(TodayPreviewData.singleWidget) }

    @Test
    fun sessionDay() = captureAllVariants("today_session_day") { Today(TodayPreviewData.sessionDay) }

    /** P32: neutral banner, cards without actions. */
    @Test
    fun therapyEnded() = captureAllVariants("today_therapy_ended") { Today(TodayPreviewData.therapyEnded) }

    @Test
    fun error() = captureAllVariants("today_error") { Today(TodayUiState.Error) }

    /** P20: P10 with the snackbar "Zapisano moment z 14:32" + "Opisz". */
    @Test
    fun momentMarked() =
        captureAllVariants("today_moment_marked") {
            val hostState = remember { SnackbarHostState() }
            LaunchedEffect(hostState) {
                hostState.showSnackbar("Zapisano moment z 14:32", "Opisz", duration = SnackbarDuration.Indefinite)
            }
            Today(TodayPreviewData.noRating, hostState)
        }

    @Composable
    private fun Today(
        state: TodayUiState,
        hostState: SnackbarHostState = remember { SnackbarHostState() },
    ) {
        ThelpyTheme { TodayScreen(state = state, onEvent = {}, snackbarHostState = hostState) }
    }
}
