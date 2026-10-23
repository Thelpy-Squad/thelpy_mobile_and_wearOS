package pl.thelpy.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dagger.hilt.android.AndroidEntryPoint
import pl.thelpy.wear.ui.PlaceholderScreen
import pl.thelpy.wear.ui.theme.ThelpyWearTheme

@AndroidEntryPoint
internal class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ThelpyWearTheme {
                PlaceholderScreen()
            }
        }
    }
}
