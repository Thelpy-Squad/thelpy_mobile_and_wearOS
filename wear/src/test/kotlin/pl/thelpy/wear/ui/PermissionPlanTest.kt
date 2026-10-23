package pl.thelpy.wear.ui

import android.Manifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** W-011: which permissions the screen asks, grouped, in which order (background only on top of heart rate). */
internal class PermissionPlanTest {
    private val samsungApi36 =
        listOf(
            PermissionPlan.READ_HEART_RATE,
            PermissionPlan.READ_HEALTH_DATA_IN_BACKGROUND,
            Manifest.permission.ACTIVITY_RECOGNITION,
            ADDITIONAL,
        )

    @Test
    fun notificationsAreAddedFromApi33Only() {
        val sim = listOf(Manifest.permission.ACTIVITY_RECOGNITION)

        assertEquals(sim + Manifest.permission.POST_NOTIFICATIONS, PermissionPlan.screenPermissions(sim, sdkInt = 33))
        assertEquals(sim, PermissionPlan.screenPermissions(sim, sdkInt = 32))
    }

    @Test
    fun stepsGroupThePermissionsSensorsFirstThenBackgroundActivityAndNotifications() {
        val steps = PermissionPlan.steps(PermissionPlan.screenPermissions(samsungApi36, sdkInt = 36))

        assertEquals(
            listOf(
                PermissionStep(PermissionGroup.SENSORS, listOf(PermissionPlan.READ_HEART_RATE, ADDITIONAL)),
                PermissionStep(PermissionGroup.BACKGROUND, listOf(PermissionPlan.READ_HEALTH_DATA_IN_BACKGROUND)),
                PermissionStep(PermissionGroup.ACTIVITY, listOf(Manifest.permission.ACTIVITY_RECOGNITION)),
                PermissionStep(PermissionGroup.NOTIFICATIONS, listOf(Manifest.permission.POST_NOTIFICATIONS)),
            ),
            steps,
        )
    }

    @Test
    fun theNextStepSkipsGrantedGroupsAndBackgroundWithoutHeartRate() {
        val steps = PermissionPlan.steps(PermissionPlan.screenPermissions(samsungApi36, sdkInt = 36))
        val granted = mutableSetOf<String>()

        assertEquals(0, PermissionPlan.nextStep(steps, after = -1, isGranted = granted::contains))
        // Heart rate denied: background is skipped, activity comes next.
        assertEquals(2, PermissionPlan.nextStep(steps, after = 0, isGranted = granted::contains))

        granted += PermissionPlan.READ_HEART_RATE
        assertEquals(1, PermissionPlan.nextStep(steps, after = 0, isGranted = granted::contains))

        granted += steps.flatMap { it.permissions }
        assertNull(PermissionPlan.nextStep(steps, after = -1, isGranted = granted::contains))
    }

    private companion object {
        const val ADDITIONAL = "com.samsung.android.hardware.sensormanager.permission.READ_ADDITIONAL_HEALTH_DATA"
    }
}
