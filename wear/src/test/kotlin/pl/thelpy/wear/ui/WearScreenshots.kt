package pl.thelpy.wear.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.test.core.app.ApplicationProvider
import androidx.wear.compose.material3.AppScaffold
import com.github.takahirom.roborazzi.captureRoboImage
import pl.thelpy.wear.ui.theme.ThelpyWearTheme
import java.io.File

/**
 * Roborazzi on Wear round devices (W-011). The test class picks the device with `@Config(qualifiers = …)`
 * ([com.github.takahirom.roborazzi.RobolectricDeviceQualifiers.WearOSLargeRound] / `WearOSSmallRound`); [captureWear]
 * names the file `<name>_<large|small>.png` in the module's `src/test/screenshots`. No time text (it would change
 * every run); the watch is always dark, so there are no light/dark variants.
 */
internal fun captureWear(
    name: String,
    content: @Composable () -> Unit,
) {
    captureRoboImage(filePath = wearScreenshotPath(name)) { WearScreenshotFrame(content) }
}

/** `<outputDir>/<name>_<large|small>.png` for the current device qualifiers. */
internal fun wearScreenshotPath(name: String): String {
    require(name.isNotBlank() && name.none { it == '/' || it == '\\' }) { "Invalid screenshot name: $name" }
    return File(outputDir(), "${name}_${deviceName()}.png").path
}

/** The app theme and scaffold of the screenshots, without the time text. */
@Composable
internal fun WearScreenshotFrame(content: @Composable () -> Unit) {
    ThelpyWearTheme {
        AppScaffold(timeText = {}) { content() }
    }
}

private fun outputDir(): String =
    System.getProperty("roborazzi.output.dir")?.takeIf { it.isNotBlank() } ?: "src/test/screenshots"

/** `large` for the 227 dp round device (Galaxy Watch 8 46 mm class), `small` for 192 dp. */
private fun deviceName(): String {
    val widthDp =
        ApplicationProvider
            .getApplicationContext<Context>()
            .resources.configuration.screenWidthDp
    return if (widthDp >= LARGE_MIN_WIDTH_DP) "large" else "small"
}

private const val LARGE_MIN_WIDTH_DP = 210
