package pl.thelpy.app.debug

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dagger.hilt.android.AndroidEntryPoint
import pl.thelpy.app.debug.daychart.DayChartRoute
import pl.thelpy.app.debug.daychart.DayChartViewModel
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * Debug builds only (declared in `src/debug/AndroidManifest.xml`, own launcher entry "Thelpy · debug"): the debug menu
 * (T-028) with the design system catalog (T-017). Release builds contain neither (tested).
 */
@AndroidEntryPoint
internal class DebugMenuActivity : ComponentActivity() {
    private val viewModel: DebugMenuViewModel by viewModels()
    private val dayChartViewModel: DayChartViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            ThelpyTheme {
                DebugNavHost(
                    menu = { onOpenCatalog, onOpenDayChart ->
                        DebugMenuRoute(viewModel, onOpenCatalog, onOpenDayChart = onOpenDayChart)
                    },
                    dayChart = { onBack -> DayChartRoute(dayChartViewModel, onBack) },
                )
            }
        }
    }
}
