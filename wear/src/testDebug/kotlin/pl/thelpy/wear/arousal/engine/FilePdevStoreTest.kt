package pl.thelpy.wear.arousal.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.random.Random

/** The file store: what survives a restart, what a torn or foreign file does, and that nothing is left behind. */
internal class FilePdevStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val columns = listOf("a", "b", "c")

    @Test
    fun roundTripSurvivesAReopenAndCreatesTheDirectory() {
        val dir = File(folder.root, "nested/pdev")
        val store = FilePdevStore(dir, columns)
        assertTrue(dir.isDirectory)
        store.setAnchorMs(ANCHOR_MS)
        val rows =
            listOf(
                PdevRow(ANCHOR_MS, doubleArrayOf(1.0, Double.NaN, -3.5)),
                PdevRow(ANCHOR_MS + STEP_MS, doubleArrayOf(0.25, 2.0, Double.NaN)),
            )
        rows.forEach { store.append(it) }
        store.saveMedians(CachedMedians(4, doubleArrayOf(1.5, Double.NaN, 2.0)))

        val reopened = FilePdevStore(dir, columns)
        assertEquals(ANCHOR_MS, reopened.anchorMs())
        assertRows(rows, reopened.readAll())
        val medians = requireNotNull(reopened.cachedMedians())
        assertEquals(4L, medians.slot)
        assertArrayEquals(doubleArrayOf(1.5, Double.NaN, 2.0), medians.medians, 0.0)
    }

    @Test
    fun resumingFromDiskMatchesAnUninterruptedRun() {
        val times = steps()
        val values = randomValues(times.size)
        for (refreshMs in listOf(REFRESH_3_MIN, REFRESH_60_MIN)) {
            val uninterrupted = PersonBaseline(columns, MIN_PRIOR, refreshMs, InMemoryPdevStore())
            val expected = times.indices.map { uninterrupted.deviationsAndRecord(times[it], values[it]) }

            val dir = folder.newFolder("refresh-$refreshMs")
            val before = PersonBaseline(columns, MIN_PRIOR, refreshMs, FilePdevStore(dir, columns))
            val first = (0 until SPLIT).map { before.deviationsAndRecord(times[it], values[it]) }
            val after = PersonBaseline(columns, MIN_PRIOR, refreshMs, FilePdevStore(dir, columns))
            val second = (SPLIT until times.size).map { after.deviationsAndRecord(times[it], values[it]) }

            val actual = first + second
            for (i in times.indices) assertSameValues(expected[i], actual[i])
        }
    }

    @Test
    fun cachedMediansSurviveARestart() {
        val dir = folder.newFolder("cache")
        val store = FilePdevStore(dir, columns)
        store.setAnchorMs(ANCHOR_MS)
        store.saveMedians(CachedMedians(7, doubleArrayOf(0.5, Double.NaN, -2.0)))

        val medians = requireNotNull(FilePdevStore(dir, columns).cachedMedians())
        assertEquals(7L, medians.slot)
        assertArrayEquals(doubleArrayOf(0.5, Double.NaN, -2.0), medians.medians, 0.0)
    }

    @Test
    fun aTornTrailingRecordIsIgnoredAndCutBeforeTheNextAppend() {
        val dir = folder.newFolder("torn")
        val store = FilePdevStore(dir, columns)
        store.setAnchorMs(ANCHOR_MS)
        val first = PdevRow(ANCHOR_MS, doubleArrayOf(1.0, 2.0, 3.0))
        val second = PdevRow(ANCHOR_MS + STEP_MS, doubleArrayOf(4.0, 5.0, 6.0))
        store.append(first)
        store.append(second)
        val valuesFile = File(dir, "pdev-values.bin")
        val wholeBytes = valuesFile.length()
        valuesFile.appendBytes(byteArrayOf(1, 2, 3, 4, 5))

        val reopened = FilePdevStore(dir, columns)
        assertRows(listOf(first, second), reopened.readAll())
        val third = PdevRow(ANCHOR_MS + 2 * STEP_MS, doubleArrayOf(7.0, 8.0, 9.0))
        reopened.append(third)
        assertEquals(wholeBytes + RECORD_BYTES, valuesFile.length())
        assertRows(listOf(first, second, third), FilePdevStore(dir, columns).readAll())
    }

    @Test
    fun metaForOtherColumnsStartsEmpty() {
        val dir = folder.newFolder("columns")
        val store = FilePdevStore(dir, columns)
        store.setAnchorMs(ANCHOR_MS)
        store.append(PdevRow(ANCHOR_MS, doubleArrayOf(1.0, 2.0, 3.0)))
        store.saveMedians(CachedMedians(1, doubleArrayOf(0.0, 0.0, 0.0)))

        val other = FilePdevStore(dir, listOf("a", "b"))
        assertNull(other.anchorMs())
        assertTrue(other.readAll().isEmpty())
        assertNull(other.cachedMedians())
    }

    @Test
    fun clearDeletesTheFiles() {
        val dir = folder.newFolder("clear")
        val store = FilePdevStore(dir, columns)
        store.setAnchorMs(ANCHOR_MS)
        store.append(PdevRow(ANCHOR_MS, doubleArrayOf(1.0, 2.0, 3.0)))
        store.saveMedians(CachedMedians(1, doubleArrayOf(0.0, 0.0, 0.0)))

        store.clear()
        listOf("pdev-meta.txt", "pdev-medians.bin", "pdev-values.bin").forEach {
            assertFalse(File(dir, it).exists())
        }
        assertNull(store.anchorMs())
        assertTrue(store.readAll().isEmpty())
        assertNull(FilePdevStore(dir, columns).anchorMs())
    }

    @Test
    fun noTemporaryFilesAreLeftBehind() {
        val dir = folder.newFolder("tmp")
        val store = FilePdevStore(dir, columns)
        store.setAnchorMs(ANCHOR_MS)
        repeat(3) { store.saveMedians(CachedMedians(it.toLong(), doubleArrayOf(1.0, 2.0, 3.0))) }
        assertEquals(setOf("pdev-meta.txt", "pdev-medians.bin"), dir.list().orEmpty().toSet())
    }

    @Test
    fun appendRejectsAWrongColumnCount() {
        val store = FilePdevStore(folder.newFolder("count"), columns)
        store.setAnchorMs(ANCHOR_MS)
        assertThrows(IllegalArgumentException::class.java) {
            store.append(PdevRow(ANCHOR_MS, doubleArrayOf(1.0)))
        }
    }

    private fun steps(): List<Long> =
        (0 until BEFORE_GAP).map { ANCHOR_MS + it * STEP_MS } +
            (0 until AFTER_GAP).map { ANCHOR_MS + GAP_MS + it * STEP_MS }

    private fun randomValues(count: Int): List<DoubleArray> {
        val random = Random(SEED)
        return List(count) {
            DoubleArray(columns.size) {
                if (random.nextDouble() < MISSING_SHARE) Double.NaN else random.nextDouble() * SCALE
            }
        }
    }

    private fun assertRows(
        expected: List<PdevRow>,
        actual: List<PdevRow>,
    ) {
        assertEquals(expected.map { it.tMs }, actual.map { it.tMs })
        expected.zip(actual).forEach { (e, a) -> assertArrayEquals(e.values, a.values, 0.0) }
    }

    /** Equal values, or both NaN. */
    private fun assertSameValues(
        expected: DoubleArray,
        actual: DoubleArray,
    ) {
        assertEquals(expected.size, actual.size)
        for (c in expected.indices) {
            val e = expected[c]
            val a = actual[c]
            if (e.isNaN()) {
                assertTrue("column $c should be NaN", a.isNaN())
            } else {
                assertEquals("column $c", e, a, 0.0)
            }
        }
    }

    private companion object {
        const val MIN_PRIOR = 5
        const val SEED = 11
        const val SPLIT = 301
        const val STEP_MS = 30_000L
        const val REFRESH_3_MIN = 3 * 60_000L
        const val REFRESH_60_MIN = 60 * 60_000L
        const val GAP_MS = 5 * 3_600_000L
        const val BEFORE_GAP = 400
        const val AFTER_GAP = 300
        const val ANCHOR_MS = 1_700_000_000_000L
        const val RECORD_BYTES = 8 + 8 * 3
        const val MISSING_SHARE = 0.1
        const val SCALE = 10.0
    }
}
