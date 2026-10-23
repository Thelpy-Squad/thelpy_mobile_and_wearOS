package pl.thelpy.wear.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** W-010: the sensor permissions asked for and required per API level (Wear OS 6 = API 36 uses health.*). */
internal class SamsungPermissionsTest {
    @Test
    fun wearOs6AsksForTheGranularHealthPermissionsHeartRateFirst() {
        val requested = SamsungPermissions.requested(36)

        assertEquals(SamsungPermissions.READ_HEART_RATE, requested.first())
        assertTrue(
            requested.indexOf(SamsungPermissions.READ_HEART_RATE) <
                requested.indexOf(SamsungPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
        )
        assertTrue(SamsungPermissions.READ_ADDITIONAL_HEALTH_DATA in requested)
        assertTrue("android.permission.ACTIVITY_RECOGNITION" in requested)
        assertEquals(listOf(SamsungPermissions.READ_HEART_RATE), SamsungPermissions.required(36))
    }

    @Test
    fun olderWatchesUseBodySensors() {
        assertEquals(listOf("android.permission.BODY_SENSORS"), SamsungPermissions.required(34))
        assertTrue(SamsungPermissions.requested(34).containsAll(SamsungPermissions.required(34)))
    }
}
