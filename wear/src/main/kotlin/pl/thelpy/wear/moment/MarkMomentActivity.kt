package pl.thelpy.wear.moment

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import pl.thelpy.wear.ui.theme.ThelpyWearTheme

/**
 * Opened by the "Oznacz moment" tile ([MarkMomentTileService], through a PendingIntent of this app, so it is not
 * exported). Translucent, no chrome: marks one moment as soon as it starts ([MarkMomentViewModel]: send → haptic),
 * shows "Zapisano moment" briefly and finishes, back to the tile.
 */
@AndroidEntryPoint
internal class MarkMomentActivity : ComponentActivity() {
    private val viewModel: MarkMomentViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ThelpyWearTheme {
                val state by viewModel.state.collectAsState()
                MarkMomentScreen(state = state)
            }
        }
        lifecycleScope.launch {
            viewModel.effects.collect { effect ->
                when (effect) {
                    MarkMomentEffect.Finish -> finish()
                }
            }
        }
    }
}
