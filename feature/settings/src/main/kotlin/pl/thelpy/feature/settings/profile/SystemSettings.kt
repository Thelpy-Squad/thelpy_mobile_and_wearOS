package pl.thelpy.feature.settings.profile

import android.Manifest
import android.app.KeyguardManager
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

/*
 * Platform checks of P29 (the same rules as onboarding P07/P08; features cannot share code with each other).
 */

/** `POST_NOTIFICATIONS` granted on API 33+ and notifications not turned off for the app in the system settings. */
internal fun Context.notificationsAllowed(): Boolean {
    val permissionGranted =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val enabled = getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() ?: false
    return permissionGranted && enabled
}

/**
 * Returns a request function: on API 33+ without the permission it shows the system dialog; otherwise it reports the
 * current state at once. A permanently denied permission returns `false`, which P29 explains with a settings link.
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

/** Whether the phone has a screen lock (PIN, pattern, password; biometrics need one too). */
internal fun Context.hasDeviceLock(): Boolean = getSystemService(KeyguardManager::class.java)?.isDeviceSecure ?: false

internal fun Context.openNotificationSettings() {
    startSettings(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
    )
}

internal fun Context.openSecuritySettings() {
    startSettings(Intent(Settings.ACTION_SECURITY_SETTINGS))
}

/** Does nothing if no settings screen can handle the intent. */
private fun Context.startSettings(intent: Intent) {
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Unit
    }
}
