package pl.thelpy.wear.arousal.engine

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/*
 * JVM micro-benchmark of one model step (features + person baseline + scoring + motion) on a full 150 s window of the
 * golden `walk` scenario (50 Hz acc, gyr, grav, 25 Hz acc_s and ppg, pressure, light, steps). Prints the median and
 * the 95th percentile over MEASURED steps after a warm-up. The bound is generous: it only catches a pathological
 * slowdown, the printed numbers are the result.
 */
class StepBenchmarkTest {
    @Test
    fun printsTheStepTime() {
        val spec = ModelSpec.parse(File("src/debug/assets/arousal/app_field.json").readText())
        val scenario = GoldenScenario.loadAll().first { it.name == "walk" }
        val target = scenario.steps.last().tMs
        val timings = LongArray(MEASURED)
        var rows = 0
        GoldenScenario.replay(scenario) { t, buffer, _ ->
            if (t == target) {
                rows = RawStream.entries.sumOf { buffer.rows(it, t - RawBuffer.WINDOW_MS, t).size }
                val baseline =
                    PersonBaseline(spec.personBaseline?.columns.orEmpty(), MIN_PRIOR, REFRESH_MS, InMemoryPdevStore())
                val stepper = ArousalStepper(spec, baseline)
                repeat(WARM_UP) { stepper.step(buffer, t, worn = true, onWrist = true) }
                for (i in 0 until MEASURED) {
                    timings[i] =
                        stepper.step(buffer, t, worn = true, onWrist = true).computeNanos
                }
            }
        }
        timings.sort()
        val medianMs = timings[MEASURED / 2] / NANOS_PER_MS
        val p95Ms = timings[(MEASURED * P95).toInt()] / NANOS_PER_MS
        println(
            "step benchmark: window rows=$rows, steps=$MEASURED, median=${"%.2f".format(medianMs)} ms, " +
                "p95=${"%.2f".format(p95Ms)} ms, jvm=${System.getProperty("java.vm.name")} " +
                "${System.getProperty("java.version")}, cpus=${Runtime.getRuntime().availableProcessors()}",
        )
        assertTrue("a step took $medianMs ms", medianMs < MAX_MEDIAN_MS)
    }

    private companion object {
        const val WARM_UP = 30
        const val MEASURED = 100
        const val P95 = 0.95
        const val NANOS_PER_MS = 1e6
        const val MAX_MEDIAN_MS = 1_000.0
        const val MIN_PRIOR = 5
        const val REFRESH_MS = 3_600_000L
    }
}
