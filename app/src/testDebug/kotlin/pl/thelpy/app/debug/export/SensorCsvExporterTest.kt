package pl.thelpy.app.debug.export

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.core.data.repository.RawSensorSamples
import pl.thelpy.core.model.EdaSample
import pl.thelpy.core.model.IbiSample
import pl.thelpy.core.model.MotionSample
import pl.thelpy.core.model.SensorWindow
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.fakes.repository.FakeMomentRepository
import pl.thelpy.core.testing.fakes.repository.FakeSensorRepository
import pl.thelpy.core.testing.jvm.TestClock
import java.io.File
import java.time.Duration
import java.time.Instant

/** T-065: the exporter writes one cache file per export (older ones removed) and returns its content URI. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
internal class SensorCsvExporterTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val repository = FakeSensorRepository()
    private val clock = TestClock()
    private val exportDirectory = DebugExportFileProvider.exportDirectory(context)

    @Test
    fun noWindowsWritesNothing() =
        runTest {
            assertNull(exporter().export())
            assertTrue(exportDirectory.listFiles().isNullOrEmpty())
        }

    @Test
    fun exportWritesTheWindowsAndReplacesTheOldFile() =
        runTest {
            repository.windowsFlow.value = listOf(WINDOW)
            val first = requireNotNull(exporter().export())
            clock.advanceBy(Duration.ofMinutes(1))

            val second = requireNotNull(exporter().export())

            assertEquals(1, second.rows)
            val windows = second.files.first()
            assertEquals("content", windows.uri.scheme)
            assertEquals(DebugExportFileProvider.authority(context), windows.uri.authority)
            val files =
                exportDirectory
                    .listFiles()
                    .orEmpty()
                    .map { it.name }
                    .sorted()
            assertEquals(second.files.map { it.fileName }.sorted(), files)
            assertTrue(first.files.first().fileName != windows.fileName)
            val csv = File(exportDirectory, windows.fileName).readText()
            assertEquals(SensorWindowCsv.HEADER + "\n2026-03-02T08:00:00Z,37.269,74.932,2.008,0.023,true\n", csv)
        }

    @Test
    fun exportWritesEveryRawSampleIntoItsOwnFile() =
        runTest {
            // D-090: raw beats with their status, EDA and motion of the last days, with or without windows.
            val ts = clock.instant().minus(Duration.ofDays(2))
            repository.rawSamples =
                RawSensorSamples(
                    ibi = listOf(IbiSample(ts, 812, 0), IbiSample(ts, 1500, 1)),
                    eda = listOf(EdaSample(ts, 2.25f)),
                    motion = listOf(MotionSample(ts, 0.5f)),
                )

            val export = requireNotNull(exporter().export())

            assertEquals(0, export.rows)
            assertEquals(2, export.ibiRows)
            assertEquals(1, export.edaRows)
            assertEquals(1, export.motionRows)
            assertEquals(4, export.files.size)

            fun file(stem: String) =
                File(exportDirectory, export.files.single { "-$stem-" in it.fileName }.fileName).readText()
            assertEquals("ts,ibi_ms,status\n$ts,812,0\n$ts,1500,1\n", file("ibi"))
            assertEquals("ts,value\n$ts,2.25\n", file("eda"))
            assertEquals("ts,variance\n$ts,0.5\n", file("motion"))
        }

    /** The arousal test is off here: the separate CSV files, as before the test. */
    private fun TestScope.exporter() =
        SensorCsvExporter(
            context,
            repository,
            FakeArousalTestRepository(enabled = false),
            FakeMomentRepository(clock),
            clock,
            StandardTestDispatcher(testScheduler),
        )

    private companion object {
        val WINDOW = SensorWindow(Instant.parse("2026-03-02T08:00:00Z"), 37.269, 74.932, 2.008, 0.023, valid = true)
    }
}
