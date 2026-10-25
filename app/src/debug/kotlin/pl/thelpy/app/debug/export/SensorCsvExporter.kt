package pl.thelpy.app.debug.export

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import pl.thelpy.app.debug.export.RawSampleCsv.Kind
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.data.repository.SensorRepository
import java.io.File
import java.io.Writer
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import javax.inject.Inject

/** One written file of an export, shared through [uri] (content URI of [DebugExportFileProvider]). */
internal data class ExportFile(
    val uri: Uri,
    val fileName: String,
)

/** A written export: the windows file first, then the raw sample files; row counts without headers. */
internal data class SensorCsvExport(
    val files: List<ExportFile>,
    val rows: Int,
    val ibiRows: Int,
    val edaRows: Int,
    val motionRows: Int,
)

/**
 * Debug builds only (T-065, D-090): writes every stored `sensor_window` row and every raw watch sample still kept (IBI
 * per beat with its status, EDA, motion per second; 7 days, SPEC §7.3) to CSV files in the app cache and returns their
 * content URIs ([DebugExportFileProvider]) for the share sheet. This is the single allowed path for private data to
 * leave the phone (CLAUDE.md), and only after the developer confirms the consent dialog. Older exports are deleted
 * first. Raw samples are read in [RAW_CHUNK] slices so a week of beats never sits in memory at once.
 */
internal class SensorCsvExporter
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val sensorRepository: SensorRepository,
        private val clock: Clock,
        @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) {
        /** `null` when there is neither a window nor a raw sample to export. */
        suspend fun export(): SensorCsvExport? =
            withContext(ioDispatcher) {
                val now = clock.instant()
                // Room stores epoch millis, so Instant.MAX is out of range; nothing is stored in the future.
                val until = now.plus(1, ChronoUnit.DAYS)
                val windows = sensorRepository.windowsBetween(Instant.EPOCH, until)
                val directory = DebugExportFileProvider.exportDirectory(context)
                directory.listFiles()?.forEach(File::delete)
                directory.mkdirs()
                val stamp = FILE_TIME.format(now)

                val windowsFile = File(directory, "thelpy-sensor-windows-$stamp.csv")
                windowsFile.bufferedWriter().use { SensorWindowCsv.write(windows, it) }
                val counts = writeRaw(directory, stamp, from = now.minus(RAW_HISTORY), until = until)
                val files = listOf(windowsFile) + Kind.entries.map { rawFile(directory, it, stamp) }

                if (windows.isEmpty() && counts.values.all { it == 0 }) {
                    files.forEach(File::delete)
                    null
                } else {
                    SensorCsvExport(
                        files = files.map { ExportFile(DebugExportFileProvider.uriFor(context, it), it.name) },
                        rows = windows.size,
                        ibiRows = counts.getValue(Kind.IBI),
                        edaRows = counts.getValue(Kind.EDA),
                        motionRows = counts.getValue(Kind.MOTION),
                    )
                }
            }

        private suspend fun writeRaw(
            directory: File,
            stamp: String,
            from: Instant,
            until: Instant,
        ): Map<Kind, Int> {
            val writers: Map<Kind, Writer> =
                Kind.entries.associateWith { rawFile(directory, it, stamp).bufferedWriter() }
            val counts = Kind.entries.associateWith { 0 }.toMutableMap()
            try {
                writers.forEach { (kind, writer) -> RawSampleCsv.header(kind, writer) }
                var start = from
                while (start.isBefore(until)) {
                    val end = minOf(start.plus(RAW_CHUNK), until)
                    val raw = sensorRepository.rawSamplesBetween(start, end)
                    RawSampleCsv.writeIbi(raw.ibi, writers.getValue(Kind.IBI))
                    RawSampleCsv.writeEda(raw.eda, writers.getValue(Kind.EDA))
                    RawSampleCsv.writeMotion(raw.motion, writers.getValue(Kind.MOTION))
                    counts.merge(Kind.IBI, raw.ibi.size, Int::plus)
                    counts.merge(Kind.EDA, raw.eda.size, Int::plus)
                    counts.merge(Kind.MOTION, raw.motion.size, Int::plus)
                    start = end
                }
            } finally {
                writers.values.forEach(Writer::close)
            }
            return counts
        }

        private fun rawFile(
            directory: File,
            kind: Kind,
            stamp: String,
        ): File = File(directory, "thelpy-sensor-${kind.fileStem}-$stamp.csv")

        companion object {
            /** Directory in the app cache, served by [DebugExportFileProvider]. */
            const val EXPORT_DIRECTORY: String = "debug-export"

            /** Raw samples are kept 7 days (SPEC §7.3); one more day covers clock and retention timing. */
            private val RAW_HISTORY: Duration = Duration.ofDays(8)
            private val RAW_CHUNK: Duration = Duration.ofHours(6)

            private val FILE_TIME: DateTimeFormatter =
                DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
        }
    }
