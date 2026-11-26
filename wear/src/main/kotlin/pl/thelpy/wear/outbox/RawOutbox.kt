package pl.thelpy.wear.outbox

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.thelpy.wear.WearConfig
import java.io.File
import java.time.Clock
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Folder of the raw minute files (arousal test): `<noBackupFilesDir>/raw-outbox`. Holds the finished `<fileId>.csv.gz`
 * files and, while a minute is open, its `<fileId>.csv.gz.part` ([pl.thelpy.wear.raw.RawRecorder]).
 */
internal class RawDirectory(
    val root: File,
)

/** A finished raw minute file, closed and renamed, not yet in the outbox: [file] holds [bytes] bytes. */
internal data class RawFile(
    val fileId: UUID,
    val windowStart: Instant,
    val file: File,
    val bytes: Long,
)

/**
 * Raw minute files waiting for the phone (arousal test, debug builds only). Same contract as [BatchOutbox]: a file is
 * deleted only when the phone acks it ([acknowledge]); [prune] deletes files older than the 24 h retention and counts
 * them as dropped, and also finished files without a row that are that old (a minute closed as the process died);
 * [clear] ("Usuń dane z zegarka") deletes every file, and a file closed before a clear is deleted instead of stored
 * ([store], with the same generation check as the batches).
 */
@Suppress("TooManyFunctions") // One operation per raw file action (store, read, attempt, ack, retention, delete).
@Singleton
internal class RawOutbox
    @Inject
    constructor(
        private val dao: OutboxDao,
        private val clock: Clock,
        private val directory: RawDirectory,
    ) {
        /** Guards [generation] together with the inserts and the clear. */
        private val writeLock = Mutex()

        @Volatile private var generation: Long = 0

        /**
         * Closes a minute with [close] (the recorder) and stores the file it returns, unless the raw data was deleted
         * ([clear]) after [close] began: then the file is deleted. `true` when a file was stored.
         */
        suspend fun store(close: suspend () -> RawFile?): Boolean {
            val closedIn = generation
            val raw = close() ?: return false
            return writeLock.withLock {
                var inserted = false
                try {
                    if (closedIn == generation) {
                        dao.insertRawFile(
                            PendingRawFile(
                                fileId = raw.fileId.toString(),
                                windowStart = raw.windowStart,
                                path = raw.file.absolutePath,
                                bytes = raw.bytes,
                                createdAt = clock.instant(),
                            ),
                        )
                        inserted = true
                        // After the insert: the file is indexed, so the orphan sweep cannot take a minute closed late.
                        prune()
                    }
                } finally {
                    if (!inserted) raw.file.delete()
                }
                inserted
            }
        }

        /**
         * Pending raw files, oldest data first. A row whose file is gone is dropped here, so it cannot block the
         * queue behind it.
         */
        suspend fun pending(): List<PendingRawFile> {
            prune()
            return dao.rawFiles().mapNotNull { row ->
                if (File(row.path).isFile) {
                    row
                } else {
                    dao.deleteRawFile(row.fileId)
                    null
                }
            }
        }

        /** Start of the oldest pending raw minute, `null` when none waits. */
        suspend fun oldestWindowStart(): Instant? {
            prune()
            return dao.oldestRawWindowStart()
        }

        /** One more send of [fileId] (attempts + 1, last attempt now). */
        suspend fun recordAttempt(fileId: String) {
            dao.recordRawAttempt(fileId, clock.instant())
        }

        /** The phone stored [fileId]: deletes its row and file; `false` when it was not pending (repeated ack). */
        suspend fun acknowledge(fileId: UUID): Boolean {
            val row = dao.removeRawFile(fileId.toString()) ?: return false
            File(row.path).delete()
            return true
        }

        /**
         * Deletes what was stored more than 24 h ago (rows and files) and counts it as dropped. Also deletes finished
         * files without a row whose last write is that old: a minute closed right before the process died, between its
         * rename and its row. The open `.part` file does not end with [RAW_FILE_SUFFIX] and is kept. Called under
         * [writeLock] by [store], so it must not take that lock.
         */
        suspend fun prune() {
            val cutoff = clock.instant().minus(WearConfig.outboxRetention)
            val expired = dao.pruneRawFiles(cutoff = cutoff)
            expired.forEach { File(it.path).delete() }
            val indexed = dao.rawFiles().mapTo(HashSet()) { it.path }
            directory.root
                .listFiles { file ->
                    file.name.endsWith(RAW_FILE_SUFFIX) &&
                        file.absolutePath !in indexed &&
                        file.lastModified() < cutoff.toEpochMilli()
                }?.forEach { it.delete() }
        }

        /** Raw files waiting, for the status screen. */
        fun observeCount(): Flow<Int> = dao.observeRawFileCount()

        /**
         * Deletes every raw file, its row and the dropped counter ("Usuń dane z zegarka"). A file closed before this is
         * not stored after it ([store]). Finished files left in the folder without a row are removed too; the open
         * `.part` file belongs to the recorder, which drops it on its own discard.
         */
        suspend fun clear() {
            writeLock.withLock {
                generation++
                dao.takeAllRawFiles().forEach { File(it.path).delete() }
                directory.root.listFiles { file -> file.name.endsWith(RAW_FILE_SUFFIX) }?.forEach { it.delete() }
            }
        }
    }

/** Name suffix of a finished raw file: `<fileId>.csv.gz`. The open one adds [RAW_PART_SUFFIX]. */
internal const val RAW_FILE_SUFFIX: String = ".csv.gz"

/** Name suffix of the raw file of an open minute, renamed to [RAW_FILE_SUFFIX] when the minute closes. */
internal const val RAW_PART_SUFFIX: String = ".part"
