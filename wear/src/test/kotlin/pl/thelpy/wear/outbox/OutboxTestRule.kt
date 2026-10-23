package pl.thelpy.wear.outbox

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import org.junit.rules.ExternalResource
import pl.thelpy.core.model.IbiSample
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Instant
import java.util.UUID
import kotlin.coroutines.CoroutineContext

/**
 * In-memory [OutboxDatabase] (Robolectric) with one [BatchOutbox] on a [TestClock]. With [queryContext] (a test
 * dispatcher) Room runs its queries on the test scheduler, so virtual time covers them.
 */
internal class OutboxTestRule(
    val clock: TestClock = TestClock(),
    private val queryContext: CoroutineContext? = null,
) : ExternalResource() {
    private var database: OutboxDatabase? = null
    private var current: BatchOutbox? = null

    val outbox: BatchOutbox get() = checkNotNull(current)

    override fun before() {
        val builder =
            Room
                .inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), OutboxDatabase::class.java)
                .allowMainThreadQueries()
        queryContext?.let(builder::setQueryCoroutineContext)
        val db = builder.build()
        database = db
        current = BatchOutbox(db.outboxDao(), clock)
    }

    override fun after() {
        database?.close()
        database = null
        current = null
    }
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
