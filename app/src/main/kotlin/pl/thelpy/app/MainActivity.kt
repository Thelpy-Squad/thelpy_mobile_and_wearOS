package pl.thelpy.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint

/**
 * Single Compose root. [FragmentActivity] because BiometricPrompt needs it (SPEC §12). `singleTop`: `thelpy://` deep
 * links reach the running instance through `onNewIntent` (handled in [ThelpyApp]).
 */
@AndroidEntryPoint
internal class MainActivity : FragmentActivity() {
    private val viewModel: ThelpyAppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Before super.onCreate: swaps Theme.Thelpy.Starting for Theme.Thelpy (background token color).
        // No keep-on-screen condition: while the session is read, AppUiState.Loading paints the same background, and a
        // pre-draw condition loops forever under Robolectric's paused looper.
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            ThelpyApp(uiState = uiState)
        }
    }
}
