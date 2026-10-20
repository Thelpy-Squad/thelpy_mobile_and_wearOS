package pl.thelpy.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import dagger.hilt.android.AndroidEntryPoint

/** Single Compose root. [FragmentActivity] because BiometricPrompt needs it (SPEC §12). */
@AndroidEntryPoint
internal class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Before super.onCreate: swaps Theme.Thelpy.Starting for Theme.Thelpy (background token color).
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            ThelpyApp()
        }
    }
}
