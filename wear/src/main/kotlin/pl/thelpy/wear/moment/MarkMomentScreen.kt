package pl.thelpy.wear.moment

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.wear.compose.material3.ConfirmationDialogDefaults
import androidx.wear.compose.material3.SuccessConfirmationDialogContent
import androidx.wear.compose.material3.confirmationDialogCurvedText
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import androidx.wear.compose.ui.tooling.preview.WearPreviewFontScales
import pl.thelpy.wear.R
import pl.thelpy.wear.ui.theme.ThelpyWearTheme

/**
 * The only UI of [MarkMomentActivity]: nothing while the mark is stored, then the Wear success confirmation with the
 * curved text "Zapisano moment" (read by TalkBack: curved text carries it as its content description).
 */
@Composable
internal fun MarkMomentScreen(
    state: MarkMomentUiState,
    modifier: Modifier = Modifier,
) {
    when (state) {
        MarkMomentUiState.Saving -> {
            Box(modifier = modifier.fillMaxSize())
        }

        MarkMomentUiState.Saved -> {
            val saved = stringResource(R.string.mark_moment_saved)
            val style = ConfirmationDialogDefaults.curvedTextStyle
            SuccessConfirmationDialogContent(
                curvedText = { confirmationDialogCurvedText(saved, style) },
                modifier = modifier,
            )
        }
    }
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun MarkMomentSavedPreview() {
    ThelpyWearTheme {
        MarkMomentScreen(state = MarkMomentUiState.Saved)
    }
}
