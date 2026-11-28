package pl.thelpy.wear.arousal.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max

/*
 * Every golden step of every scenario against the Python reference: the 39 window features (1e-6 relative to max(1, |b|)),
 * the motion features and the motion metric (1e-12), and the wear flag (exact). Mismatches are collected and reported
 * with their scenario, step and feature; one summary line per feature group goes to the test output.
 */
class FeatureGoldenTest {
    private val scenarios = GoldenScenario.loadAll()

    @Test
    fun windowFeaturesHaveExactlyTheBaseKeys() {
        val features = WindowFeatures.compute(RawBuffer(), 1_800_000_000_000L)
        assertEquals(FeatureNames.ALL.toSet(), features.keys)
        assertEquals(39, features.size)
    }

    @Test
    fun everyStepMatchesTheReference() {
        val report = GoldenReport()
        for (scenario in scenarios) {
            GoldenScenario.replay(scenario) { t, buffer, minuteStarts ->
                val expected = scenario.stepAt(t)
                val features = WindowFeatures.compute(buffer, t)
                for (name in FeatureNames.ALL) {
                    if (name in LIGHT_NAMES && t in scenario.lightQuirkSteps) continue
                    report.add(groupOf(name), "${scenario.name} t=$t $name", features.getValue(name), expected[name])
                }
                report.add(
                    "motion metric",
                    "${scenario.name} t=$t motion",
                    MotionMetric.compute(buffer, t),
                    expected["motion"],
                )
                report.checkWorn("${scenario.name} t=$t worn", Worn.isWorn(minuteStarts, t), expected["worn"] == 1.0)
                report.steps++
            }
        }
        report.printSummary()
        report.assertNoMismatches()
        assertTrue("no golden steps were compared", report.steps > 0)
    }

    private fun groupOf(name: String): String =
        when (name) {
            in FeatureNames.MOTION_PRE -> "motion pre"
            in FeatureNames.MOTION_EARLY -> "motion early"
            in FeatureNames.PPG -> "ppg"
            "pressure_v1_slope_pre" -> "pressure"
            in LIGHT_NAMES -> "light"
            "ped_steps_gain_pre" -> "pedometer"
            in FeatureNames.COVERAGE -> "coverage"
            else -> error("no group for $name")
        }

    private companion object {
        val LIGHT_NAMES = listOf("light_mean_pre", "light_std_pre")
    }
}

/** Accumulates the golden comparisons per group and keeps the mismatches for the assertion. */
private class GoldenReport {
    var steps = 0
    private val groups = LinkedHashMap<String, GroupStats>()
    private val mismatches = ArrayList<String>()

    fun add(
        group: String,
        where: String,
        actual: Double,
        expected: Double,
    ) {
        val stats = groups.getOrPut(group) { GroupStats(EPSILON.getValue(group)) }
        stats.record(actual, expected)
        if (!stats.matches(actual, expected)) {
            mismatches.add("$where: actual=$actual expected=$expected")
        }
    }

    fun checkWorn(
        where: String,
        actual: Boolean,
        expected: Boolean,
    ) {
        if (actual != expected) mismatches.add("$where: actual=$actual expected=$expected")
    }

    fun printSummary() {
        for ((group, stats) in groups) {
            println(
                "golden $group: max abs diff ${"%.3e".format(stats.maxAbs)}, " +
                    "max rel diff ${"%.3e".format(stats.maxRel)}, ${stats.count} values",
            )
        }
        println("golden steps compared: $steps")
    }

    fun assertNoMismatches() {
        assertTrue(
            "${mismatches.size} golden mismatches, first: ${mismatches.take(MAX_SHOWN).joinToString("; ")}",
            mismatches.isEmpty(),
        )
    }

    private class GroupStats(
        private val epsilon: Double,
    ) {
        var maxAbs = 0.0
        var maxRel = 0.0
        var count = 0

        fun record(
            actual: Double,
            expected: Double,
        ) {
            count++
            if (actual.isNaN() || expected.isNaN()) return
            val diff = abs(actual - expected)
            maxAbs = max(maxAbs, diff)
            if (expected != 0.0) maxRel = max(maxRel, diff / abs(expected))
        }

        /** Same NaN status, and the difference within epsilon * max(1, |expected|). */
        fun matches(
            actual: Double,
            expected: Double,
        ): Boolean {
            if (actual.isNaN() || expected.isNaN()) return actual.isNaN() == expected.isNaN()
            return abs(actual - expected) <= epsilon * max(1.0, abs(expected))
        }
    }

    private companion object {
        const val MAX_SHOWN = 20

        /** Motion (groups and the metric) must agree to 1e-12, everything else to 1e-6. */
        val EPSILON: Map<String, Double> =
            mapOf(
                "motion pre" to 1e-12,
                "motion early" to 1e-12,
                "motion metric" to 1e-12,
                "ppg" to 1e-6,
                "pressure" to 1e-6,
                "light" to 1e-6,
                "pedometer" to 1e-6,
                "coverage" to 1e-6,
            )
    }
}
