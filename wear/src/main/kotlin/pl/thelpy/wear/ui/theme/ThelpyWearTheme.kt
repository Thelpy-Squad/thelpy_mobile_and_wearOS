package pl.thelpy.wear.ui.theme

import androidx.compose.runtime.Composable
import androidx.wear.compose.material3.MaterialTheme

/** Wear Material 3 theme of the watch app. W-011 maps the phone's accent tokens onto it. */
@Composable
internal fun ThelpyWearTheme(content: @Composable () -> Unit) {
    MaterialTheme(content = content)
}
