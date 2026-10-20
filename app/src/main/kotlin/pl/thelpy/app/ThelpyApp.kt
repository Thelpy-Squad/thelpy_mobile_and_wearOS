package pl.thelpy.app

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview

/**
 * Root of the UI, hosted by [MainActivity]. ThelpyTheme wraps this in T-012; real navigation arrives in T-030.
 * Until then the window background (Theme.Thelpy, `background` token) shows through the placeholder.
 */
@Composable
internal fun ThelpyApp(modifier: Modifier = Modifier) {
    ThelpyNavHost(modifier = modifier.fillMaxSize())
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ThelpyAppPreview() {
    ThelpyApp()
}
