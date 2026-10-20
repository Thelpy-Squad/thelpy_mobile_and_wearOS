package pl.thelpy.core.sensing.golden

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import pl.thelpy.core.sensing.NaiveStressDetector
import pl.thelpy.core.sensing.StressDetector
import java.io.File
import java.time.Duration

/**
 * Golden-test runner: every `golden/<name>.csv` + `<name>.expected.json` becomes one test. Subclass it for each
 * [StressDetector] implementation (see the module README).
 */
abstract class StressDetectorGoldenTest {
    abstract fun detector(): StressDetector

    @TestFactory
    fun goldenVectors(): List<DynamicTest> {
        val vectors = GoldenVector.loadAll(goldenDirectory())
        assertTrue(vectors.size >= MIN_VECTORS, "expected at least $MIN_VECTORS golden vectors")
        return vectors.map { vector -> DynamicTest.dynamicTest(vector.name) { check(vector) } }
    }

    private fun check(vector: GoldenVector) {
        val detector = detector()
        val baseline =
            vector.baseline
                ?: checkNotNull(detector.computeBaseline(vector.history)) { "${vector.name}: no baseline from history" }
        val candidates = detector.detect(vector.detection, baseline)
        val actualStarts = candidates.map { it.startedAt }.sorted()
        val message = "${vector.name} (${vector.description}): expected ${vector.expectedStarts}, got $actualStarts"
        assertEquals(vector.expectedStarts.size, actualStarts.size, message)
        vector.expectedStarts.sorted().zip(actualStarts).forEach { (expected, actual) ->
            val offset = Duration.between(expected, actual).abs().seconds
            assertTrue(offset <= vector.toleranceSeconds, "$message — ${offset}s off")
        }
        candidates.forEach { candidate ->
            assertEquals(detector.version, candidate.detectorVersion, vector.name)
            assertTrue(candidate.startedAt >= vector.detectFrom, "${vector.name}: candidate before detectFrom")
        }
    }

    private fun goldenDirectory(): File {
        val url = checkNotNull(javaClass.getResource("/golden")) { "golden/ missing from test resources" }
        return File(url.toURI())
    }

    private companion object {
        const val MIN_VECTORS = 2
    }
}

class NaiveStressDetectorGoldenTest : StressDetectorGoldenTest() {
    override fun detector(): StressDetector = NaiveStressDetector()
}
