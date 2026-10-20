package pl.thelpy.core.designsystem.theme

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.testing.captureAllVariants

/** "Tokens" sheet baselines (T-011/T-012): `src/test/screenshots/tokens_sheet_{light,dark,font2x}.png`. */
@RunWith(AndroidJUnit4::class)
class TokensSheetScreenshotTest {
    @Test
    fun tokensSheet() {
        captureAllVariants("tokens_sheet", heightDp = SHEET_HEIGHT_DP) {
            ThelpyTheme { TokensSheet(Modifier.fillMaxSize()) }
        }
    }

    private companion object {
        /** Tall enough for the whole sheet at font scale 1. */
        const val SHEET_HEIGHT_DP = 1600
    }
}
