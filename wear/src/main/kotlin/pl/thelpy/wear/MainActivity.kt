package pl.thelpy.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dagger.hilt.android.AndroidEntryPoint
import pl.thelpy.wear.ui.DebugTools
import pl.thelpy.wear.ui.ThelpyWearApp
import pl.thelpy.wear.ui.theme.ThelpyWearTheme
import java.util.Optional
import javax.inject.Inject

/**
 * Launcher activity (W-011): the status screen and the permissions screen ([ThelpyWearApp]); their view models come
 * from this Hilt activity. Every start of the status screen counts as "the app opens" (brief §4).
 */
@AndroidEntryPoint
internal class MainActivity : ComponentActivity() {
    /** Present only in debug builds. */
    @Inject lateinit var debugTools: Optional<DebugTools>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ThelpyWearTheme {
                ThelpyWearApp(debugTools = debugTools.orElse(null))
            }
        }
    }
}
