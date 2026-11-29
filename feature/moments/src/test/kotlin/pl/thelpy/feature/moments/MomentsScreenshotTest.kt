package pl.thelpy.feature.moments

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.testing.captureAllVariants
import pl.thelpy.core.testing.captureLight
import pl.thelpy.feature.moments.describe.DescribeMomentPreviewData
import pl.thelpy.feature.moments.describe.DescribeMomentScreen
import pl.thelpy.feature.moments.describe.DescribeMomentUiState
import pl.thelpy.feature.moments.detail.MomentDetailPreviewData
import pl.thelpy.feature.moments.detail.MomentDetailScreen
import pl.thelpy.feature.moments.detail.MomentDetailUiState
import pl.thelpy.feature.moments.list.MomentListPreviewData
import pl.thelpy.feature.moments.list.MomentListScreen
import pl.thelpy.feature.moments.list.MomentListUiState
import pl.thelpy.feature.moments.settings.MomentSettingsPreviewData
import pl.thelpy.feature.moments.settings.MomentSettingsScreen
import pl.thelpy.feature.moments.settings.MomentSettingsUiState
import pl.thelpy.feature.moments.survey.SurveyPreviewData
import pl.thelpy.feature.moments.survey.SurveyScreen

/**
 * Roborazzi baselines for the states of SPEC §5.2: P16 (empty, filled), P17 (list, empty, learning banner), P18
 * (described, not described) and P19 (default, plus the patient's own choices).
 */
@RunWith(AndroidJUnit4::class)
class MomentsScreenshotTest {
    @Test
    fun p16_describe_empty() = describe("p16_describe_empty", DescribeMomentPreviewData.empty)

    @Test
    fun p16_describe_filled() = describe("p16_describe_filled", DescribeMomentPreviewData.filled)

    /** Arousal field test, light only: the sliders in P16 before anything is chosen. */
    @Test
    fun p16_describe_sliders() =
        captureLight("p16_describe_sliders") {
            ThelpyTheme {
                DescribeMomentScreen(
                    state = DescribeMomentPreviewData.withSliders,
                    onEvent = {},
                    onBack = {},
                    onOpenHelp = {},
                    onOpenProfile = {},
                )
            }
        }

    /** Arousal field test, light only: the random survey before anything is chosen. */
    @Test
    fun survey_empty() =
        captureLight("survey_empty") {
            ThelpyTheme { SurveyScreen(state = SurveyPreviewData.empty, onEvent = {}) }
        }

    @Test
    fun p17_moments_list() = list("p17_moments_list", MomentListPreviewData.list)

    @Test
    fun p17_moments_empty() = list("p17_moments_empty", MomentListPreviewData.empty)

    @Test
    fun p17_moments_learning() = list("p17_moments_learning", MomentListPreviewData.learning)

    @Test
    fun p18_detail_described() = detail("p18_detail_described", MomentDetailPreviewData.described)

    @Test
    fun p18_detail_not_described() = detail("p18_detail_not_described", MomentDetailPreviewData.notDescribed)

    @Test
    fun p18_detail_movement() = detail("p18_detail_movement", MomentDetailPreviewData.describedWithMovement)

    @Test
    fun p16_describe_therapy_ended() = describe("p16_describe_therapy_ended", DescribeMomentPreviewData.readOnly)

    @Test
    fun p18_detail_therapy_ended() = detail("p18_detail_therapy_ended", MomentDetailPreviewData.readOnly)

    @Test
    fun p19_settings_default() = settings("p19_settings_default", MomentSettingsPreviewData.default)

    @Test
    fun p19_settings_customized() = settings("p19_settings_customized", MomentSettingsPreviewData.customized)

    private fun detail(
        name: String,
        state: MomentDetailUiState,
    ) = captureAllVariants(name) {
        ThelpyTheme {
            MomentDetailScreen(state = state, onEvent = {}, onBack = {}, onOpenHelp = {}, onOpenProfile = {})
        }
    }

    private fun settings(
        name: String,
        state: MomentSettingsUiState,
    ) = captureAllVariants(name) {
        ThelpyTheme {
            MomentSettingsScreen(state = state, onEvent = {}, onBack = {}, onOpenHelp = {}, onOpenProfile = {})
        }
    }

    private fun describe(
        name: String,
        state: DescribeMomentUiState,
    ) = captureAllVariants(name) {
        ThelpyTheme {
            DescribeMomentScreen(state = state, onEvent = {}, onBack = {}, onOpenHelp = {}, onOpenProfile = {})
        }
    }

    private fun list(
        name: String,
        state: MomentListUiState,
    ) = captureAllVariants(name) {
        ThelpyTheme {
            MomentListScreen(
                state = state,
                onEvent = {},
                onOpenSettings = {},
            )
        }
    }
}
