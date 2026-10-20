package pl.thelpy.app

import android.app.Application
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.core.designsystem.theme.DarkThelpyColors
import pl.thelpy.core.designsystem.theme.LightThelpyColors

/** The XML splash/window color `thelpy_background` (D-011) must equal the `background` token (T-011). */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class WindowBackgroundColorTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun light_matchesToken() {
        assertEquals(LightThelpyColors.background.toArgb(), context.getColor(R.color.thelpy_background))
    }

    @Test
    @Config(qualifiers = "night")
    fun dark_matchesToken() {
        assertEquals(DarkThelpyColors.background.toArgb(), context.getColor(R.color.thelpy_background))
    }
}
