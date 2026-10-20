package pl.thelpy.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import dagger.hilt.android.AndroidEntryPoint

/** Single Compose root. [FragmentActivity] because BiometricPrompt needs it (SPEC §12). */
@AndroidEntryPoint
internal class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            // App shell and navigation arrive in T-009/T-030.
        }
    }
}
