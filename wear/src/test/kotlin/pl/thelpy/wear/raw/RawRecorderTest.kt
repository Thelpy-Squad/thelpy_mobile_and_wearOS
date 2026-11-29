package pl.thelpy.wear.raw

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.wear.batch.SequentialIds
import pl.thelpy.wear.outbox.OutboxTestRule
import pl.thelpy.wear.outbox.RawDirectory
import pl.thelpy.wear.sensing.EdaReading
import pl.thelpy.wear.sensing.HrReading
import pl.thelpy.wear.sensing.SensorReading
import java.io.File
import java.time.Instant
import java.util.zip.GZIPInputStream

/** Arousal test: the minute files of the raw recorder (one file per minute, header, rows, battery row, cleanup). */
@RunWith(AndroidJUnit4::class)
internal class RawRecorderTest {
    @get:Rule
    val db = OutboxTestRule()

    private val clock get() = db.clock
    private var battery: BatteryState? = BatteryState(percent = 87, charging = true)

    private val recorder by lazy {
        RawRecorder(
            clock,
            BatteryLevelSource { battery },
            db.rawOutbox,
            RawDirectory(db.rawFolder),
            SequentialIds(),
            Dispatchers.Unconfined,
        )
    }

    private val minute = Instant.parse("2026-11-25T08:00:00Z")

    @Test
    fun aMinuteIsOneFileWithTheHeaderItsRowsAndTheBatteryRowLast() =
        runTest {
            clock.setTo(minute.plusMillis(1_000))
            val first = hr(clock.instant(), 812)
            recorder.add(first)
            clock.setTo(minute.plusSeconds(59))
            val second = eda(clock.instant(), 0.75f)
            recorder.add(second)
            clock.setTo(minute.plusSeconds(60))
            recorder.add(hr(clock.instant(), 790))
            recorder.closeNow()

            val files = storedLines()

            assertEquals(2, files.size)
            assertEquals(
                listOf(RAW_HEADER) + rawRows(first) + rawRows(second) +
                    batteryRow(minute.plusSeconds(60).toEpochMilli(), 87, true),
                files[0],
            )
            assertEquals(
                listOf(RAW_HEADER) + rawRows(hr(minute.plusSeconds(60), 790)) +
                    batteryRow(minute.plusSeconds(60).toEpochMilli(), 87, true),
                files[1],
            )
        }

    @Test
    fun aMinuteWithoutABatteryReadingHasNoBatteryRow() =
        runTest {
            battery = null
            clock.setTo(minute)
            recorder.add(hr(clock.instant(), 812))

            recorder.closeNow()

            assertEquals(listOf(RAW_HEADER) + rawRows(hr(minute, 812)), storedLines().single())
        }

    @Test
    fun aMinuteWithoutSensorRowsIsNotStoredAndLeavesNoFile() =
        runTest {
            clock.setTo(minute)
            recorder.add(EdaReading(minute, Float.NaN, status = 0))

            recorder.closeNow()

            assertEquals(emptyList<List<String>>(), storedLines())
            assertEquals(emptyList<String>(), folderNames())
        }

    @Test
    fun discardRemovesTheOpenMinuteAndNothingIsStored() =
        runTest {
            clock.setTo(minute)
            recorder.add(hr(clock.instant(), 812))
            assertTrue(folderNames().single().endsWith(".csv.gz.part"))

            recorder.discard()
            recorder.closeNow()

            assertEquals(emptyList<String>(), folderNames())
            assertEquals(emptyList<List<String>>(), storedLines())
        }

    @Test
    fun closeNowStoresAShortMinuteWithItsBatteryRow() =
        runTest {
            clock.setTo(minute.plusSeconds(20))
            recorder.add(hr(clock.instant(), 812))
            clock.setTo(minute.plusSeconds(25))

            recorder.closeNow()

            assertEquals(
                listOf(RAW_HEADER) + rawRows(hr(minute.plusSeconds(20), 812)) +
                    batteryRow(minute.plusSeconds(25).toEpochMilli(), 87, true),
                storedLines().single(),
            )
        }

    @Test
    fun aClosedMinuteIsClosedByTheFirstCallAfterItsEnd() =
        runTest {
            clock.setTo(minute)
            recorder.add(hr(clock.instant(), 812))

            clock.setTo(minute.plusMillis(59_999))
            recorder.closeIfDue()
            assertEquals(emptyList<List<String>>(), storedLines())

            clock.setTo(minute.plusSeconds(60))
            recorder.closeIfDue()
            assertEquals(1, storedLines().size)
        }

    @Test
    fun leftoverPartFilesAreRemovedWhenTheRecorderStarts() =
        runTest {
            db.rawFolder.mkdirs()
            val leftover = File(db.rawFolder, "old.csv.gz.part").apply { writeText("partial") }

            recorder.closeNow()

            assertFalse(leftover.exists())
        }

    /** The lines of each stored minute file, oldest minute first. */
    private suspend fun storedLines(): List<List<String>> =
        db.rawOutbox.pending().map { row ->
            GZIPInputStream(File(row.path).inputStream()).bufferedReader().use { it.readLines() }
        }

    private fun folderNames(): List<String> =
        db.rawFolder
            .listFiles()
            ?.map { it.name }
            ?.sorted()
            .orEmpty()

    private fun hr(
        ts: Instant,
        ms: Int,
    ): SensorReading = HrReading(ts, ibiMs = listOf(ms), ibiStatus = listOf(0))

    private fun eda(
        ts: Instant,
        value: Float,
    ): SensorReading = EdaReading(ts, value, status = 0)
}
