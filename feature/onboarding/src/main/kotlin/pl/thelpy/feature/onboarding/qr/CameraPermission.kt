package pl.thelpy.feature.onboarding.qr

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings

/** Where P04 is with the camera permission (T-080). */
internal enum class CameraPermission {
    /** Not granted and the system dialog was not shown on this visit yet. */
    NotAsked,

    /** The system dialog is open. */
    Asking,

    Granted,

    /** Refused in the dialog (or permanently): P04 shows the calm denied state with a way to the settings. */
    Denied,
    ;

    /** The state of P04 for this permission state; the frame stays empty until the permission is granted. */
    val screenState: QrScanState
        get() = if (this == Denied) QrScanState.PermissionDenied else QrScanState.Scanning

    /** After the dialog answered. */
    fun afterRequest(granted: Boolean): CameraPermission = if (granted) Granted else Denied

    /**
     * After the screen resumed with the permission [granted] or not (the patient may come back from the system
     * settings). A missing permission does not undo a pending dialog or a refusal.
     */
    fun afterResume(granted: Boolean): CameraPermission =
        when {
            granted -> Granted
            this == Granted -> Denied
            else -> this
        }

    internal companion object {
        fun initial(granted: Boolean): CameraPermission = if (granted) Granted else NotAsked
    }
}

internal const val CAMERA_PERMISSION: String = Manifest.permission.CAMERA

internal fun Context.hasCameraPermission(): Boolean =
    checkSelfPermission(CAMERA_PERMISSION) == PackageManager.PERMISSION_GRANTED

/** Opens the app's page in the system settings (permissions live there); does nothing if no screen can handle it. */
internal fun Context.openAppSettings() {
    val intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Unit
    }
}
