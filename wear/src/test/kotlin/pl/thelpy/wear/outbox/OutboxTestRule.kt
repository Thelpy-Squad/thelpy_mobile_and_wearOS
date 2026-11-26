package pl.thelpy.wear.outbox

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import org.junit.rules.ExternalResource
import pl.thelpy.core.model.IbiSample
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.testing.jvm.TestClock
import java.io.File
import java.time.Instant
import java.util.UUID
import kotlin.coroutines.CoroutineContext

/**
 * In-memory [OutboxDatabase] (Robolectric) with one [BatchOutbox] and one [RawOutbox] on a [TestClock]. The raw files
 * go to a fresh folder of this test ([rawFolder]). With [queryContext] (a test dispatcher) Room runs its queries on
 * the test scheduler, so virtual time covers them.
 */
internal class OutboxTestRule(
    val clock: TestClock = TestClock(),
    private val queryContext: CoroutineContext? = null,
) : ExternalResource() {
    private var database: OutboxDatabase? = null
    private var current: BatchOutbox? = null
    private var currentRaw: RawOutbox? = null
    private var directory: RawDirectory? = null

    val outbox: BatchOutbox get() = checkNotNull(current)

    val rawOutbox: RawOutbox get() = checkNotNull(currentRaw)

    /** The folder of this test's raw files (finished and open ones). */
    val rawFolder: File get() = checkNotNull(directory).root

    /** The database's DAO, for the counters the outbox does not expose. */
    val dao: OutboxDao get() = checkNotNull(database).outboxDao()

    override fun before() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val builder =
            Room
                .inMemoryDatabaseBuilder(context, OutboxDatabase::class.java)
                .allowMainThreadQueries()
        queryContext?.let(builder::setQueryCoroutineContext)
        val db = builder.build()
        val folder = RawDirectory(File(context.cacheDir, "raw-${UUID.randomUUID()}"))
        database = db
        directory = folder
        current = BatchOutbox(db.outboxDao(), clock)
        currentRaw = RawOutbox(db.outboxDao(), clock, folder)
    }

    override fun after() {
        database?.close()
        directory?.root?.deleteRecursively()
        database = null
        directory = null
        current = null
        currentRaw = null
    }
}

/** A raw file of [bytes] bytes (the content does not matter to the outbox) in [folder], for [fileId]. */
internal fun rawFileIn(
    folder: File,
    fileId: UUID,
    windowStart: Instant,
    bytes: Int = 16,
): RawFile {
    folder.mkdirs()
    val file = File(folder, "$fileId.csv.gz")
    file.writeBytes(ByteArray(bytes) { it.toByte() })
    return RawFile(fileId = fileId, windowStart = windowStart, file = file, bytes = bytes.toLong())
}

/** A small batch whose window ended at [sentAt]. */
internal fun batchEndingAt(
    sentAt: Instant,
    id: Long,
): SensorBatch =
    SensorBatch(
        batchId = UUID(0, id),
        deviceId = "a7e3f1c2-58d4-4b9e-8f26-0d1c3e5b7a90",
        sentAt = sentAt,
        ibi = listOf(IbiSample(sentAt.minusSeconds(30), ms = 800, status = 0)),
    )
