package pl.thelpy.wear.raw

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.wear.batch.UuidGenerator
import pl.thelpy.wear.outbox.RAW_FILE_SUFFIX
import pl.thelpy.wear.outbox.RAW_PART_SUFFIX
import pl.thelpy.wear.outbox.RawDirectory
import pl.thelpy.wear.outbox.RawFile
import pl.thelpy.wear.outbox.RawOutbox
import pl.thelpy.wear.sensing.SensorReading
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStreamWriter
import java.io.Writer
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.zip.GZIPOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Arousal test (debug builds, `feat/arousal-test`): writes the raw readings of each minute into one gzip CSV file
 * (format: `uni-ml-project/docs/test-export-format.md`) and hands it to the [RawOutbox] when the minute is over. The
 * minute logic is the batch builder's ([pl.thelpy.wear.batch.BatchBuilder]): the injected clock's wall time aligned to
 * whole minutes, a minute opened by the first reading of it and closed by the first call after its end. Rows are
 * appended as they arrive, so a minute is never held in memory; closing (battery row, gzip trailer, rename) runs on
 * [io].
 *
 * A failed write (disk full) removes the minute's file, drops the rest of that minute and throws [IOException]; the
 * sensing pipeline catches it and goes on. Every call runs under one mutex, so [discard] never races a write.
 */
@Singleton
internal class RawRecorder
    @Inject
    constructor(
        private val clock: Clock,
        private val battery: BatteryLevelSource,
        private val outbox: RawOutbox,
        private val directory: RawDirectory,
        private val ids: UuidGenerator,
        @param:IoDispatcher private val io: CoroutineDispatcher,
    ) {
        private val mutex = Mutex()
        private var open: OpenMinute? = null

        /** Start of the minute whose file failed: the rest of it is dropped. */
        private var failedMinute: Instant? = null

        /** The row builder of every reading, reused (all calls run under [mutex]). */
        private val line = StringBuilder(RAW_ROW_CAPACITY)

        init {
            // A `.part` file is left only by a process that died mid-minute; this process has none open yet.
            directory.root.listFiles { file -> file.name.endsWith(RAW_PART_SUFFIX) }?.forEach { it.delete() }
        }

        /** Appends [reading] to the open minute, opening one when none is; a due minute is closed first. */
        suspend fun add(reading: SensorReading) {
            mutex.withLock {
                val minute = currentMinute()
                closeDueLocked(minute)
                if (failedMinute == minute) return
                val current =
                    open ?: try {
                        openLocked(minute)
                    } catch (e: IOException) {
                        failedMinute = minute
                        throw e
                    }
                try {
                    current.append(reading, line)
                } catch (e: IOException) {
                    open = null
                    failedMinute = minute
                    current.abandon()
                    throw e
                }
            }
        }

        /** Closes the open minute if its time is over (a tracker that went quiet still yields its last minute). */
        suspend fun closeIfDue() {
            mutex.withLock { closeDueLocked(currentMinute()) }
        }

        /** Closes the open minute now, shorter than a minute (collection stopped). */
        suspend fun closeNow() {
            mutex.withLock {
                val window = open ?: return
                open = null
                outbox.store { finish(window) }
            }
        }

        /** "Usuń dane z zegarka": removes the open minute's file without storing it. */
        @Suppress("RedundantSuspendModifier") // False positive: waits for the mutex (as BatchBuilder.discard).
        suspend fun discard() {
            mutex.withLock {
                open?.abandon()
                open = null
            }
        }

        private suspend fun closeDueLocked(minute: Instant) {
            val window = open ?: return
            if (!minute.isAfter(window.minute)) return
            open = null
            outbox.store { finish(window) }
        }

        private fun openLocked(minute: Instant): OpenMinute {
            directory.root.mkdirs()
            val fileId = ids.next()
            val part = File(directory.root, "$fileId$RAW_FILE_SUFFIX$RAW_PART_SUFFIX")
            val window = OpenMinute(fileId = fileId, minute = minute, part = part, writer = openWriter(part))
            try {
                window.writeLine(RAW_HEADER)
            } catch (e: IOException) {
                window.abandon()
                throw e
            }
            open = window
            return window
        }

        /** The closed minute as a [RawFile], or `null` when it had no sensor rows (deleted, not stored). */
        @Suppress("RedundantSuspendModifier") // False positive: the IO dispatcher is a real suspension point.
        private suspend fun finish(window: OpenMinute): RawFile? =
            withContext(io) {
                if (window.sensorRows == 0) {
                    window.abandon()
                    return@withContext null
                }
                try {
                    battery.read()?.let { state ->
                        window.writeLine(batteryRow(clock.instant().toEpochMilli(), state.percent, state.charging))
                    }
                    window.writer.close()
                    val finished = File(directory.root, "${window.fileId}$RAW_FILE_SUFFIX")
                    if (!window.part.renameTo(finished)) throw IOException("raw minute could not be renamed")
                    RawFile(window.fileId, window.minute, finished, finished.length())
                } catch (e: IOException) {
                    window.abandon()
                    throw e
                }
            }

        private fun currentMinute(): Instant = clock.instant().truncatedTo(ChronoUnit.MINUTES)
    }

/** The file of one minute while it is open: rows go to [writer] as they arrive. */
private class OpenMinute(
    val fileId: UUID,
    val minute: Instant,
    val part: File,
    val writer: Writer,
) {
    /** Sensor rows written (the header and the battery row do not count). */
    var sensorRows: Int = 0
        private set

    /** Writes the rows of [reading], built in [line]; counts them. */
    fun append(
        reading: SensorReading,
        line: StringBuilder,
    ) {
        sensorRows += appendRows(reading, writer, line)
    }

    fun writeLine(line: String) {
        writer.write(line)
        writer.write(NEWLINE)
    }

    /** Closes the stream and removes the file: nothing of this minute is stored. */
    fun abandon() {
        try {
            writer.close()
        } catch (_: IOException) {
            // The file is removed below either way.
        }
        part.delete()
    }
}

/**
 * The gzip CSV stream of an open minute: 64 KiB buffers, so deflate gets large chunks; US-ASCII (every row is ASCII).
 */
private fun openWriter(part: File): Writer {
    val raw = FileOutputStream(part)
    return try {
        BufferedWriter(OutputStreamWriter(GZIPOutputStream(raw, BUFFER), Charsets.US_ASCII), BUFFER)
    } catch (e: IOException) {
        raw.close()
        part.delete()
        throw e
    }
}

private const val BUFFER = 65_536
private const val NEWLINE = "\n"
