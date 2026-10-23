package pl.thelpy.wear.ui

import android.Manifest
import android.os.Build

/** What a permission is for, as the permissions screen explains it (one short text per group). */
internal enum class PermissionGroup {
    /** Heart rate / body sensors and Samsung's additional health data. */
    SENSORS,

    /** Reading health data with the screen off; the platform grants it only on top of [SENSORS]. */
    BACKGROUND,

    /** Activity recognition (also what lets the sim flavor's health-type foreground service start). */
    ACTIVITY,

    /** The ongoing "Thelpy zbiera dane z zegarka" notification (API 33+). */
    NOTIFICATIONS,
}

/** One system request of the permissions screen: the permissions of one [group], asked together. */
internal data class PermissionStep(
    val group: PermissionGroup,
    val permissions: List<String>,
)

/**
 * The order of the permission requests (W-011), pure. The flavor's sensing permissions
 * ([pl.thelpy.wear.service.SensingPermissions.requested]) plus POST_NOTIFICATIONS on API 33+, grouped and asked group
 * by group in [PermissionGroup] order; background reading only after the sensor permission was granted.
 */
internal object PermissionPlan {
    const val READ_HEART_RATE: String = "android.permission.health.READ_HEART_RATE"
    const val READ_HEALTH_DATA_IN_BACKGROUND: String = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"
    const val BODY_SENSORS_BACKGROUND: String = "android.permission.BODY_SENSORS_BACKGROUND"

    /** Foreground heart-rate permissions (API 36 granular one, older BODY_SENSORS) that background reading needs. */
    private val FOREGROUND_HEALTH = setOf(READ_HEART_RATE, Manifest.permission.BODY_SENSORS)

    /** [requested] plus the notification permission where it exists (API 33+). */
    fun screenPermissions(
        requested: List<String>,
        sdkInt: Int,
    ): List<String> =
        if (sdkInt >= Build.VERSION_CODES.TIRAMISU && Manifest.permission.POST_NOTIFICATIONS !in requested) {
            requested + Manifest.permission.POST_NOTIFICATIONS
        } else {
            requested
        }

    fun steps(permissions: List<String>): List<PermissionStep> =
        permissions
            .groupBy(::groupOf)
            .toSortedMap()
            .map { (group, inGroup) -> PermissionStep(group, inGroup) }

    fun groupOf(permission: String): PermissionGroup =
        when (permission) {
            READ_HEALTH_DATA_IN_BACKGROUND, BODY_SENSORS_BACKGROUND -> PermissionGroup.BACKGROUND
            Manifest.permission.ACTIVITY_RECOGNITION -> PermissionGroup.ACTIVITY
            Manifest.permission.POST_NOTIFICATIONS -> PermissionGroup.NOTIFICATIONS
            else -> PermissionGroup.SENSORS
        }

    /**
     * Index of the next step after [after] that still has a permission not granted, or `null` when there is none.
     * The background step is skipped while the heart-rate permission is missing (the platform grants background
     * reading only on top of it).
     */
    fun nextStep(
        steps: List<PermissionStep>,
        after: Int,
        isGranted: (String) -> Boolean,
    ): Int? {
        val heartRate = steps.flatMap { it.permissions }.filter { it in FOREGROUND_HEALTH }
        val sensorsGranted = heartRate.all(isGranted)
        return (after + 1 until steps.size).firstOrNull { index ->
            val step = steps[index]
            !step.permissions.all(isGranted) && (step.group != PermissionGroup.BACKGROUND || sensorsGranted)
        }
    }
}
