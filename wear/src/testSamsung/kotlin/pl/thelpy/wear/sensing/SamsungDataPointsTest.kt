package pl.thelpy.wear.sensing

import com.samsung.android.service.health.tracking.HealthTracker
import com.samsung.android.service.health.tracking.data.DataPoint
import com.samsung.android.service.health.tracking.data.HealthTrackerType
import com.samsung.android.service.health.tracking.data.Value
import com.samsung.android.service.health.tracking.data.ValueKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

/**
 * W-010 adapter (samsung flavor; runs with the SDK .aar present, not in the sim-only gate): SDK 1.4.1 data points
 * built with the SDK's own `DataPoint`/`Value`/`ValueKey` classes, mapped to our readings.
 */
internal class SamsungDataPointsTest {
    private val ts = 1_772_438_400_123L

    /** The SDK sets a point's timestamp through a protected method; a subclass is the only way in a test. */
    private class Point(
        values: Map<ValueKey<*>, Value<*>>,
        timestamp: Long,
    ) : DataPoint(values) {
        init {
            a(timestamp)
        }
    }

    @Test
    fun everyIntervalGetsThePointsTimestampInListOrderWithItsStatus() {
        val point =
            Point(
                mapOf(
                    ValueKey.HeartRateSet.HEART_RATE to Value(72),
                    ValueKey.HeartRateSet.IBI_LIST to Value(listOf(812, 790, 805)),
                    ValueKey.HeartRateSet.IBI_STATUS_LIST to Value(listOf(0, 1, 0)),
                    ValueKey.HeartRateSet.HEART_RATE_STATUS to Value(1),
                ),
                ts,
            )

        val reading = SamsungDataPoints.heartRate(point)

        assertEquals(
            HrReading(Instant.ofEpochMilli(ts), listOf(812, 790, 805), listOf(0, 1, 0), bpm = 72, hrStatus = 1),
            reading,
        )
    }

    @Test
    fun aPointWithoutIntervalsGivesAnEmptyReading() {
        val reading = SamsungDataPoints.heartRate(Point(mapOf(ValueKey.HeartRateSet.HEART_RATE to Value(70)), ts))

        assertEquals(HrReading(Instant.ofEpochMilli(ts), emptyList(), emptyList(), bpm = 70), reading)
    }

    @Test
    fun ppgGreenValueAndStatusArePassedThrough() {
        val point =
            Point(mapOf(ValueKey.PpgSet.PPG_GREEN to Value(51_234), ValueKey.PpgSet.GREEN_STATUS to Value(2)), ts)

        assertEquals(PpgReading(Instant.ofEpochMilli(ts), 51_234, 2), SamsungDataPoints.ppg(point))
        assertEquals(
            PpgReading(Instant.ofEpochMilli(ts), 7, null),
            SamsungDataPoints.ppg(Point(mapOf(ValueKey.PpgSet.PPG_GREEN to Value(7)), ts)),
        )
        assertNull(SamsungDataPoints.ppg(Point(mapOf(ValueKey.PpgSet.GREEN_STATUS to Value(0)), ts)))
    }

    @Test
    fun ppgReadingsComeOnlyFromThePpgKind() {
        val point = Point(mapOf(ValueKey.PpgSet.PPG_GREEN to Value(9)), ts)

        assertEquals(1, SamsungDataPoints.readings(TrackerKind.PPG, listOf(point)).size)
        assertEquals(emptyList<SensorReading>(), SamsungDataPoints.readings(TrackerKind.GYROSCOPE, listOf(point)))
    }

    @Test
    fun unequalListsKeepOnlyIntervalsWithAStatus() {
        val point =
            Point(
                mapOf(
                    ValueKey.HeartRateSet.IBI_LIST to Value(listOf(812, 790)),
                    ValueKey.HeartRateSet.IBI_STATUS_LIST to Value(listOf(0)),
                ),
                ts,
            )

        assertEquals(listOf(812), SamsungDataPoints.heartRate(point).ibiMs)
    }

    @Test
    fun edaValueAndStatusArePassedThrough() {
        val point =
            Point(mapOf(ValueKey.EdaSet.SKIN_CONDUCTANCE to Value(2.25f), ValueKey.EdaSet.STATUS to Value(3)), ts)

        assertEquals(EdaReading(Instant.ofEpochMilli(ts), 2.25f, 3), SamsungDataPoints.eda(point))
        assertNull(SamsungDataPoints.eda(Point(mapOf(ValueKey.EdaSet.STATUS to Value(0)), ts)))
    }

    @Test
    fun anEdaPointWithoutStatusHasANullStatusAndNonFiniteConductanceIsDropped() {
        val noStatus = Point(mapOf(ValueKey.EdaSet.SKIN_CONDUCTANCE to Value(2.25f)), ts)

        assertEquals(EdaReading(Instant.ofEpochMilli(ts), 2.25f, null), SamsungDataPoints.eda(noStatus))
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            val point =
                Point(mapOf(ValueKey.EdaSet.SKIN_CONDUCTANCE to Value(bad), ValueKey.EdaSet.STATUS to Value(0)), ts)
            assertNull(SamsungDataPoints.eda(point))
        }
    }

    @Test
    fun accelerometerCountsBecomeMetersPerSecondSquared() {
        val oneG = SamsungDataPoints.ACCEL_RAW_PER_G.toInt()
        val point =
            Point(
                mapOf(
                    ValueKey.AccelerometerSet.ACCELEROMETER_X to Value(0),
                    ValueKey.AccelerometerSet.ACCELEROMETER_Y to Value(-oneG / 2),
                    ValueKey.AccelerometerSet.ACCELEROMETER_Z to Value(oneG),
                ),
                ts,
            )

        val reading = checkNotNull(SamsungDataPoints.accelerometer(point))

        assertEquals(Instant.ofEpochMilli(ts), reading.ts)
        assertEquals(0f, reading.x, 0f)
        assertEquals(-4.905f, reading.y, 0.01f)
        assertEquals(9.81f, reading.z, 0.01f)
    }

    @Test
    fun readingsOfADeliveryKeepItsOrderAndSkipIncompletePoints() {
        val points =
            listOf(
                Point(mapOf(ValueKey.EdaSet.SKIN_CONDUCTANCE to Value(2f)), ts),
                Point(emptyMap(), ts + 1),
                Point(mapOf(ValueKey.EdaSet.SKIN_CONDUCTANCE to Value(2.1f)), ts + 2),
            )

        val readings = SamsungDataPoints.readings(TrackerKind.EDA, points)

        assertEquals(listOf(ts, ts + 2), readings.map { it.ts.toEpochMilli() })
    }

    @Test
    fun trackersAndErrorsMapToTheSdk() {
        assertEquals(HealthTrackerType.HEART_RATE_CONTINUOUS, TrackerKind.HEART_RATE.sdkType())
        assertEquals(HealthTrackerType.EDA_CONTINUOUS, TrackerKind.EDA.sdkType())
        assertEquals(HealthTrackerType.ACCELEROMETER_CONTINUOUS, TrackerKind.ACCELEROMETER.sdkType())
        assertEquals(HealthTrackerType.PPG_CONTINUOUS, TrackerKind.PPG.sdkType())
        assertNull(TrackerKind.PPG_RAW.sdkType())
        assertEquals(TrackerProblem.DEVELOPER_MODE, HealthTracker.TrackerError.SDK_POLICY_ERROR.toProblem())
        assertEquals(TrackerProblem.PERMISSION, HealthTracker.TrackerError.PERMISSION_ERROR.toProblem())
    }
}
