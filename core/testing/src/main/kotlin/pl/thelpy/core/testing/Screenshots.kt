package pl.thelpy.core.testing

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziComposeOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.fontScale
import com.github.takahirom.roborazzi.size
import com.github.takahirom.roborazzi.uiMode
import java.io.File

/**
 * Roborazzi helpers (T-008). Each call renders [content] in a fresh activity and records/compares
 * `<roborazzi outputDir>/<name>_<variant>.png` (outputDir = the module's `src/test/screenshots`).
 *
 * The helpers do not apply a theme: wrap [content] in `ThelpyTheme` (it follows `isSystemInDarkTheme()`, which the
 * dark variant switches through the `night` resource qualifier). Every capture sets size, dark mode and font scale
 * explicitly, so the order of calls in a test does not matter.
 *
 * Run from a test class annotated `@RunWith(AndroidJUnit4::class)` (Robolectric); the shared
 * `robolectric.properties` of this module already sets `graphicsMode=NATIVE`.
 */
public object Screenshots {
    /** Phone frame of SPEC §5. */
    public const val PHONE_WIDTH_DP: Int = 412
    public const val PHONE_HEIGHT_DP: Int = 915

    /** Font scale of the large-text variant (CLAUDE.md: previews at fontScale 2f). */
    public const val LARGE_FONT_SCALE: Float = 2f

    internal const val DEFAULT_OUTPUT_DIR = "src/test/screenshots"
    private const val OUTPUT_DIR_PROPERTY = "roborazzi.output.dir"

    /** Directory the helpers write to; set by the Roborazzi Gradle plugin, relative fallback for IDE runs. */
    public val outputDir: String
        get() = System.getProperty(OUTPUT_DIR_PROPERTY)?.takeIf { it.isNotBlank() } ?: DEFAULT_OUTPUT_DIR

    internal fun filePath(
        name: String,
        variant: ScreenshotVariant,
    ): String {
        require(name.isNotBlank() && name.none { it == '/' || it == '\\' }) { "Invalid screenshot name: $name" }
        return File(outputDir, "${name}_${variant.suffix}.png").path
    }
}

/** The three variants every component/screen state is recorded in (CLAUDE.md "Compose"). */
public enum class ScreenshotVariant(
    internal val suffix: String,
    internal val dark: Boolean,
    internal val fontScale: Float,
) {
    Light("light", dark = false, fontScale = 1f),
    Dark("dark", dark = true, fontScale = 1f),
    Font2x("font2x", dark = false, fontScale = Screenshots.LARGE_FONT_SCALE),
}

/** Captures [content] in one [variant] at [widthDp]×[heightDp] (default: phone frame). */
@OptIn(ExperimentalRoborazziApi::class)
public fun captureVariant(
    name: String,
    variant: ScreenshotVariant,
    widthDp: Int = Screenshots.PHONE_WIDTH_DP,
    heightDp: Int = Screenshots.PHONE_HEIGHT_DP,
    content: @Composable () -> Unit,
) {
    captureRoboImage(
        filePath = Screenshots.filePath(name, variant),
        roborazziComposeOptions =
            RoborazziComposeOptions {
                size(widthDp = widthDp, heightDp = heightDp)
                uiMode(if (variant.dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
                fontScale(variant.fontScale)
            },
        content = content,
    )
}

/** `<name>_light.png`. */
public fun captureLight(
    name: String,
    widthDp: Int = Screenshots.PHONE_WIDTH_DP,
    heightDp: Int = Screenshots.PHONE_HEIGHT_DP,
    content: @Composable () -> Unit,
) {
    captureVariant(name, ScreenshotVariant.Light, widthDp, heightDp, content)
}

/** `<name>_dark.png` (night qualifier). */
public fun captureDark(
    name: String,
    widthDp: Int = Screenshots.PHONE_WIDTH_DP,
    heightDp: Int = Screenshots.PHONE_HEIGHT_DP,
    content: @Composable () -> Unit,
) {
    captureVariant(name, ScreenshotVariant.Dark, widthDp, heightDp, content)
}

/** `<name>_font2x.png` (light, font scale 2). */
public fun captureFont2x(
    name: String,
    widthDp: Int = Screenshots.PHONE_WIDTH_DP,
    heightDp: Int = Screenshots.PHONE_HEIGHT_DP,
    content: @Composable () -> Unit,
) {
    captureVariant(name, ScreenshotVariant.Font2x, widthDp, heightDp, content)
}

/** All three variants: light, dark, font2x. */
public fun captureAllVariants(
    name: String,
    widthDp: Int = Screenshots.PHONE_WIDTH_DP,
    heightDp: Int = Screenshots.PHONE_HEIGHT_DP,
    content: @Composable () -> Unit,
) {
    ScreenshotVariant.entries.forEach { variant -> captureVariant(name, variant, widthDp, heightDp, content) }
}
