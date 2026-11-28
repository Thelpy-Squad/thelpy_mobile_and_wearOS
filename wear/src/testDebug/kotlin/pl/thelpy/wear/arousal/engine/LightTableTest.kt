package pl.thelpy.wear.arousal.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/*
 * The LIGHT table of a step (replay/raw_features.light_one_hz, live semantics): one label per clock second, the last
 * valid sample of the second, held for at most 300 s, and the labels of [t - 150 s, t) that hold a value.
 */
class LightTableTest {
    private val t = 1_000_000_000L
    private val second = 1_000L

    @Test
    fun severalSamplesInOneSecondTheLatestTimestampWins() {
        val buffer = RawBuffer()
        val s = t - 100 * second
        buffer.add1(RawStream.LUX, s + 100, 10.0)
        buffer.add1(RawStream.LUX, s + 700, 20.0)
        buffer.add1(RawStream.LUX, s + 300, 30.0)

        val labels = LightTable.labels(buffer, t)

        assertEquals(20.0, valueAt(labels, s + second), 0.0)
    }

    @Test
    fun equalTimestampsTheLastAddedWins() {
        val buffer = RawBuffer()
        val s = t - 100 * second
        buffer.add1(RawStream.LUX, s + 500, 1.0)
        buffer.add1(RawStream.LUX, s + 500, 2.0)

        assertEquals(2.0, valueAt(LightTable.labels(buffer, t), s + second), 0.0)
    }

    @Test
    fun aSecondWithOnlyNaNGivesNoValueOfItsOwn() {
        val buffer = RawBuffer()
        buffer.add1(RawStream.LUX, t - 120 * second, 7.0)
        buffer.add1(RawStream.LUX, t - 110 * second, 9.0)
        buffer.add1(RawStream.LUX, t - 100 * second + 500, Double.NaN)

        val labels = LightTable.labels(buffer, t)

        assertEquals(7.0, valueAt(labels, t - 119 * second), 0.0)
        assertEquals(9.0, valueAt(labels, t - 109 * second), 0.0)
        assertEquals(9.0, valueAt(labels, t - 99 * second), 0.0)
    }

    @Test
    fun aValueIsHeldForAtMost300Seconds() {
        val buffer = RawBuffer()
        buffer.add1(RawStream.LUX, t - 450 * second, 5.0)

        val labels = LightTable.labels(buffer, t)

        assertArrayEquals(longArrayOf(t - 150 * second, t - 149 * second), labels.labelsMs)
        assertArrayEquals(doubleArrayOf(5.0, 5.0), labels.lux, 0.0)
    }

    @Test
    fun labelsAreInsideTheWindowOnly() {
        val buffer = RawBuffer()
        for (k in 451 downTo 1) buffer.add1(RawStream.LUX, t - k * second + 10, k.toDouble())
        buffer.add1(RawStream.LUX, t - second, 99.0)

        val labels = LightTable.labels(buffer, t)

        assertEquals(150, labels.size)
        assertEquals(t - 150 * second, labels.labelsMs.first())
        assertEquals(t - second, labels.labelsMs.last())
        assertTrue(labels.labelsMs.all { it >= t - 150 * second && it < t })
    }

    @Test
    fun negativeLuxIsClippedToZeroInTheFeatures() {
        val buffer = RawBuffer()
        buffer.add1(RawStream.LUX, t - 10 * second, -5.0)

        val features = WindowFeatures.compute(buffer, t)

        assertEquals(0.0, features.getValue("light_mean_pre"), 0.0)
        assertEquals(0.0, features.getValue("light_std_pre"), 0.0)
        assertEquals(9.0 / 150.0, features.getValue("cov_LIGHT_pre"), 1e-12)
    }

    private fun valueAt(
        labels: LightLabels,
        labelMs: Long,
    ): Double {
        val index = labels.labelsMs.indexOf(labelMs)
        assertTrue("no label at $labelMs", index >= 0)
        return labels.lux[index]
    }
}
