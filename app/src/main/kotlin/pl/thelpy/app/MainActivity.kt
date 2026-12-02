package pl.thelpy.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import pl.thelpy.app.demo.DemoData
import pl.thelpy.app.lock.AppLockEffect
import pl.thelpy.app.lock.AppLockEvent
import pl.thelpy.app.lock.AppLockViewModel
import pl.thelpy.app.lock.AuthResult
import pl.thelpy.app.lock.DeviceAuthenticator
import pl.thelpy.core.data.sync.LiveUpdates
import pl.thelpy.core.designsystem.component.LocalSecureScreens
import java.util.Optional
import javax.inject.Inject

/**
 * Single Compose root. [FragmentActivity] because BiometricPrompt needs it (SPEC §12). `singleTop`: `thelpy://` deep
 * links reach the running instance through `onNewIntent` (handled in [ThelpyApp]).
 *
 * App lock (T-071): the lifecycle callbacks feed [AppLockViewModel]; the prompt is created here in `onCreate` (as
 * `BiometricPrompt` requires) and shown when the view model asks for it.
 */
@AndroidEntryPoint
internal class MainActivity : FragmentActivity() {
    private val viewModel: ThelpyAppViewModel by viewModels()
    private val lockViewModel: AppLockViewModel by viewModels()

    @Inject
    lateinit var authenticator: DeviceAuthenticator

    @Inject
    lateinit var liveUpdates: LiveUpdates

    /** Sample data, bound only in the demo build (D-103). */
    @Inject
    lateinit var demoData: Optional<DemoData>

    override fun onCreate(savedInstanceState: Bundle?) {
        // Before super.onCreate: swaps Theme.Thelpy.Starting for Theme.Thelpy (background token color).
        // No keep-on-screen condition: while the session is read, AppUiState.Loading paints the same background, and a
        // pre-draw condition loops forever under Robolectric's paused looper.
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val onAuthResult = { result: AuthResult -> lockViewModel.onEvent(AppLockEvent.AuthFinished(result)) }
        val prompt = authenticator.createPrompt(this, onAuthResult)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                lockViewModel.effects.collect { effect ->
                    when (effect) {
                        AppLockEffect.ShowPrompt -> prompt.show()
                    }
                }
            }
        }
        // The therapist's changes arrive while the app is visible (D-099); the stream closes in the background.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { liveUpdates.listen() }
        }
        demoData.ifPresent { demo -> lifecycleScope.launch { demo.seedOnce() } }
        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val lockState by lockViewModel.uiState.collectAsStateWithLifecycle()
            // The demo build can be screen-recorded (D-103); every other build keeps FLAG_SECURE on private screens.
            CompositionLocalProvider(LocalSecureScreens provides !BuildConfig.SCREEN_RECORDING) {
                ThelpyApp(uiState = uiState, lockState = lockState, onLockEvent = lockViewModel::onEvent)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        lockViewModel.onEvent(AppLockEvent.HostStarted)
    }

    override fun onResume() {
        super.onResume()
        lockViewModel.onEvent(AppLockEvent.HostResumed)
    }

    override fun onPause() {
        lockViewModel.onEvent(AppLockEvent.HostPaused)
        super.onPause()
    }

    override fun onStop() {
        lockViewModel.onEvent(AppLockEvent.HostStopped)
        super.onStop()
    }
}
