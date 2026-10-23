package pl.thelpy.wear.outbox

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import org.junit.rules.ExternalResource
import pl.thelpy.core.model.IbiSample
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Instant
import java.util.UUID

/** In-memory [OutboxDatabase] (Robolectric) with a [BatchOutbox] on a [TestClock]. */
internal class OutboxTestRule(
    val clock: TestClock = TestClock(),
) : ExternalResource() {
    private var database: OutboxDatabase? = null

    val outbox: BatchOutbox get() = BatchOutbox(checkNotNull(database).outboxDao(), clock)

    override fun before() {
        database =
            Room
                .inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), OutboxDatabase::class.java)
                .allowMainThreadQueries()
                .build()
    }

    override fun after() {
        database?.close()
        database = null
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
