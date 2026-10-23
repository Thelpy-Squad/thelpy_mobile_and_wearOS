package pl.thelpy.wear.service

import android.Manifest

/**
 * Runtime permissions of the real trackers (W-010; manifest: src/samsung/AndroidManifest.xml). Wear OS 6 (API 36,
 * Galaxy Watch 8) replaced BODY_SENSORS with the granular `android.permission.health.*` permissions; older watches
 * use BODY_SENSORS. Required to start: the heart-rate permission (it also satisfies the `health` foreground-service
 * type). Requested as well: background reading, activity recognition and Samsung's additional health data
 * permission. Which of them EDA_CONTINUOUS and ACCELEROMETER_CONTINUOUS really need is a device check
 * (WEAR_DEVICE_CHECKS "Permissions"), so the whole list is asked for. Background reading is asked after the heart-rate
 * permission (the platform grants it only on top of a foreground one).
 */
internal object SamsungPermissions {
    const val READ_HEART_RATE: String = "android.permission.health.READ_HEART_RATE"
    const val READ_HEALTH_DATA_IN_BACKGROUND: String = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"
    const val READ_ADDITIONAL_HEALTH_DATA: String =
        "com.samsung.android.hardware.sensormanager.permission.READ_ADDITIONAL_HEALTH_DATA"

    /** First API level with the granular health permissions (Android 16 / Wear OS 6). */
    const val GRANULAR_HEALTH_PERMISSIONS_SDK: Int = 36

    fun requested(sdkInt: Int): List<String> =
        if (sdkInt >= GRANULAR_HEALTH_PERMISSIONS_SDK) {
            listOf(
                READ_HEART_RATE,
                READ_HEALTH_DATA_IN_BACKGROUND,
                Manifest.permission.ACTIVITY_RECOGNITION,
                READ_ADDITIONAL_HEALTH_DATA,
            )
        } else {
            listOf(
                Manifest.permission.BODY_SENSORS,
                Manifest.permission.ACTIVITY_RECOGNITION,
                READ_ADDITIONAL_HEALTH_DATA,
            )
        }

    fun required(sdkInt: Int): List<String> =
        listOf(if (sdkInt >= GRANULAR_HEALTH_PERMISSIONS_SDK) READ_HEART_RATE else Manifest.permission.BODY_SENSORS)
}
