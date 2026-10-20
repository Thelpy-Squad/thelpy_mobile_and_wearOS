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
import pl.thelpy.core.model.SensorWindow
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
            assertEquals("content", second.uri.scheme)
            assertEquals(DebugExportFileProvider.authority(context), second.uri.authority)
            val files = exportDirectory.listFiles().orEmpty().map { it.name }
            assertEquals(listOf(second.fileName), files)
            assertTrue(first.fileName != second.fileName)
            val csv = File(exportDirectory, second.fileName).readText()
            assertEquals(SensorWindowCsv.HEADER + "\n2026-03-02T08:00:00Z,37.269,74.932,2.008,0.023,true\n", csv)
        }

    private fun TestScope.exporter() =
        SensorCsvExporter(context, repository, clock, StandardTestDispatcher(testScheduler))

    private companion object {
        val WINDOW = SensorWindow(Instant.parse("2026-03-02T08:00:00Z"), 37.269, 74.932, 2.008, 0.023, valid = true)
    }
}
