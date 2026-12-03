package pl.thelpy.wear.arousal.engine

import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/*
 * End-to-end parity of ArousalStepper with the replay (the golden `<scenario>.steps.csv.gz` files of generate_golden.py): every golden
 * step of every scenario through the real model asset, the person baseline (steps mode, the scenario's refresh) and
 * the scorer. Features (base, _pdev, _excess) within 1e-6, probability within 1e-6 end to end, identical fired,
 * imputed, worn and motion. The on-wrist flag of each step is the golden `on_wrist` column, so the off-wrist steps (no
 * record into the person baseline) are checked too. Scoring the golden features directly must give the golden
 * probability within 1e-9. The hour scenario is also run with a FilePdevStore that is reopened mid-way (a watch restart).
 */
class EngineParityTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val spec = ModelSpec.parse(File(ASSET).readText())
    private val scenarios = GoldenScenario.loadAll()
    private val meta =
        GoldenFiles
            .json("index.json")
            .jsonObject
            .getValue("scenarios")
            .jsonArray
            .associate {
                it.jsonObject
                    .getValue("name")
                    .jsonPrimitive.content to it.jsonObject
            }

    @Test
    fun everyGoldenStepMatchesEndToEnd() {
        val stats = Stats()
        for (scenario in scenarios) {
            val stepper = ArousalStepper(spec, baseline(scenario.name, InMemoryPdevStore()))
            GoldenScenario.replay(scenario) { t, buffer, minuteStarts ->
                compare(scenario, t, stepper, buffer, minuteStarts, stats)
            }
        }
        println(
            "e2e: steps=${stats.steps} worn=${stats.worn} onWrist=${stats.onWristSteps} " +
                "offWrist=${stats.offWristSteps} fired=${stats.fired} maxFeatureAbs=${stats.featureAbs} " +
                "maxFeatureRel=${stats.featureRel} maxProbDiff=${stats.prob}",
        )
        assertTrue(stats.mismatches.take(MAX_LISTED).joinToString("\n"), stats.mismatches.isEmpty())
        assertTrue("some golden steps must fire", stats.fired > 0)
        assertTrue("the golden data must hold off-wrist steps", stats.offWristSteps > 0)
    }

    @Test
    fun scoringTheGoldenFeaturesGivesTheGoldenProbability() {
        var maxProb = 0.0
        var maxLogit = 0.0
        var count = 0
        for (scenario in scenarios) {
            for (step in scenario.steps) {
                val inputs = spec.inputFeatures.associateWith { step[it] }
                val score = Scorer.score(spec, inputs)
                maxProb = max(maxProb, abs(score.probability - step["p_all"]))
                maxLogit = max(maxLogit, abs(score.logit - step["logit"]) / max(1.0, abs(step["logit"])))
                assertEquals("${scenario.name} ${step.tMs} imputed", step["imputed"].toInt(), score.imputed)
                spec.hrExcess?.hrCols?.forEachIndexed { i, h ->
                    assertClose("${scenario.name} ${step.tMs} $h excess", step[h + "_excess"], score.excess[i])
                }
                count++
            }
        }
        println("from golden features: steps=$count maxProbDiff=$maxProb maxLogitRel=$maxLogit")
        assertTrue("probability differs by $maxProb", maxProb <= PROB_FROM_FEATURES_TOLERANCE)
    }

    @Test
    fun aRestartWithTheFileStoreKeepsTheBaseline() {
        val scenario = scenarios.first { it.name == "hour" }
        val dir = folder.newFolder("arousal-model")
        val restartAt = scenario.steps[scenario.steps.size / 2].tMs
        var stepper = ArousalStepper(spec, baseline(scenario.name, FilePdevStore(dir, pdevColumns())))
        val stats = Stats()
        GoldenScenario.replay(scenario) { t, buffer, minuteStarts ->
            if (t == restartAt) {
                stepper = ArousalStepper(spec, baseline(scenario.name, FilePdevStore(dir, pdevColumns())))
            }
            compare(scenario, t, stepper, buffer, minuteStarts, stats)
        }
        assertTrue(stats.mismatches.take(MAX_LISTED).joinToString("\n"), stats.mismatches.isEmpty())
        assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
    }

    private fun compare(
        scenario: GoldenScenario,
        t: Long,
        stepper: ArousalStepper,
        buffer: RawBuffer,
        minuteStarts: Collection<Long>,
        stats: Stats,
    ) {
        val expected = scenario.stepAt(t)
        val where = "${scenario.name} t=$t"
        val worn = Worn.isWorn(minuteStarts, t)
        val onWrist = expected["on_wrist"] == 1.0
        val result = stepper.step(buffer, t, worn, onWrist = onWrist)
        stats.steps++
        if (onWrist) stats.onWristSteps++ else stats.offWristSteps++
        if (worn != (expected["worn"] == 1.0)) stats.mismatches += "$where worn"
        for (name in spec.featureOrder) stats.feature("$where $name", result.features.getValue(name), expected[name])
        stats.motion("$where motion", result.motion, expected["motion"])
        if (result.imputed != expected["imputed"].toInt()) stats.mismatches += "$where imputed"
        if (result.fired != (expected["fired"] == 1.0)) stats.mismatches += "$where fired"
        val probability = result.probability
        if (worn) {
            stats.worn++
            if (result.fired) stats.fired++
            stats.probability(where, probability, expected["p"])
        } else {
            if (probability != null || !expected["p"].isNaN()) stats.mismatches += "$where p of a step not worn"
        }
    }

    private fun baseline(
        name: String,
        store: PdevStore,
    ): PersonBaseline {
        val scenario = meta.getValue(name)
        return PersonBaseline(
            columns = pdevColumns(),
            minPrior = scenario.getValue("min_prior").jsonPrimitive.int,
            refreshMs = scenario.getValue("refresh_ms").jsonPrimitive.long,
            store = store,
        )
    }

    private fun pdevColumns(): List<String> = spec.personBaseline?.columns.orEmpty()

    private class Stats {
        var steps = 0
        var worn = 0
        var onWristSteps = 0
        var offWristSteps = 0
        var fired = 0
        var featureAbs = 0.0
        var featureRel = 0.0
        var prob = 0.0
        val mismatches = mutableListOf<String>()

        fun feature(
            where: String,
            actual: Double,
            expected: Double,
        ) {
            if (actual.isNaN() || expected.isNaN()) {
                if (actual.isNaN() != expected.isNaN()) mismatches += "$where NaN status ($actual vs $expected)"
                return
            }
            val diff = abs(actual - expected)
            featureAbs = max(featureAbs, diff)
            featureRel = max(featureRel, diff / max(abs(expected), Double.MIN_VALUE))
            if (diff > FEATURE_TOLERANCE && diff > FEATURE_TOLERANCE * abs(expected)) {
                mismatches += "$where $actual vs $expected"
            }
        }

        fun motion(
            where: String,
            actual: Double,
            expected: Double,
        ) {
            val same =
                (actual.isNaN() && expected.isNaN()) ||
                    abs(actual - expected) <= MOTION_TOLERANCE * max(1.0, abs(expected))
            if (!same) mismatches += "$where $actual vs $expected"
        }

        fun probability(
            where: String,
            actual: Double?,
            expected: Double,
        ) {
            if (actual == null || expected.isNaN()) {
                mismatches += "$where probability $actual vs $expected"
                return
            }
            prob = max(prob, abs(actual - expected))
            if (abs(actual - expected) > PROB_TOLERANCE) mismatches += "$where probability $actual vs $expected"
        }
    }

    private fun assertClose(
        message: String,
        expected: Double,
        actual: Double,
    ) {
        if (expected.isNaN()) {
            assertTrue(message, actual.isNaN())
        } else {
            assertEquals(message, expected, actual, FEATURE_TOLERANCE * max(1.0, abs(expected)))
        }
    }

    @Test
    fun aStepThatIsNotWornHasNoProbability() {
        val stepper = ArousalStepper(spec, baseline("rest", InMemoryPdevStore()))
        val result = stepper.step(RawBuffer(), T_EMPTY, worn = false, onWrist = false)
        assertNull(result.probability)
        assertEquals(false, result.fired)
        assertTrue(result.motion.isNaN())
        assertEquals(spec.featureOrder.toSet(), result.features.keys)
    }

    private companion object {
        const val ASSET = "src/debug/assets/arousal/app_field.json"
        const val FEATURE_TOLERANCE = 1e-6
        const val MOTION_TOLERANCE = 1e-12
        const val PROB_TOLERANCE = 1e-6
        const val PROB_FROM_FEATURES_TOLERANCE = 1e-9
        const val MAX_LISTED = 20
        const val T_EMPTY = 1_796_112_000_000L
    }
}
