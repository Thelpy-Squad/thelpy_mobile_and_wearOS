package pl.thelpy.wear.batch

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.thelpy.core.model.MotionSample
import pl.thelpy.wear.sensing.AccelReading
import java.time.Instant

/** W-006 / brief §3: population variance of the acceleration magnitude per 1 s, seconds without samples skipped. */
class MotionReducerTest {
    private val t0 = Instant.parse("2026-03-02T08:00:00Z")

    @Test
    fun varianceMatchesTheHandComputedExample() {
        // Magnitudes 5, 6 and 3 → mean 14/3; squared deviations 1/9, 16/9, 25/9 → population variance 42/27 = 14/9.
        val samples =
            listOf(
                accel(0, 3f, 4f, 0f),
                accel(400, 0f, 0f, 6f),
                accel(800, 1f, 2f, 2f),
            )

        val motion = MotionReducer.reduce(samples)

        assertEquals(1, motion.size)
        assertEquals(t0, motion.single().ts)
        assertEquals(14f / 9f, motion.single().variance, 1e-6f)
    }

    @Test
    fun oneSampleOrConstantMagnitudeHasZeroVariance() {
        assertEquals(listOf(MotionSample(t0, 0f)), MotionReducer.reduce(listOf(accel(500, 0f, 9.81f, 0f))))
        assertEquals(
            listOf(MotionSample(t0, 0f)),
            MotionReducer.reduce(listOf(accel(0, 3f, 4f, 0f), accel(40, 0f, 5f, 0f), accel(80, 0f, 0f, -5f))),
        )
    }

    @Test
    fun groupsByCalendarSecondAndSkipsEmptySeconds() {
        val samples =
            listOf(
                accel(2_100, 0f, 0f, 2f),
                accel(999, 0f, 0f, 1f),
                accel(0, 0f, 0f, 3f),
                accel(2_000, 0f, 0f, 4f),
            )

        val motion = MotionReducer.reduce(samples)

        // Second 0: magnitudes 1 and 3 → variance 1. Second 1: no samples, no entry. Second 2: 2 and 4 → 1.
        assertEquals(listOf(MotionSample(t0, 1f), MotionSample(t0.plusSeconds(2), 1f)), motion)
    }

    @Test
    fun noSamplesNoMotion() {
        assertEquals(emptyList<MotionSample>(), MotionReducer.reduce(emptyList()))
    }

    @Test
    fun magnitudeIsTheEuclideanNorm() {
        assertEquals(13.0, MotionReducer.magnitude(accel(0, 3f, 4f, 12f)), 1e-9)
        assertEquals(13.0, MotionReducer.magnitude(accel(0, -3f, -4f, -12f)), 1e-9)
    }

    private fun accel(
        offsetMs: Long,
        x: Float,
        y: Float,
        z: Float,
    ) = AccelReading(t0.plusMillis(offsetMs), x, y, z)
}
