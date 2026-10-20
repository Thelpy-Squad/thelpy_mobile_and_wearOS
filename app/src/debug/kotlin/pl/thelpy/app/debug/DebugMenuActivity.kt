package pl.thelpy.app.debug

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * Debug builds only (declared in `src/debug/AndroidManifest.xml`, own launcher entry "Thelpy · debug"): the debug menu
 * placeholder with the design system catalog (T-017). T-028 fills in the menu (scenario, latency, clock, seed, …).
 */
internal class DebugMenuActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            ThelpyTheme {
                DebugNavHost()
            }
        }
    }
}
