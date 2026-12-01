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
import pl.thelpy.core.model.RawFileAck
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.model.WatchConnection
import pl.thelpy.core.model.WatchPaths
import pl.thelpy.core.sensors.ArousalVerdictReceiver
import pl.thelpy.core.sensors.RawFileSink
import pl.thelpy.core.sensors.SensorBatchSink
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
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

    /** Arousal test: records each stored file with its content, like `RawWatchFileStore` (by file id). */
    private class FakeRawSink : RawFileSink {
        data class Stored(
            val fileId: UUID,
            val windowStart: Instant,
            val sourceNode: String,
            val content: String,
        )

        val stored = mutableListOf<Stored>()
        val calls = mutableListOf<UUID>()
        override var accepts = true
        var stores = true
        var failure: Exception? = null

        override suspend fun storeRawFile(
            fileId: UUID,
            windowStart: Instant,
            sourceNode: String,
            input: InputStream,
        ): Boolean {
            calls += fileId
            failure?.let { throw it }
            if (!stores) return false
            stored += Stored(fileId, windowStart, sourceNode, input.readBytes().decodeToString())
            return true
        }
    }

    /** An in-memory stream that remembers whether the source closed it. */
    private class TrackingInput : ByteArrayInputStream(ByteArray(0)) {
        var closed = false

        override fun close() {
            closed = true
        }
    }

    /** Arousal test: records each verdict message and, when [ackBytes] is set, acks it (the ack's result is kept). */
    private class FakeVerdictReceiver : ArousalVerdictReceiver {
        data class Received(
            val sourceNodeId: String,
            val payload: String,
        )

        val received = mutableListOf<Received>()
        val ackResults = mutableListOf<Boolean>()
        var ackBytes: ByteArray? = null
        var failure: Exception? = null

        override suspend fun onVerdicts(
            sourceNodeId: String,
            payload: ByteArray,
            ack: suspend (ByteArray) -> Boolean,
        ) {
            received += Received(sourceNodeId, payload.decodeToString())
            failure?.let { throw it }
            ackBytes?.let { ackResults += ack(it) }
        }
    }

    private val sink = FakeSink()
    private val rawSink = FakeRawSink()
    private val messenger = FakeMessenger()

    private fun TestScope.source(
        nodes: WatchNodes = FakeNodes(),
        verdictReceiver: ArousalVerdictReceiver? = null,
    ): WearSensorSource = WearSensorSource(sink, rawSink, messenger, nodes, backgroundScope, verdictReceiver)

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

    private val rawFileId = UUID.fromString("0f6c1a2b-3c4d-4e5f-8a9b-0c1d2e3f4a5b")
    private val rawWindowStart = Instant.parse("2026-03-02T08:00:00Z")
    private val rawPath = "${WatchPaths.RAW_FILE_PREFIX}$rawFileId/${rawWindowStart.toEpochMilli()}"
    private val rawAckPayload = """{"fileId":"$rawFileId"}"""

    private val verdictText = """{"v":1,"verdicts":[]}"""
    private val verdictAckText = """{"v":1,"t":[1764331230000]}"""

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

    @Test
    fun rawFileIsStoredAndAcknowledgedOnTheRawAckPath() =
        runTest {
            val source = source()

            assertEquals(
                MessageOutcome.STORED_AND_ACKED,
                source.onRawChannel("node-a", rawPath, ByteArrayInputStream("ppgr,1\n".encodeToByteArray())),
            )

            assertEquals(
                listOf(FakeRawSink.Stored(rawFileId, rawWindowStart, "node-a", "ppgr,1\n")),
                rawSink.stored,
            )
            assertEquals(listOf(FakeMessenger.Sent("node-a", WatchPaths.ACK_RAW, rawAckPayload)), messenger.sent)
        }

    @Test
    fun rawPathsAndAckPayloadAreTheContractValues() {
        assertEquals("/thelpy/raw/", WatchPaths.RAW_FILE_PREFIX)
        assertEquals("/thelpy/ack-raw", WatchPaths.ACK_RAW)
        assertEquals(
            """{"fileId":"0f6c1a2b-3c4d-4e5f-8a9b-0c1d2e3f4a5b"}""",
            WatchMessageCodec.encodeRawAck(RawFileAck(rawFileId)).decodeToString(),
        )
    }

    @Test
    fun rawFileTheSinkCouldNotStoreIsNotAcknowledged() =
        runTest {
            val source = source()
            rawSink.stores = false

            assertEquals(MessageOutcome.NOT_STORED, source.onRawChannel("node-a", rawPath, TrackingInput()))

            rawSink.stores = true
            rawSink.failure = IOException("disk full")
            assertEquals(MessageOutcome.NOT_STORED, source.onRawChannel("node-a", rawPath, TrackingInput()))

            assertEquals(emptyList<FakeRawSink.Stored>(), rawSink.stored)
            assertEquals(emptyList<FakeMessenger.Sent>(), messenger.sent)
        }

    @Test
    fun failedRawAckKeepsTheStoredFile() =
        runTest {
            val source = source()
            messenger.fails = true

            assertEquals(
                MessageOutcome.STORED_ACK_FAILED,
                source.onRawChannel("node-a", rawPath, TrackingInput()),
            )
            assertEquals(listOf(rawFileId), rawSink.stored.map { it.fileId })
        }

    @Test
    fun malformedRawPathClosesTheStreamWithoutAck() =
        runTest {
            val source = source()
            val minute = rawWindowStart.toEpochMilli()
            listOf(
                "${WatchPaths.RAW_FILE_PREFIX}not-a-uuid/$minute",
                "${WatchPaths.RAW_FILE_PREFIX}${rawFileId.toString().uppercase()}/$minute",
                "${WatchPaths.RAW_FILE_PREFIX}$rawFileId/abc",
                "${WatchPaths.RAW_FILE_PREFIX}$rawFileId",
                "${WatchPaths.RAW_FILE_PREFIX}$rawFileId/$minute/extra",
                "/thelpy/raw-other/$rawFileId/$minute",
            ).forEach { path ->
                val input = TrackingInput()
                assertEquals(MessageOutcome.MALFORMED, source.onRawChannel("node-a", path, input))
                assertTrue(input.closed)
            }

            assertEquals(emptyList<UUID>(), rawSink.calls)
            assertEquals(emptyList<FakeMessenger.Sent>(), messenger.sent)
        }

    @Test
    fun rawChannelsAreIgnoredWhileTheArousalTestIsOff() =
        runTest {
            val source = source()
            rawSink.accepts = false

            assertEquals(MessageOutcome.IGNORED, source.onRawChannel("node-a", rawPath, TrackingInput()))

            assertEquals(emptyList<UUID>(), rawSink.calls)
            assertEquals(emptyList<FakeMessenger.Sent>(), messenger.sent)
        }

    @Test
    fun verdictMessageIsForwardedWithItsNodeAndExactPayload() =
        runTest {
            val receiver = FakeVerdictReceiver()
            val source = source(verdictReceiver = receiver)

            assertEquals(
                MessageOutcome.FORWARDED,
                source.onMessage("node-a", WatchPaths.AROUSAL_VERDICTS, verdictText.encodeToByteArray()),
            )

            assertEquals(listOf(FakeVerdictReceiver.Received("node-a", verdictText)), receiver.received)
            assertEquals(emptyList<FakeMessenger.Sent>(), messenger.sent)
            assertEquals(emptyList<UUID>(), sink.ingestCalls)
        }

    @Test
    fun verdictAckGoesToTheSourceNodeOnTheVerdictAckPathAndReturnsTrue() =
        runTest {
            val receiver = FakeVerdictReceiver().apply { ackBytes = verdictAckText.encodeToByteArray() }
            val source = source(verdictReceiver = receiver)

            source.onMessage("node-a", WatchPaths.AROUSAL_VERDICTS, verdictText.encodeToByteArray())

            assertEquals(listOf(true), receiver.ackResults)
            assertEquals(
                listOf(FakeMessenger.Sent("node-a", WatchPaths.ACK_AROUSAL_VERDICTS, verdictAckText)),
                messenger.sent,
            )
        }

    @Test
    fun failedVerdictAckReturnsFalseAndDoesNotCrash() =
        runTest {
            val receiver = FakeVerdictReceiver().apply { ackBytes = verdictAckText.encodeToByteArray() }
            val source = source(verdictReceiver = receiver)
            messenger.fails = true

            assertEquals(
                MessageOutcome.FORWARDED,
                source.onMessage("node-a", WatchPaths.AROUSAL_VERDICTS, verdictText.encodeToByteArray()),
            )

            assertEquals(listOf(false), receiver.ackResults)
            assertEquals(emptyList<FakeMessenger.Sent>(), messenger.sent)
        }

    @Test
    fun verdictMessageIsIgnoredWithoutAReceiver() =
        runTest {
            val source = source()

            assertEquals(
                MessageOutcome.IGNORED,
                source.onMessage("node-a", WatchPaths.AROUSAL_VERDICTS, verdictText.encodeToByteArray()),
            )

            assertEquals(emptyList<UUID>(), sink.ingestCalls)
            assertEquals(emptyList<FakeMessenger.Sent>(), messenger.sent)
        }

    @Test
    fun throwingVerdictReceiverIsNotStoredAndDoesNotCrash() =
        runTest {
            val receiver = FakeVerdictReceiver().apply { failure = IllegalStateException("database closed") }
            val source = source(verdictReceiver = receiver)

            assertEquals(
                MessageOutcome.NOT_STORED,
                source.onMessage("node-a", WatchPaths.AROUSAL_VERDICTS, verdictText.encodeToByteArray()),
            )

            assertEquals(1, receiver.received.size)
            assertEquals(emptyList<FakeMessenger.Sent>(), messenger.sent)
        }

    @Test
    fun otherPathsDoNotReachTheVerdictReceiver() =
        runTest {
            val receiver = FakeVerdictReceiver().apply { ackBytes = verdictAckText.encodeToByteArray() }
            val source = source(verdictReceiver = receiver)

            assertEquals(
                MessageOutcome.STORED_AND_ACKED,
                source.onMessage("node-a", WatchPaths.SENSOR_BATCH, batchPayload),
            )

            assertEquals(emptyList<FakeVerdictReceiver.Received>(), receiver.received)
            assertEquals(listOf(FakeMessenger.Sent("node-a", WatchPaths.ACK, ackPayload)), messenger.sent)
        }
}
