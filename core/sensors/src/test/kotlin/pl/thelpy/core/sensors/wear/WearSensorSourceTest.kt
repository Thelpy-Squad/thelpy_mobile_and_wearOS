package pl.thelpy.core.sensors.wear

import app.cash.turbine.test
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.model.IbiSample
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.model.WatchConnection
import pl.thelpy.core.model.WatchPaths
import pl.thelpy.core.sensors.SensorBatchSink
import java.io.IOException
import java.time.Instant
import java.util.UUID

class WearSensorSourceTest {
    /** Stores each batch once by id, like `SensorRepository` (receipt table). */
    private class FakeSink : SensorBatchSink {
        val storedIds = mutableListOf<UUID>()
        val ingestCalls = mutableListOf<UUID>()
        val marks = mutableListOf<MomentMarkEvent>()
        var failure: Exception? = null
        var stores = true

        override suspend fun ingest(batch: SensorBatch): Boolean {
            ingestCalls += batch.batchId
            failure?.let { throw it }
            if (!stores) return false
            if (batch.batchId !in storedIds) storedIds += batch.batchId
            return true
        }

        override suspend fun mark(event: MomentMarkEvent) {
            failure?.let { throw it }
            marks += event
        }
    }

    private class FakeMessenger : WatchMessenger {
        data class Sent(
            val nodeId: String,
            val path: String,
            val payload: String,
        )

        val sent = mutableListOf<Sent>()
        var fails = false

        override suspend fun send(
            nodeId: String,
            path: String,
            payload: ByteArray,
        ) {
            if (fails) throw IOException("watch not reachable")
            sent += Sent(nodeId, path, payload.decodeToString())
        }
    }

    private class FakeNodes(
        private val flow: Flow<List<WatchNode>> = MutableSharedFlow(),
    ) : WatchNodes {
        override fun observeReachable(): Flow<List<WatchNode>> = flow
    }

    private val sink = FakeSink()
    private val messenger = FakeMessenger()

    private fun TestScope.source(nodes: WatchNodes = FakeNodes()): WearSensorSource =
        WearSensorSource(sink, messenger, nodes, backgroundScope)

    private val batchId = UUID.fromString("5f0c2a8e-4d1b-4b7a-9a52-2f7f3c1e9b10")
    private val batch =
        SensorBatch(
            batchId = batchId,
            deviceId = "watch-1",
            sentAt = Instant.parse("2026-03-02T08:01:00Z"),
            ibi = listOf(IbiSample(Instant.parse("2026-03-02T08:00:00.812Z"), 812, 0)),
            eda = emptyList(),
            motion = emptyList(),
        )
    private val batchPayload = WatchMessageCodec.encodeBatch(batch)
    private val ackPayload = """{"batchId":"$batchId"}"""

    @Test
    fun storedBatchIsAcknowledgedToTheSendingNode() =
        runTest {
            val source = source()

            source.batches.test {
                val outcome = source.onMessage("node-a", WatchPaths.SENSOR_BATCH, batchPayload)

                assertEquals(MessageOutcome.STORED_AND_ACKED, outcome)
                assertEquals(batch, awaitItem())
            }
            assertEquals(listOf(batchId), sink.storedIds)
            assertEquals(listOf(FakeMessenger.Sent("node-a", WatchPaths.ACK, ackPayload)), messenger.sent)
        }

    @Test
    fun duplicateBatchIsStoredOnceAndAcknowledgedAgain() =
        runTest {
            val source = source()

            repeat(2) { source.onMessage("node-a", WatchPaths.SENSOR_BATCH, batchPayload) }

            assertEquals(listOf(batchId, batchId), sink.ingestCalls)
            assertEquals(listOf(batchId), sink.storedIds)
            assertEquals(2, messenger.sent.size)
            assertTrue(messenger.sent.all { it.path == WatchPaths.ACK && it.payload == ackPayload })
        }

    @Test
    fun batchTheSinkCouldNotStoreIsNotAcknowledged() =
        runTest {
            val source = source()
            sink.stores = false

            assertEquals(MessageOutcome.NOT_STORED, source.onMessage("node-a", WatchPaths.SENSOR_BATCH, batchPayload))

            sink.stores = true
            sink.failure = IllegalStateException("database closed")
            assertEquals(MessageOutcome.NOT_STORED, source.onMessage("node-a", WatchPaths.SENSOR_BATCH, batchPayload))

            assertEquals(emptyList<FakeMessenger.Sent>(), messenger.sent)
        }

    @Test
    fun failedAckDoesNotCrashAndKeepsTheBatch() =
        runTest {
            val source = source()
            messenger.fails = true

            assertEquals(
                MessageOutcome.STORED_ACK_FAILED,
                source.onMessage("node-a", WatchPaths.SENSOR_BATCH, batchPayload),
            )
            assertEquals(listOf(batchId), sink.storedIds)
        }

    @Test
    fun malformedPayloadIsIgnoredWithoutAck() =
        runTest {
            val source = source()

            listOf("", "{}", """{"batchId":"x"}""", "\u0000garbage").forEach { payload ->
                assertEquals(
                    MessageOutcome.MALFORMED,
                    source.onMessage("node-a", WatchPaths.SENSOR_BATCH, payload.encodeToByteArray()),
                )
            }
            assertEquals(
                MessageOutcome.MALFORMED,
                source.onMessage("node-a", WatchPaths.MOMENT_MARK, "{".encodeToByteArray()),
            )

            assertEquals(emptyList<UUID>(), sink.ingestCalls)
            assertEquals(emptyList<MomentMarkEvent>(), sink.marks)
            assertEquals(emptyList<FakeMessenger.Sent>(), messenger.sent)
        }

    @Test
    fun unknownPathsAreIgnored() =
        runTest {
            val source = source()

            listOf(WatchPaths.ACK, "/thelpy/unknown", "/other/sensor-batch").forEach { path ->
                assertEquals(MessageOutcome.IGNORED, source.onMessage("node-a", path, batchPayload))
            }

            assertEquals(emptyList<UUID>(), sink.ingestCalls)
            assertEquals(emptyList<FakeMessenger.Sent>(), messenger.sent)
        }

    @Test
    fun momentMarkGoesToTheSinkWithoutAck() =
        runTest {
            val source = source()
            val mark =
                MomentMarkEvent(
                    UUID.fromString("0b8f2c4e-1111-4a2b-8c3d-000000000001"),
                    Instant.parse("2026-03-02T08:30:00Z"),
                )

            source.marks.test {
                assertEquals(
                    MessageOutcome.MARKED,
                    source.onMessage("node-a", WatchPaths.MOMENT_MARK, WatchMessageCodec.encodeMark(mark)),
                )
                assertEquals(mark, awaitItem())
            }

            assertEquals(listOf(mark), sink.marks)
            assertEquals(emptyList<FakeMessenger.Sent>(), messenger.sent)
        }

    @Test
    fun connectionFollowsReachableWatchesPreferringNearbyOnes() =
        runTest {
            val nodes = MutableSharedFlow<List<WatchNode>>(replay = 1)
            val source = source(FakeNodes(nodes))

            source.connection.test {
                assertEquals(WatchConnection.Disconnected, awaitItem())

                nodes.emit(
                    listOf(
                        WatchNode("cloud", "Cloud node", nearby = false),
                        WatchNode("w8", "Galaxy Watch8", nearby = true),
                    ),
                )
                assertEquals(WatchConnection.Connected("Galaxy Watch8"), awaitItem())

                nodes.emit(emptyList())
                assertEquals(WatchConnection.Disconnected, awaitItem())
            }
        }

    @Test
    fun connectionIsDisconnectedWhenTheDataLayerFails() =
        runTest {
            val source = source(FakeNodes(flow { throw IOException("no Play Services") }))

            source.connection.test {
                assertEquals(WatchConnection.Disconnected, awaitItem())
                expectNoEvents()
            }
        }
}
