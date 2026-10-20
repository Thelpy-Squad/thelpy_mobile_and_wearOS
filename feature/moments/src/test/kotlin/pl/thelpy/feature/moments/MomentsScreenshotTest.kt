package pl.thelpy.feature.moments

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.testing.captureAllVariants
import pl.thelpy.feature.moments.describe.DescribeMomentPreviewData
import pl.thelpy.feature.moments.describe.DescribeMomentScreen
import pl.thelpy.feature.moments.describe.DescribeMomentUiState
import pl.thelpy.feature.moments.list.MomentListPreviewData
import pl.thelpy.feature.moments.list.MomentListScreen
import pl.thelpy.feature.moments.list.MomentListUiState

/** Roborazzi baselines for the states of SPEC §5.2: P16 (empty, filled) and P17 (list, empty, learning banner). */
@RunWith(AndroidJUnit4::class)
class MomentsScreenshotTest {
    @Test
    fun p16_describe_empty() = describe("p16_describe_empty", DescribeMomentPreviewData.empty)

    @Test
    fun p16_describe_filled() = describe("p16_describe_filled", DescribeMomentPreviewData.filled)

    @Test
    fun p17_moments_list() = list("p17_moments_list", MomentListPreviewData.list)

    @Test
    fun p17_moments_empty() = list("p17_moments_empty", MomentListPreviewData.empty)

    @Test
    fun p17_moments_learning() = list("p17_moments_learning", MomentListPreviewData.learning)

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
                onBack = {},
                onOpenSettings = {},
                onOpenHelp = {},
                onOpenProfile = {},
            )
        }
    }
}
