package pl.thelpy.app.debug

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import pl.thelpy.app.debug.catalog.CatalogEntryScreen
import pl.thelpy.app.debug.catalog.CatalogScreen
import pl.thelpy.core.designsystem.catalog.ThelpyCatalog

/** Debug menu (T-028). */
@Serializable
internal data object DebugMenuRoute

/** Design system catalog: list of components (T-017). */
@Serializable
internal data object CatalogRoute

/** "Wykres dnia" (arousal field test): the day chart, opened from the "Model" section. */
@Serializable
internal data object DayChartDestination

/** One catalog page, [id] = `CatalogEntry.id`. */
@Serializable
internal data class CatalogEntryRoute(
    val id: String,
)

/**
 * Navigation of [DebugMenuActivity]: [menu] (gets "open catalog" and "open day chart") → catalog → component page, and
 * menu → [dayChart] (back pops it).
 */
@Composable
internal fun DebugNavHost(
    menu: @Composable (onOpenCatalog: () -> Unit, onOpenDayChart: () -> Unit) -> Unit,
    dayChart: @Composable (onBack: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    NavHost(navController = navController, startDestination = DebugMenuRoute, modifier = modifier) {
        composable<DebugMenuRoute> {
            menu(
                { navController.navigate(CatalogRoute) },
                { navController.navigate(DayChartDestination) },
            )
        }
        composable<DayChartDestination> {
            dayChart { navController.popBackStack() }
        }
        composable<CatalogRoute> {
            CatalogScreen(
                onOpenEntry = { entry -> navController.navigate(CatalogEntryRoute(entry.id)) },
                onBack = { navController.popBackStack() },
            )
        }
        composable<CatalogEntryRoute> { backStackEntry ->
            val entry = ThelpyCatalog.entry(backStackEntry.toRoute<CatalogEntryRoute>().id)
            if (entry != null) {
                CatalogEntryScreen(entry = entry, onBack = { navController.popBackStack() })
            }
        }
    }
}
