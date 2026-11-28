package pl.thelpy.wear.arousal.engine

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.wear.arousal.engine.GoldenFiles.doubleRows
import pl.thelpy.wear.arousal.engine.GoldenFiles.doubles
import pl.thelpy.wear.arousal.engine.GoldenFiles.ints
import pl.thelpy.wear.arousal.engine.GoldenFiles.longs
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/*
 * The numeric primitives against the Python reference (golden/numerics.json.gz and golden/constants.json, generated
 * by generate_golden.py from numpy, pandas and scipy). Exact where the reference is exact, else within 1e-12 relative.
 */
class NumericsGoldenTest {
    private val numerics = GoldenFiles.json("numerics.json.gz")

    @Test
    fun gridOffsetsAreExact() {
        for (case in numerics.section("grid")) {
            val tLast = case.field("t_last_s").number()
            val offsets = GridResample.gridOffsetsNs(tLast, case.field("step_s").number())
            assertArrayEquals("grid t_last=$tLast", case.field("offsets_ns").longs(), offsets)
        }
    }

    @Test
    fun resampleMatchesPandas() {
        var worst = 0.0
        for (case in numerics.section("resample")) {
            val result =
                GridResample.resample(
                    case.field("ts_ns").longs(),
                    case.field("values").doubleRows(),
                    case.field("step_s").number(),
                )
            assertArrayEquals("resample grid_ns", case.field("grid_ns").longs(), result.gridNs)
            val expected = case.field("out").doubleRows()
            worst = max(worst, assertClose("resample", expected, result.columns, 1e-12))
        }
        println("numerics resample: max |diff| = $worst")
    }

    @Test
    fun sosfilterMatchesScipy() {
        var worst = 0.0
        for (case in numerics.section("sosfilt")) {
            val filter =
                when (case.field("filter").jsonPrimitive.content) {
                    "gravity" -> SosFilter.GRAVITY_LOWPASS
                    else -> SosFilter.PPG_BANDPASS
                }
            val y = filter.causal(case.field("x").doubles())
            worst = max(worst, assertClose("sosfilt", arrayOf(case.field("y").doubles()), arrayOf(y), 1e-12))
        }
        println("numerics sosfilt: max |diff| = $worst")
    }

    @Test
    fun findPeaksAreExact() {
        val cases = numerics.section("find_peaks")
        assertEquals(90, cases.size)
        for (case in cases) {
            val peaks =
                FindPeaks.find(
                    case.field("x").doubles(),
                    case.field("distance").jsonPrimitive.int,
                    case.field("prominence").number(),
                )
            val note = case.field("note").jsonPrimitive.content
            assertArrayEquals("find_peaks $note", case.field("peaks").ints(), peaks)
        }
    }

    @Test
    fun statsMatchNumpy() {
        var worst = 0.0
        for (case in numerics.section("stats")) {
            val x = case.field("x").doubles()
            val actual =
                listOf(
                    "mean" to NpMath.mean(x),
                    "std0" to NpMath.std(x, 0),
                    "std1" to NpMath.std(x, 1),
                    "p10" to NpMath.percentile(x, 10.0),
                    "p50" to NpMath.percentile(x, 50.0),
                    "p90" to NpMath.percentile(x, 90.0),
                    "median" to NpMath.median(x),
                )
            for ((key, value) in actual) {
                val expected = case.field(key).number()
                worst = max(worst, assertScalar("stats $key n=${x.size}", expected, value, 1e-12))
            }
        }
        println("numerics stats: max |diff| = $worst")
    }

    @Test
    fun groupVariancesMatchPandas() {
        var worst = 0.0
        for (case in numerics.section("group_var")) {
            val ts = case.field("ts_ns").longs()
            val values = case.field("values").doubles()
            val var0 = GroupStats.secondVariances(ts, values, ddof = 0, dropNaN = false)
            val std1 = GroupStats.secondVariances(ts, values, ddof = 1, dropNaN = false)
            assertArrayEquals("group keys", case.field("keys_ns").longs(), var0.secondsNs)
            assertArrayEquals("group keys ddof1", case.field("keys_ns").longs(), std1.secondsNs)
            val std1Values = DoubleArray(std1.variance.size) { sqrt(std1.variance[it]) }
            val expectedVar0 = case.field("var0").doubles()
            val expectedStd1 = case.field("std1").doubles()
            worst = max(worst, assertClose("group var0", arrayOf(expectedVar0), arrayOf(var0.variance), 1e-12))
            worst = max(worst, assertClose("group std1", arrayOf(expectedStd1), arrayOf(std1Values), 1e-12))
        }
        println("numerics group_var: max |diff| = $worst")
    }

    @Test
    fun nearestRankIsExact() {
        for (case in numerics.section("nearest_rank")) {
            val x = case.field("x").doubles()
            val actual = NpMath.nearestRank(x, case.field("p").number())
            assertScalar("nearest_rank n=${x.size}", case.field("value").number(), actual, 0.0)
        }
    }

    @Test
    fun embeddedConstantsEqualGolden() {
        val constants = GoldenFiles.json("constants.json")
        assertExact("sos_gravity", constants.field("sos_gravity").doubleRows(), SosFilter.SOS_GRAVITY)
        assertExact("sos_gravity_zi", constants.field("sos_gravity_zi").doubleRows(), SosFilter.SOS_GRAVITY_ZI)
        assertExact("sos_ppg", constants.field("sos_ppg").doubleRows(), SosFilter.SOS_PPG)
        assertExact("sos_ppg_zi", constants.field("sos_ppg_zi").doubleRows(), SosFilter.SOS_PPG_ZI)
    }

    private fun JsonElement.field(key: String): JsonElement = jsonObject.getValue(key)

    private fun JsonElement.number(): Double = if (this is JsonNull) Double.NaN else jsonPrimitive.double

    private fun JsonElement.section(key: String): List<JsonElement> = field(key).jsonArray.toList()

    private fun assertScalar(
        label: String,
        expected: Double,
        actual: Double,
        relTol: Double,
    ): Double = assertClose(label, arrayOf(doubleArrayOf(expected)), arrayOf(doubleArrayOf(actual)), relTol)

    /**
     * NaN exactly where [expected] is NaN, else |diff| <= relTol * max(1, |expected|) for every value.
     * Returns the largest difference over the compared values.
     */
    private fun assertClose(
        label: String,
        expected: Array<DoubleArray>,
        actual: Array<DoubleArray>,
        relTol: Double,
    ): Double {
        assertEquals("$label: rows", expected.size, actual.size)
        var worst = 0.0
        for (r in expected.indices) {
            assertEquals("$label row $r: length", expected[r].size, actual[r].size)
            for (i in expected[r].indices) {
                val e = expected[r][i]
                val a = actual[r][i]
                assertEquals("$label[$r][$i]: NaN", e.isNaN(), a.isNaN())
                if (e.isNaN()) continue
                val diff = abs(a - e)
                assertTrue("$label[$r][$i]: expected $e, got $a", diff <= relTol * max(1.0, abs(e)))
                worst = max(worst, diff)
            }
        }
        return worst
    }

    private fun assertExact(
        label: String,
        expected: Array<DoubleArray>,
        actual: Array<DoubleArray>,
    ) {
        assertEquals("$label: rows", expected.size, actual.size)
        for (r in expected.indices) {
            assertEquals("$label row $r: length", expected[r].size, actual[r].size)
            for (i in expected[r].indices) {
                val e = expected[r][i]
                val a = actual[r][i]
                assertTrue("$label[$r][$i]: expected $e, got $a", e == a)
            }
        }
    }
}
