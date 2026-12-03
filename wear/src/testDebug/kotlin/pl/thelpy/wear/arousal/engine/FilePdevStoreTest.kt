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
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import kotlin.random.Random

/** The file store: what survives a restart, what a torn, foreign or corrupt file does, and what is left behind. */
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
        assertRows(rows, reopened)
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
            val expected = times.indices.map { uninterrupted.deviationsAndRecord(times[it], values[it], record = true) }

            val dir = folder.newFolder("refresh-$refreshMs")
            val before = PersonBaseline(columns, MIN_PRIOR, refreshMs, FilePdevStore(dir, columns))
            val first = (0 until SPLIT).map { before.deviationsAndRecord(times[it], values[it], record = true) }
            val after = PersonBaseline(columns, MIN_PRIOR, refreshMs, FilePdevStore(dir, columns))
            val second =
                (SPLIT until times.size).map {
                    after.deviationsAndRecord(
                        times[it],
                        values[it],
                        record = true,
                    )
                }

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
        assertRows(listOf(first, second), reopened)
        val third = PdevRow(ANCHOR_MS + 2 * STEP_MS, doubleArrayOf(7.0, 8.0, 9.0))
        reopened.append(third)
        assertEquals(wholeBytes + RECORD_BYTES, valuesFile.length())
        assertRows(listOf(first, second, third), FilePdevStore(dir, columns))
    }

    @Test
    fun aZeroFilledTailIsCutAtTheFirstInvalidRow() {
        val dir = folder.newFolder("zeros")
        val store = FilePdevStore(dir, columns)
        store.setAnchorMs(ANCHOR_MS)
        val first = PdevRow(ANCHOR_MS, doubleArrayOf(1.0, 2.0, 3.0))
        val second = PdevRow(ANCHOR_MS + STEP_MS, doubleArrayOf(4.0, 5.0, 6.0))
        store.append(first)
        store.append(second)
        val valuesFile = File(dir, "pdev-values.bin")
        val wholeBytes = valuesFile.length()
        valuesFile.appendBytes(ByteArray(RECORD_BYTES))
        valuesFile.appendBytes(record(ANCHOR_MS + 2 * STEP_MS, doubleArrayOf(7.0, 8.0, 9.0)))

        val reopened = FilePdevStore(dir, columns)
        assertRows(listOf(first, second), reopened)
        assertEquals(wholeBytes, valuesFile.length())
    }

    @Test
    fun aFarFutureRowIsCutAndSoIsEverythingAfterIt() {
        val dir = folder.newFolder("future")
        val store = FilePdevStore(dir, columns)
        store.setAnchorMs(ANCHOR_MS)
        val first = PdevRow(ANCHOR_MS, doubleArrayOf(1.0, 2.0, 3.0))
        store.append(first)
        val valuesFile = File(dir, "pdev-values.bin")
        val wholeBytes = valuesFile.length()
        valuesFile.appendBytes(record(ANCHOR_MS + FAR_FUTURE_MS, doubleArrayOf(4.0, 5.0, 6.0)))
        valuesFile.appendBytes(record(ANCHOR_MS + STEP_MS, doubleArrayOf(7.0, 8.0, 9.0)))

        val reopened = FilePdevStore(dir, columns)
        assertRows(listOf(first), reopened)
        assertEquals(wholeBytes, valuesFile.length())
    }

    @Test
    fun aRowBeforeTheAnchorOrOffTheStepGridIsCut() {
        val dir = folder.newFolder("grid")
        val store = FilePdevStore(dir, columns)
        store.setAnchorMs(ANCHOR_MS)
        val first = PdevRow(ANCHOR_MS, doubleArrayOf(1.0, 2.0, 3.0))
        store.append(first)
        val valuesFile = File(dir, "pdev-values.bin")
        val wholeBytes = valuesFile.length()
        valuesFile.appendBytes(record(ANCHOR_MS - STEP_MS, doubleArrayOf(4.0, 5.0, 6.0)))

        assertRows(listOf(first), FilePdevStore(dir, columns))
        assertEquals(wholeBytes, valuesFile.length())

        valuesFile.appendBytes(record(ANCHOR_MS + STEP_MS + 1, doubleArrayOf(7.0, 8.0, 9.0)))
        assertRows(listOf(first), FilePdevStore(dir, columns))
        assertEquals(wholeBytes, valuesFile.length())
    }

    @Test
    fun aCorruptMetaIsMovedAsideAndNotDeleted() {
        val dir = folder.newFolder("corrupt")
        val store = FilePdevStore(dir, columns)
        store.setAnchorMs(ANCHOR_MS)
        store.append(PdevRow(ANCHOR_MS, doubleArrayOf(1.0, 2.0, 3.0)))
        store.saveMedians(CachedMedians(1, doubleArrayOf(0.0, 0.0, 0.0)))
        val values = File(dir, "pdev-values.bin").readBytes()
        File(dir, "pdev-meta.txt").writeText("not a meta file")

        val reopened = FilePdevStore(dir, columns)

        assertNull(reopened.anchorMs())
        assertEquals(0, reopened.rowCount)
        assertNull(reopened.cachedMedians())
        assertEquals("not a meta file", File(dir, "pdev-meta.txt.corrupt-1").readText())
        assertArrayEquals(values, File(dir, "pdev-values.bin.corrupt-1").readBytes())
        assertTrue(File(dir, "pdev-medians.bin.corrupt-1").isFile)
        assertFalse(File(dir, "pdev-values.bin").exists())
    }

    @Test
    fun anEmptyMetaIsMovedAside() {
        val dir = folder.newFolder("empty-meta")
        FilePdevStore(dir, columns).setAnchorMs(ANCHOR_MS)
        File(dir, "pdev-meta.txt").writeText("")

        assertNull(FilePdevStore(dir, columns).anchorMs())
        assertTrue(File(dir, "pdev-meta.txt.corrupt-1").isFile)
    }

    @Test
    fun movedAsideFilesGetTheNextFreeNumber() {
        val dir = folder.newFolder("numbered")
        FilePdevStore(dir, columns)
        File(dir, "pdev-meta.txt").writeText("first")
        FilePdevStore(dir, columns)
        File(dir, "pdev-meta.txt").writeText("second")
        FilePdevStore(dir, columns)

        assertEquals("first", File(dir, "pdev-meta.txt.corrupt-1").readText())
        assertEquals("second", File(dir, "pdev-meta.txt.corrupt-2").readText())
    }

    @Test
    fun metaForOtherColumnsStartsEmptyAndTheOldFilesAreKept() {
        val dir = folder.newFolder("columns")
        val store = FilePdevStore(dir, columns)
        store.setAnchorMs(ANCHOR_MS)
        store.append(PdevRow(ANCHOR_MS, doubleArrayOf(1.0, 2.0, 3.0)))
        store.saveMedians(CachedMedians(1, doubleArrayOf(0.0, 0.0, 0.0)))

        val other = FilePdevStore(dir, listOf("a", "b"))
        assertNull(other.anchorMs())
        assertEquals(0, other.rowCount)
        assertNull(other.cachedMedians())
        assertTrue(File(dir, "pdev-values.bin.corrupt-1").isFile)
        assertTrue(File(dir, "pdev-medians.bin.corrupt-1").isFile)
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
        assertEquals(0, store.rowCount)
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

    @Test
    fun appendRejectsATimeThatIsNotAfterTheLastRow() {
        val store = FilePdevStore(folder.newFolder("order"), columns)
        store.setAnchorMs(ANCHOR_MS)
        store.append(PdevRow(ANCHOR_MS + STEP_MS, doubleArrayOf(1.0, 2.0, 3.0)))
        assertThrows(IllegalArgumentException::class.java) {
            store.append(PdevRow(ANCHOR_MS, doubleArrayOf(1.0, 2.0, 3.0)))
        }
        assertEquals(1, store.rowCount)
    }

    @Test
    fun truncatedRowsStayCutAfterARestart() {
        val dir = folder.newFolder("truncate")
        val store = FilePdevStore(dir, columns)
        store.setAnchorMs(ANCHOR_MS)
        val rows = List(6) { PdevRow(ANCHOR_MS + it * STEP_MS, doubleArrayOf(it.toDouble(), 1.0, 2.0)) }
        rows.forEach { store.append(it) }

        store.truncateFrom(ANCHOR_MS + 4 * STEP_MS)

        assertEquals(4, store.rowCount)
        assertEquals(4L * RECORD_BYTES, File(dir, "pdev-values.bin").length())
        val reopened = FilePdevStore(dir, columns)
        assertRows(rows.take(4), reopened)
        val later = PdevRow(ANCHOR_MS + 4 * STEP_MS, doubleArrayOf(9.0, 9.0, 9.0))
        reopened.append(later)
        assertRows(rows.take(4) + later, FilePdevStore(dir, columns))
    }

    @Test
    fun truncationDropsTheCachedMediansForGood() {
        val dir = folder.newFolder("invalidate")
        val store = FilePdevStore(dir, columns)
        store.setAnchorMs(ANCHOR_MS)
        store.append(PdevRow(ANCHOR_MS, doubleArrayOf(1.0, 2.0, 3.0)))
        store.saveMedians(CachedMedians(3, doubleArrayOf(1.0, 2.0, 3.0)))

        store.truncateFrom(ANCHOR_MS + STEP_MS)

        assertNull(store.cachedMedians())
        assertNull(FilePdevStore(dir, columns).cachedMedians())
        assertRows(listOf(PdevRow(ANCHOR_MS, doubleArrayOf(1.0, 2.0, 3.0))), FilePdevStore(dir, columns))
    }

    @Test
    fun aFormatOneStoreIsDiscardedOnceAndTheVerdictOutboxIsKept() {
        val dir = folder.newFolder("format-1")
        writeFormatOneStore(dir)
        val outbox = "{\"t\":1}\n".toByteArray()
        File(dir, "verdicts.json").writeBytes(outbox)

        val reopened = FilePdevStore(dir, columns)

        assertEquals(0, reopened.rowCount)
        assertNull(reopened.anchorMs())
        assertNull(reopened.cachedMedians())
        assertTrue(dir.list().orEmpty().none { it.contains(".corrupt-") })
        assertTrue(File(dir, "pdev-meta.txt").readText().startsWith("format=2\n"))
        assertFalse(File(dir, "pdev-values.bin").exists())
        assertFalse(File(dir, "pdev-medians.bin").exists())
        assertArrayEquals(outbox, File(dir, "verdicts.json").readBytes())
    }

    @Test
    fun theFormatOneResetHappensOnceAndLaterRowsAreKept() {
        val dir = folder.newFolder("format-1-once")
        writeFormatOneStore(dir)
        val first = FilePdevStore(dir, columns)
        first.setAnchorMs(ANCHOR_MS)
        val row = PdevRow(ANCHOR_MS, doubleArrayOf(1.0, 2.0, 3.0))
        first.append(row)

        val reopened = FilePdevStore(dir, columns)

        assertEquals(ANCHOR_MS, reopened.anchorMs())
        assertRows(listOf(row), reopened)
        assertTrue(File(dir, "pdev-meta.txt").readText().startsWith("format=2\n"))
    }

    @Test
    fun aFormatOneResetThatCrashedAfterDeletingTheValuesRunsAgainCleanly() {
        val dir = folder.newFolder("format-1-crashed")
        writeFormatOneMeta(dir)
        File(dir, "pdev-medians.bin").writeBytes(record(1L, doubleArrayOf(0.5, 0.5, 0.5)))

        val reopened = FilePdevStore(dir, columns)

        assertNull(reopened.anchorMs())
        assertEquals(0, reopened.rowCount)
        assertNull(reopened.cachedMedians())
        assertTrue(dir.list().orEmpty().none { it.contains(".corrupt-") })
        assertFalse(File(dir, "pdev-medians.bin").exists())
        assertTrue(File(dir, "pdev-meta.txt").readText().startsWith("format=2\n"))
    }

    @Test
    fun aFormatOneResetThatCannotDeleteAFileFailsAndKeepsTheFormatOneMeta() {
        val dir = folder.newFolder("format-1-undeletable")
        writeFormatOneMeta(dir)
        val values = File(dir, "pdev-values.bin")
        assertTrue(values.mkdir())
        File(values, "stuck.bin").writeBytes(ByteArray(1))

        val error = assertThrows(IOException::class.java) { FilePdevStore(dir, columns) }

        assertEquals("cannot delete pdev-values.bin", error.message)
        assertTrue(File(dir, "pdev-meta.txt").readText().startsWith("format=1\n"))
    }

    @Test
    fun aForeignFormatMetaIsMovedAsideAndNotDeleted() {
        val dir = folder.newFolder("format-7")
        val meta = "format=7\nanchor=$ANCHOR_MS\n" + columns.joinToString("") { "column=$it\n" }
        File(dir, "pdev-meta.txt").writeText(meta)

        val reopened = FilePdevStore(dir, columns)

        assertNull(reopened.anchorMs())
        assertEquals(0, reopened.rowCount)
        assertEquals(meta, File(dir, "pdev-meta.txt.corrupt-1").readText())
        assertTrue(File(dir, "pdev-meta.txt").readText().startsWith("format=2\n"))
    }

    /** A format-1 store as the field test left it: a meta with an anchor, three rows and one medians record. */
    private fun writeFormatOneStore(dir: File) {
        writeFormatOneMeta(dir)
        val rows = (0 until 3).map { record(ANCHOR_MS + it * STEP_MS, doubleArrayOf(1.0, 2.0, 3.0)) }
        File(dir, "pdev-values.bin").writeBytes(rows.reduce { all, row -> all + row })
        File(dir, "pdev-medians.bin").writeBytes(record(1L, doubleArrayOf(0.5, 0.5, 0.5)))
    }

    private fun writeFormatOneMeta(dir: File) {
        val meta = "format=1\nanchor=$ANCHOR_MS\n" + columns.joinToString("") { "column=$it\n" }
        File(dir, "pdev-meta.txt").writeText(meta)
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

    /** One pdev-values.bin record, as the store writes it. */
    private fun record(
        tMs: Long,
        values: DoubleArray,
    ): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeLong(tMs)
            values.forEach { out.writeDouble(it) }
        }
        return bytes.toByteArray()
    }

    private fun assertRows(
        expected: List<PdevRow>,
        actual: PdevStore,
    ) {
        assertEquals(expected.size, actual.rowCount)
        expected.forEachIndexed { i, row ->
            assertEquals(row.tMs, actual.timeAt(i))
            assertArrayEquals(row.values, DoubleArray(columns.size) { actual.valueAt(it, i) }, 0.0)
        }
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

        /** On the 30 s grid and the minute grid. */
        const val ANCHOR_MS = 1_700_000_040_000L
        const val FAR_FUTURE_MS = 401L * 86_400_000L
        const val RECORD_BYTES = 8 + 8 * 3
        const val MISSING_SHARE = 0.1
        const val SCALE = 10.0
    }
}
