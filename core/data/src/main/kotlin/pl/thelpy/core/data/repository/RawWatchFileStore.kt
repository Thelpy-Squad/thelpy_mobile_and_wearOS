package pl.thelpy.core.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import pl.thelpy.core.common.ArousalTestEnabled
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.common.appResultOf
import pl.thelpy.core.data.battery.PhoneBatteryLog
import pl.thelpy.core.database.ThelpyDatabase
import pl.thelpy.core.database.dao.RawWatchFileDao
import pl.thelpy.core.database.model.RawWatchFileEntity
import pl.thelpy.core.sensors.RawFileSink
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.zip.GZIPInputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Arousal field test (debug builds only): keeps the raw per-minute watch files received over a channel as
 * `<filesDir>/arousal-raw/<windowStartMs>_<fileId>.csv.gz`, indexed by `raw_watch_file` (kept 30 days,
 * `RetentionWorker`). A file is kept only when it is a complete gzip CSV with the header of the export format
 * document (`uni-ml-project/docs/test-export-format.md`); anything else is deleted and the watch resends it. Like
 * batches, a file is discarded unread when the sensor-data consent is off, and it is stored once by its file id.
 * Delete-all ([eraseAll]) waits for a store in progress and refuses files for [ERASE_QUIET_PERIOD] after it.
 */
@Singleton
@Suppress("LongParameterList") // Storage, the flag, the consent, the battery log, the clock and the dispatcher.
internal class RawWatchFileStore
    @Inject
    constructor(
        @ApplicationContext context: Context,
        database: ThelpyDatabase,
        @param:ArousalTestEnabled private val isEnabled: Boolean,
        private val settingsRepository: SettingsRepository,
        private val phoneBatteryLog: PhoneBatteryLog,
        private val clock: Clock,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : RawFileSink {
        private val dir = File(context.filesDir, DIR_NAME)
        private val files: RawWatchFileDao = database.rawWatchFileDao()
        private val storeLock = Mutex()

        /** When [eraseAll] last ran: files arriving within [ERASE_QUIET_PERIOD] after it are refused. */
        @Volatile private var erasedAt: Instant? = null

        override val accepts: Boolean get() = isEnabled

        override suspend fun storeRawFile(
            fileId: UUID,
            windowStart: Instant,
            sourceNode: String,
            input: InputStream,
        ): Boolean =
            storeLock.withLock {
                when {
                    // Delete-all has just run and the consent is not cleared yet: refuse the file, so the watch keeps
                    // it and resends it later, when the cleared consent discards it. Nothing is acknowledged.
                    refusedAfterErase() -> {
                        withContext(ioDispatcher) { appResultOf { input.drain() } }
                        false
                    }

                    // Stored already (the watch resent it after a lost ack): drain the stream, report it handled.
                    files.get(fileId.toString()) != null -> {
                        withContext(ioDispatcher) { discard(input) }
                    }

                    // Without the consent the file is discarded unread, as batches are. An unreadable consent throws:
                    // nothing is stored and the watch keeps the file.
                    !settingsRepository.settings
                        .first()
                        .consents.sensorData -> {
                        withContext(ioDispatcher) { discard(input) }
                    }

                    else -> {
                        storeNew(fileId, windowStart, sourceNode, input)
                    }
                }
            }

        /**
         * Delete-all (P31): removes every raw file on disk, indexed or orphaned, and the directory. It waits for a
         * store in progress, so a file being received cannot survive the erase.
         */
        internal suspend fun eraseAll() {
            storeLock.withLock {
                val indexed = files.all()
                withContext(ioDispatcher) {
                    indexed.forEach { File(it.path).delete() }
                    dir.deleteRecursively()
                }
                erasedAt = clock.instant()
            }
        }

        private fun refusedAfterErase(): Boolean =
            erasedAt?.let { clock.instant().isBefore(it.plus(ERASE_QUIET_PERIOD)) } ?: false

        /** Drains [input] without keeping it and reports the file handled. Blocking: run it on [ioDispatcher]. */
        private fun discard(input: InputStream): Boolean {
            appResultOf { input.drain() }
            return true
        }

        /** Copies the file to disk, checks it and indexes it. */
        private suspend fun storeNew(
            fileId: UUID,
            windowStart: Instant,
            sourceNode: String,
            input: InputStream,
        ): Boolean {
            val target = File(dir, "${windowStart.toEpochMilli()}_$fileId$SUFFIX")
            val bytes = withContext(ioDispatcher) { writeValidFile(input, target) } ?: return false
            val row =
                RawWatchFileEntity(
                    fileId = fileId.toString(),
                    windowStart = windowStart,
                    receivedAt = clock.instant(),
                    sourceNode = sourceNode,
                    bytes = bytes,
                    path = target.absolutePath,
                )
            return index(row, target)
        }

        /** Indexes [row] for [target]. When the row cannot be stored, the file goes too, so the two agree. */
        private suspend fun index(
            row: RawWatchFileEntity,
            target: File,
        ): Boolean {
            val indexed = appResultOf { files.insert(row) }.isSuccess
            if (indexed) {
                appResultOf { phoneBatteryLog.sample() }
            } else {
                withContext(ioDispatcher) { target.delete() }
            }
            return indexed
        }

        /**
         * Copies [input] to `<target>.part`, checks it and renames it to [target]. Returns the size of the stored file,
         * or `null` when the file is not valid or the disk fails; no part file is left behind either way.
         */
        private fun writeValidFile(
            input: InputStream,
            target: File,
        ): Long? {
            val part = File(dir, "${target.name}$PART_SUFFIX")
            val bytes =
                try {
                    dir.mkdirs()
                    part.outputStream().use { input.copyTo(it) }
                    if (part.isValidRawCsv() && part.renameTo(target)) target.length() else null
                } catch (_: IOException) {
                    null
                }
            part.delete()
            return bytes
        }

        internal companion object {
            internal const val DIR_NAME = "arousal-raw"
            internal const val SUFFIX = ".csv.gz"
            internal const val PART_SUFFIX = ".part"

            /** Delete-all clears the consent after the erasers; files arriving meanwhile are refused, not stored. */
            internal val ERASE_QUIET_PERIOD: Duration = Duration.ofMinutes(1)
        }
    }

/** The header of the export format document: `stream,ts,v0,…,v15` (18 columns). */
private val RAW_HEADER: String = (listOf("stream", "ts") + (0..15).map { "v$it" }).joinToString(",")

/**
 * True when the file is a complete gzip CSV whose first line is the raw header. Throws [IOException] when corrupt.
 * The file stream is closed even when `GZIPInputStream` rejects the header (an empty file), so the caller can delete
 * the part file (an open file cannot be deleted on Windows).
 */
private fun File.isValidRawCsv(): Boolean =
    inputStream().buffered().use { raw ->
        GZIPInputStream(raw).bufferedReader().use { reader ->
            val header = reader.readLine()
            reader.forEachLine {}
            header == RAW_HEADER
        }
    }

/** Reads the stream to its end and discards it. */
private fun InputStream.drain() {
    val buffer = ByteArray(DRAIN_BUFFER_BYTES)
    var count = read(buffer)
    while (count >= 0) count = read(buffer)
}

private const val DRAIN_BUFFER_BYTES = 8 * 1024
