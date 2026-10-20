package pl.thelpy.feature.onboarding.consents

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

/**
 * Whether the app may show notifications now: `POST_NOTIFICATIONS` granted on API 33+ and notifications not turned off
 * for the app in the system settings (any API level).
 */
internal fun Context.notificationsAllowed(): Boolean {
    val permissionGranted =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val enabled = getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() ?: false
    return permissionGranted && enabled
}

/**
 * Returns a request function: on API 33+ without the permission it shows the system dialog (SPEC §11: only on P07,
 * after the explanation in the toggle); otherwise it reports the current state at once. A permanently denied
 * permission returns `false` without a dialog, which P07 explains with a link to the settings.
 */
@Composable
internal fun rememberNotificationPermissionRequest(onResult: (granted: Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val currentOnResult by rememberUpdatedState(onResult)
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            currentOnResult(granted && context.notificationsAllowed())
        }
    return remember(context, launcher) {
        {
            val needsRequest =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
            if (needsRequest) {
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                currentOnResult(context.notificationsAllowed())
            }
        }
    }
}

/** Opens the app's notification settings (API 26+); does nothing if no settings screen can handle it. */
internal fun Context.openNotificationSettings() {
    val intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Unit
    }
}
