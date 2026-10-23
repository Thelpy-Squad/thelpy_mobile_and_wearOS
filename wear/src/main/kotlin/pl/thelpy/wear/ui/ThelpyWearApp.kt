package pl.thelpy.wear.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.SwipeToDismissBox

/**
 * The watch app (W-011): [StatusRoute] as home, [PermissionsRoute] on top when the toggle needs permissions. Swipe
 * right or the back button closes the permissions screen. [debugTools] exists only in debug builds.
 */
@Composable
internal fun ThelpyWearApp(
    debugTools: DebugTools?,
    modifier: Modifier = Modifier,
) {
    var showPermissions by rememberSaveable { mutableStateOf(false) }
    val debugItems: DebugItems =
        remember(debugTools) {
            debugTools?.let { tools -> { info, onSet -> with(tools) { debugItems(info, onSet) } } } ?: { _, _ -> }
        }
    val closePermissions = { showPermissions = false }

    AppScaffold(modifier = modifier) {
        if (!showPermissions) {
            StatusRoute(onOpenPermissions = { showPermissions = true }, debugItems = debugItems)
        } else {
            BackHandler(onBack = closePermissions)
            SwipeToDismissBox(onDismissed = closePermissions) { isBackground ->
                if (isBackground) {
                    StatusRoute(onOpenPermissions = {}, debugItems = debugItems)
                } else {
                    PermissionsRoute(onDone = closePermissions)
                }
            }
        }
    }
}
