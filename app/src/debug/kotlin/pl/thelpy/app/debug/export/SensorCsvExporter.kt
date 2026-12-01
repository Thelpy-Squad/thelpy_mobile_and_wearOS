package pl.thelpy.app.debug.export

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import pl.thelpy.app.BuildConfig
import pl.thelpy.app.debug.export.RawSampleCsv.Kind
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.SensorRepository
import pl.thelpy.core.model.RawWatchFile
import pl.thelpy.core.model.SensorWindow
import java.io.BufferedOutputStream
import java.io.File
import java.io.OutputStreamWriter
import java.io.Writer
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject

/** One written file of an export, shared through [uri] (content URI of [DebugExportFileProvider]). */
internal data class ExportFile(
    val uri: Uri,
    val fileName: String,
)

/**
 * A written export: the windows file first, then the raw sample files; row counts without headers. With the arousal
 * test on, the export is one zip ([files] holds only that file, [mimeType] is `application/zip`).
 */
internal data class SensorCsvExport(
    val files: List<ExportFile>,
    val rows: Int,
    val ibiRows: Int,
    val edaRows: Int,
    val motionRows: Int,
    val mimeType: String = SensorCsvExportActivity.CSV_MIME_TYPE,
)

/**
 * Debug builds only (T-065, D-090): writes every stored `sensor_window` row and every raw watch sample still kept (IBI
 * per beat with its status, EDA, motion per second; 7 days, SPEC §7.3) to CSV files in the app cache and returns their
 * content URIs ([DebugExportFileProvider]) for the share sheet. This is the single allowed path for private data to
 * leave the phone (CLAUDE.md), and only after the developer confirms the consent dialog. Older exports are deleted
 * first. Raw samples are read in [RAW_CHUNK] slices so a week of beats never sits in memory at once.
 *
 * Arousal test on (`BuildConfig.AROUSAL_TEST`): the same tables go into one zip `thelpy-arousal-<stamp>.zip` with the
 * survey rows, moments, battery samples, the raw watch files, the watch model's verdicts (`model_verdicts.csv`) and a
 * manifest (format: `ArousalCsv`, the format document
 * `uni-ml-project/docs/test-export-format.md`). Raw samples are kept 30 days on this branch, so the history is 31 days.
 */
internal class SensorCsvExporter
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val sensorRepository: SensorRepository,
        private val arousalTest: ArousalTestRepository,
        private val momentRepository: MomentRepository,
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
                if (arousalTest.enabled) {
                    exportZip(directory, stamp, now, until, windows)
                } else {
                    exportCsvFiles(directory, stamp, now, until, windows)
                }
            }

        private suspend fun exportCsvFiles(
            directory: File,
            stamp: String,
            now: Instant,
            until: Instant,
            windows: List<SensorWindow>,
        ): SensorCsvExport? {
            val windowsFile = File(directory, "thelpy-sensor-windows-$stamp.csv")
            windowsFile.bufferedWriter().use { SensorWindowCsv.write(windows, it) }
            val counts = writeRaw(directory, stamp, from = now.minus(RAW_HISTORY), until = until)
            val files = listOf(windowsFile) + Kind.entries.map { rawFile(directory, it, stamp) }

            return if (windows.isEmpty() && counts.values.all { it == 0 }) {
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

        private suspend fun exportZip(
            directory: File,
            stamp: String,
            now: Instant,
            until: Instant,
            windows: List<SensorWindow>,
        ): SensorCsvExport? {
            val zipFile = File(directory, "thelpy-arousal-$stamp.zip")
            val moments = momentRepository.moments.first()
            val survey = arousalTest.allResponses()
            val battery = arousalTest.batteryBetween(Instant.EPOCH, until)
            val rawFiles = arousalTest.rawFilesBetween(Instant.EPOCH, until)
            val verdicts = arousalTest.verdictsBetween(Instant.EPOCH, until)
            // A raw file is listed even when it is gone from disk; only the files that exist get an entry.
            val onDisk = rawFiles.filter { File(it.path).isFile }.map { it.fileId }.toSet()
            val rawFrom = now.minus(RAW_HISTORY_TEST)
            val counts =
                ZipOutputStream(BufferedOutputStream(zipFile.outputStream())).use { zip ->
                    zip.manifestEntry(now, arousalTest.enabled, installAt(), RAW_RETENTION_DAYS)
                    zip.csvEntry("sensor_windows.csv") { SensorWindowCsv.write(windows, it) }
                    val raw = Kind.entries.associateWith { zip.rawEntry(it, from = rawFrom, until = until) }
                    zip.csvEntry("moments.csv") { ArousalCsv.writeMoments(moments, it) }
                    zip.csvEntry("survey_responses.csv") { ArousalCsv.writeSurvey(survey, it) }
                    zip.csvEntry("phone_battery.csv") { ArousalCsv.writeBattery(battery, it) }
                    zip.csvEntry("raw_files.csv") { out ->
                        ArousalCsv.writeRawFiles(
                            files = rawFiles,
                            entryName = { file -> rawEntryName(file).takeIf { file.fileId in onDisk } },
                            out = out,
                        )
                    }
                    zip.csvEntry("model_verdicts.csv") { ArousalCsv.writeModelVerdicts(verdicts, it) }
                    rawFiles.filter { it.fileId in onDisk }.forEach {
                        zip.storedEntry(rawEntryName(it), File(it.path))
                    }
                    raw
                }

            val empty =
                windows.isEmpty() &&
                    counts.values.all { it == 0 } &&
                    moments.isEmpty() &&
                    survey.isEmpty() &&
                    battery.isEmpty() &&
                    rawFiles.isEmpty() &&
                    verdicts.isEmpty()
            return if (empty) {
                zipFile.delete()
                null
            } else {
                SensorCsvExport(
                    files = listOf(ExportFile(DebugExportFileProvider.uriFor(context, zipFile), zipFile.name)),
                    rows = windows.size,
                    ibiRows = counts.getValue(Kind.IBI),
                    edaRows = counts.getValue(Kind.EDA),
                    motionRows = counts.getValue(Kind.MOTION),
                    mimeType = SensorCsvExportActivity.ZIP_MIME_TYPE,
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

        /**
         * One raw kind (`ibi.csv`, `eda.csv`, `motion.csv`) as a zip entry, read in [RAW_CHUNK] slices. The entries of
         * a zip cannot interleave, so each kind is read in its own pass.
         */
        private suspend fun ZipOutputStream.rawEntry(
            kind: Kind,
            from: Instant,
            until: Instant,
        ): Int {
            putNextEntry(ZipEntry("${kind.fileStem}.csv"))
            val writer = OutputStreamWriter(this, Charsets.UTF_8)
            RawSampleCsv.header(kind, writer)
            var count = 0
            var start = from
            while (start.isBefore(until)) {
                val end = minOf(start.plus(RAW_CHUNK), until)
                val raw = sensorRepository.rawSamplesBetween(start, end)
                count +=
                    when (kind) {
                        Kind.IBI -> raw.ibi.also { RawSampleCsv.writeIbi(it, writer) }.size
                        Kind.EDA -> raw.eda.also { RawSampleCsv.writeEda(it, writer) }.size
                        Kind.MOTION -> raw.motion.also { RawSampleCsv.writeMotion(it, writer) }.size
                    }
                start = end
            }
            writer.flush()
            closeEntry()
            return count
        }

        /** One CSV entry. The writer is flushed, not closed: closing it would close the zip. */
        private fun ZipOutputStream.csvEntry(
            name: String,
            write: (Appendable) -> Unit,
        ) {
            putNextEntry(ZipEntry(name))
            val writer = OutputStreamWriter(this, Charsets.UTF_8)
            write(writer)
            writer.flush()
            closeEntry()
        }

        /**
         * A raw watch file, stored without compression because it is gzip already. The CRC and the size go into the
         * entry before the copy, as a stored entry requires.
         */
        private fun ZipOutputStream.storedEntry(
            name: String,
            file: File,
        ) {
            val checksum = CRC32()
            var byteCount = 0L
            file.inputStream().use { input ->
                val buffer = ByteArray(COPY_BUFFER)
                var read = input.read(buffer)
                while (read >= 0) {
                    checksum.update(buffer, 0, read)
                    byteCount += read
                    read = input.read(buffer)
                }
            }
            val entry =
                ZipEntry(name).apply {
                    method = ZipEntry.STORED
                    size = byteCount
                    compressedSize = byteCount
                    crc = checksum.value
                }
            putNextEntry(entry)
            file.inputStream().use { it.copyTo(this) }
            closeEntry()
        }

        /** `raw/<windowStartMs>_<fileId>.csv.gz`: the path of a raw watch file inside the zip. */
        private fun rawEntryName(file: RawWatchFile): String =
            "raw/${file.windowStart.toEpochMilli()}_${file.fileId}.csv.gz"

        /**
         * `firstInstallTime` of the phone app (manifest `install_at`); `null` when the platform does not report it.
         */
        private fun installAt(): Instant? =
            runCatching {
                val manager = context.packageManager
                val info =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        manager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
                    } else {
                        @Suppress("DEPRECATION")
                        manager.getPackageInfo(context.packageName, 0)
                    }
                Instant.ofEpochMilli(info.firstInstallTime)
            }.getOrNull()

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

            /** The arousal test keeps raw samples 30 days (this branch); one more day covers the same timing. */
            private val RAW_HISTORY_TEST: Duration = Duration.ofDays(31)
            private const val RAW_RETENTION_DAYS = 30
            private val RAW_CHUNK: Duration = Duration.ofHours(6)
            private const val COPY_BUFFER = 8 * 1024

            private val FILE_TIME: DateTimeFormatter =
                DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
        }
    }

/** `manifest.csv`: when this export was written, by which build, and the retention it was written under. */
private fun ZipOutputStream.manifestEntry(
    exportedAt: Instant,
    branchFlag: Boolean,
    installAt: Instant?,
    retentionDays: Int,
) {
    putNextEntry(ZipEntry("manifest.csv"))
    val writer = OutputStreamWriter(this, Charsets.UTF_8)
    val manifest = ExportManifest(exportedAt, BuildConfig.VERSION_NAME, branchFlag, installAt, retentionDays)
    ArousalCsv.writeManifest(manifest, writer)
    writer.flush()
    closeEntry()
}
