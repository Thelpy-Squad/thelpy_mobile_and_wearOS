package pl.thelpy.app.debug.export

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.data.repository.SensorRepository
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import javax.inject.Inject

/** A written export, shared through [uri] (content URI of [DebugExportFileProvider]). */
internal data class SensorCsvExport(
    val uri: Uri,
    val fileName: String,
    val rows: Int,
)

/**
 * Debug builds only (T-065): writes every stored `sensor_window` row to a CSV file in the app cache and returns a
 * content URI ([DebugExportFileProvider]) for the share sheet. This is the single allowed path for private data to
 * leave the phone (CLAUDE.md), and only after the developer confirms the consent dialog. Older exports are deleted
 * first, so at most one file lies in the cache.
 */
internal class SensorCsvExporter
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val sensorRepository: SensorRepository,
        private val clock: Clock,
        @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) {
        /** `null` when there is no window to export. */
        suspend fun export(): SensorCsvExport? =
            withContext(ioDispatcher) {
                val now = clock.instant()
                // Room stores epoch millis, so Instant.MAX is out of range; windows never start in the future.
                val windows = sensorRepository.windowsBetween(Instant.EPOCH, now.plus(1, ChronoUnit.DAYS))
                val directory = DebugExportFileProvider.exportDirectory(context)
                directory.listFiles()?.forEach(File::delete)
                if (windows.isEmpty()) return@withContext null

                directory.mkdirs()
                val file = File(directory, "thelpy-sensor-windows-${FILE_TIME.format(now)}.csv")
                file.bufferedWriter().use { SensorWindowCsv.write(windows, it) }
                SensorCsvExport(
                    uri = DebugExportFileProvider.uriFor(context, file),
                    fileName = file.name,
                    rows = windows.size,
                )
            }

        companion object {
            /** Directory in the app cache, served by [DebugExportFileProvider]. */
            const val EXPORT_DIRECTORY: String = "debug-export"

            private val FILE_TIME: DateTimeFormatter =
                DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
        }
    }
