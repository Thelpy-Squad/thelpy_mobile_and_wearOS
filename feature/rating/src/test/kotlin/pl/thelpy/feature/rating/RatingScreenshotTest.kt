package pl.thelpy.feature.rating

import androidx.compose.runtime.Composable
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.component.EmotionGroupLayout
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.testing.captureAllVariants
import pl.thelpy.feature.rating.history.RatingHistoryPreviewData
import pl.thelpy.feature.rating.history.RatingHistoryScreen
import pl.thelpy.feature.rating.history.RatingHistoryUiState

/** SPEC §5.2 states of P11–P14: `src/test/screenshots/rating_<state>_{light,dark,font2x}.png`. */
@RunWith(AndroidJUnit4::class)
class RatingScreenshotTest {
    @Test
    fun feelingsNone() = capture("rating_p11_feelings_none") { FeelingsStep(RatingPreviewData.content()) }

    @Test
    fun feelingsThreeSelected() =
        capture("rating_p11_feelings_selected") {
            FeelingsStep(RatingPreviewData.content(feelings = RatingPreviewData.threeFeelings))
        }

    @Test
    fun feelingsWrapLayout() =
        capture("rating_p11_feelings_wrap") {
            FeelingsStep(RatingPreviewData.content(feelings = RatingPreviewData.threeFeelings), EmotionGroupLayout.Wrap)
        }

    @Test
    fun faceNone() =
        capture(
            "rating_p12_face_none",
        ) { FaceStep(RatingPreviewData.content(feelings = RatingPreviewData.threeFeelings)) }

    @Test
    fun faceSelected() =
        capture("rating_p12_face_selected") {
            FaceStep(RatingPreviewData.content(feelings = RatingPreviewData.threeFeelings, face = 4))
        }

    @Test
    fun saved() =
        capture("rating_p13_saved") {
            SavedScreen(
                state = RatingPreviewData.content(feelings = RatingPreviewData.threeFeelings, face = 4, todayFace = 4),
                onEvent = {},
                onBackToToday = {},
                onOpenHistory = {},
                onHelp = {},
                onProfile = {},
            )
        }

    /** P13 with the NOTES widget: "Weź na sesję" for the day's feelings (T-051), already added. */
    @Test
    fun savedTakeToSession() =
        capture("rating_p13_saved_take_to_session") {
            val content =
                RatingPreviewData.content(feelings = RatingPreviewData.threeFeelings, face = 4, todayFace = 4)
            SavedScreen(
                state = content.copy(notesEnabled = true, feelingsInNote = RatingPreviewData.threeFeelings),
                onEvent = {},
                onBackToToday = {},
                onOpenHistory = {},
                onHelp = {},
                onProfile = {},
            )
        }

    @Test
    fun historyWeek() = capture("rating_p14_history_week") { History(RatingHistoryPreviewData.week()) }

    @Test
    fun historyMonth() = capture("rating_p14_history_month") { History(RatingHistoryPreviewData.month()) }

    @Test
    fun historyLittleData() =
        capture("rating_p14_history_little_data") { History(RatingHistoryPreviewData.littleData()) }

    @Composable
    private fun History(state: RatingHistoryUiState) {
        RatingHistoryScreen(state = state, onEvent = {}, onBack = {}, onHelp = {}, onProfile = {})
    }

    @Composable
    private fun FeelingsStep(
        state: RatingUiState,
        layout: EmotionGroupLayout = EmotionGroupLayout.Rows,
    ) {
        FeelingsScreen(
            state = state,
            onEvent = {},
            onNext = {},
            onBack = {},
            onHelp = {},
            onProfile = {},
            layout = layout,
        )
    }

    @Composable
    private fun FaceStep(state: RatingUiState) {
        FaceScreen(state = state, onEvent = {}, onBack = {}, onHelp = {}, onProfile = {})
    }

    private fun capture(
        name: String,
        content: @Composable () -> Unit,
    ) {
        captureAllVariants(name) { ThelpyTheme { content() } }
    }
}
