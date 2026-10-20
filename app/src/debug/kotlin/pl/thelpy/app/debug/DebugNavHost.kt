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

/** Debug menu (placeholder until T-028). */
@Serializable
internal data object DebugMenuRoute

/** Design system catalog: list of components (T-017). */
@Serializable
internal data object CatalogRoute

/** One catalog page, [id] = `CatalogEntry.id`. */
@Serializable
internal data class CatalogEntryRoute(
    val id: String,
)

/** Navigation of [DebugMenuActivity]: menu → catalog → component page. */
@Composable
internal fun DebugNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    NavHost(navController = navController, startDestination = DebugMenuRoute, modifier = modifier) {
        composable<DebugMenuRoute> {
            DebugMenuScreen(onOpenCatalog = { navController.navigate(CatalogRoute) })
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
