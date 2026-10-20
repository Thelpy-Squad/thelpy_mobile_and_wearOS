package pl.thelpy.core.sensing.golden

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import pl.thelpy.core.sensing.SignalPipeline
import pl.thelpy.core.testing.jvm.SyntheticSignalBuilder
import pl.thelpy.core.testing.jvm.edaSamples
import pl.thelpy.core.testing.jvm.ibiSamples
import pl.thelpy.core.testing.jvm.motionSamples
import pl.thelpy.core.testing.jvm.syntheticSignal
import java.io.File
import java.time.Duration

/**
 * Writes the synthetic golden vectors (synthetic signal → [SignalPipeline] → CSV, ground truth → expected.json).
 * Disabled unless `THELPY_REGENERATE_GOLDEN=true`:
 *
 * ```
 * THELPY_REGENERATE_GOLDEN=true ./gradlew :core:sensing:test --tests '*SyntheticGoldenVectorGenerator*' --rerun
 * ```
 */
@EnabledIfEnvironmentVariable(named = "THELPY_REGENERATE_GOLDEN", matches = "true")
class SyntheticGoldenVectorGenerator {
    @Test
    fun regenerate() {
        val directory = File("src/test/resources/golden").apply { mkdirs() }
        SCENARIOS.forEach { scenario ->
            val signal = syntheticSignal(scenario.duration, seed = scenario.seed, configure = scenario.configure)
            val windows =
                SignalPipeline().windows(
                    signal.ibiSamples(),
                    signal.edaSamples(),
                    signal.motionSamples(),
                    signal.start,
                    signal.end.plusMillis(1),
                )
            GoldenVector.writeCsv(File(directory, "${scenario.name}.csv"), windows)
            GoldenVector.writeExpected(
                File(directory, "${scenario.name}.expected.json"),
                scenario.description,
                detectFrom = signal.start.plus(scenario.detectFrom),
                expectedStarts = scenario.episodes.map { signal.start.plus(it) },
            )
        }
        SCENARIOS.forEach { assertTrue(File(directory, "${it.name}.expected.json").isFile) }
    }

    private class Scenario(
        val name: String,
        val description: String,
        val duration: Duration,
        val detectFrom: Duration,
        val seed: Long,
        /** Ground truth: starts of the stress episodes that must become moments. */
        val episodes: List<Duration>,
        val configure: SyntheticSignalBuilder.() -> Unit,
    )

    private companion object {
        val SCENARIOS =
            listOf(
                twoEpisodes(seed = 2026),
                exerciseNoMoment(seed = 7),
            )

        fun twoEpisodes(seed: Long) =
            Scenario(
                name = "synthetic-two-episodes",
                description = "2 h rest as baseline, then 1 h with two seated stress episodes (5 and 6 min)",
                duration = Duration.ofHours(3),
                detectFrom = Duration.ofHours(2),
                seed = seed,
                episodes = listOf(Duration.ofMinutes(135), Duration.ofMinutes(160)),
            ) {
                artefacts(everyNth = 150)
                stress(from = Duration.ofMinutes(135), length = Duration.ofMinutes(5))
                stress(from = Duration.ofMinutes(160), length = Duration.ofMinutes(6))
            }

        fun exerciseNoMoment(seed: Long) =
            Scenario(
                name = "synthetic-exercise-no-moment",
                description = "2 h rest as baseline, then 40 min with 15 min of exercise (high HR, low RMSSD, motion)",
                duration = Duration.ofMinutes(160),
                detectFrom = Duration.ofHours(2),
                seed = seed,
                episodes = emptyList(),
            ) {
                artefacts(everyNth = 150)
                stress(from = Duration.ofMinutes(130), length = Duration.ofMinutes(15))
                motion(from = Duration.ofMinutes(129), length = Duration.ofMinutes(17))
            }
    }
}
