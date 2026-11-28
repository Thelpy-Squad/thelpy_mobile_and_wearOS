package pl.thelpy.wear.arousal.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The stepper takes whole 30 s steps only: the window and the baseline's slots are built on that grid. */
internal class ArousalStepperTest {
    private val spec = ModelSpec.parse(File(ASSET).readText())

    @Test
    fun stepRejectsATimeThatIsNotAWhole30SecondStep() {
        val stepper = stepper()
        val error =
            assertThrows(IllegalArgumentException::class.java) {
                stepper.step(RawBuffer(), T_STEP + 1, worn = false)
            }
        assertTrue(error.message.orEmpty().contains("30 s"))
    }

    @Test
    fun stepAcceptsAWhole30SecondStep() {
        val result = stepper().step(RawBuffer(), T_STEP, worn = false)
        assertEquals(T_STEP, result.tMs)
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
    }
}
