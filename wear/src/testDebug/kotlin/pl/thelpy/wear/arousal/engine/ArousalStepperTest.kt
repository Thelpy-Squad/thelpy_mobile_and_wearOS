package pl.thelpy.wear.arousal.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** The stepper takes whole 30 s steps only: the window and the baseline's slots are built on that grid. */
internal class ArousalStepperTest {
    private val spec = ModelSpec.parse(File(ASSET).readText())

    @Test
    fun stepRejectsATimeThatIsNotAWhole30SecondStep() {
        val stepper = stepper()
        val error =
            assertThrows(IllegalArgumentException::class.java) {
                stepper.step(RawBuffer(), T_STEP + 1, worn = false, onWrist = false)
            }
        assertTrue(error.message.orEmpty().contains("30 s"))
    }

    @Test
    fun stepAcceptsAWhole30SecondStep() {
        val result = stepper().step(RawBuffer(), T_STEP, worn = false, onWrist = false)
        assertEquals(T_STEP, result.tMs)
    }

    @Test
    fun aWindowWithPpgAtAKnownRateGivesItsHeartRate() {
        val buffer = RawBuffer()
        for (i in 0 until PPG_SAMPLES) {
            val ts = T_STEP - RawBuffer.WINDOW_MS + i * PPG_PERIOD_MS
            buffer.add1(RawStream.PPG, ts, PPG_BASE + PPG_AMPLITUDE * sin(2 * PI * PULSE_HZ * ts / 1_000.0))
        }

        val result = stepper().step(buffer, T_STEP, worn = true, onWrist = true)

        assertEquals(result.features.getValue(FeatureNames.HR_MEAN), result.hrBpm, 0.0)
        assertTrue("${result.hrBpm} bpm", abs(result.hrBpm - KNOWN_BPM) < BPM_TOLERANCE)
    }

    @Test
    fun aWindowWithoutPpgHasNoHeartRate() {
        val result = stepper().step(RawBuffer(), T_STEP, worn = false, onWrist = false)

        assertTrue(result.hrBpm.isNaN())
    }

    private fun stepper(): ArousalStepper {
        val columns = spec.personBaseline?.columns.orEmpty()
        return ArousalStepper(spec, PersonBaseline(columns, MIN_PRIOR, REFRESH_MS, InMemoryPdevStore()))
    }

    private companion object {
        const val ASSET = "src/debug/assets/arousal/app_field.json"
        const val T_STEP = 1_796_112_000_000L
        const val MIN_PRIOR = 5
        const val REFRESH_MS = 3_600_000L

        /** A synthetic green PPG at 25 Hz (one sample every 40 ms) over the 150 s window, 72 bpm. */
        const val PPG_PERIOD_MS = 40L
        const val PPG_SAMPLES = 3_750
        const val PULSE_HZ = 1.2
        const val KNOWN_BPM = 72.0
        const val BPM_TOLERANCE = 1.5
        const val PPG_BASE = 50_000.0
        const val PPG_AMPLITUDE = 1_000.0
    }
}
