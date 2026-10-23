package pl.thelpy.wear.link

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.model.ThelpyWireJson
import pl.thelpy.core.testing.jvm.WearContractExamples
import pl.thelpy.core.testing.jvm.WearContractExamples.ACK_FILE
import pl.thelpy.core.testing.jvm.WearContractExamples.MOMENT_MARK_FILE
import pl.thelpy.core.testing.jvm.WearContractExamples.SENSOR_BATCH_FILE

/**
 * W-003, watch side: what the watch sends is byte-for-byte the golden fixtures in `contracts/wear` (which the phone
 * decodes in its own test), and the watch reads the golden ack. Plain JUnit.
 */
class WireContractTest {
    @Test
    fun encodedBatchMatchesTheGoldenFixture() {
        val expected = WearContractExamples.read(SENSOR_BATCH_FILE)

        assertArrayEquals(
            expected,
            ThelpyWireJson.encodeToString(SensorBatch.serializer(), WearContractExamples.batch).encodeToByteArray(),
        )
        assertArrayEquals(expected, WireMessages.encodeBatch(WearContractExamples.batch).encodeToByteArray())
    }

    @Test
    fun encodedMarkMatchesTheGoldenFixture() {
        val expected = WearContractExamples.read(MOMENT_MARK_FILE)

        assertArrayEquals(
            expected,
            ThelpyWireJson.encodeToString(MomentMarkEvent.serializer(), WearContractExamples.mark).encodeToByteArray(),
        )
        assertArrayEquals(expected, WireMessages.encodeMark(WearContractExamples.mark).encodeToByteArray())
    }

    @Test
    fun decodesTheGoldenAck() {
        assertEquals(WearContractExamples.ack, WireMessages.decodeAck(WearContractExamples.read(ACK_FILE)))
    }

    @Test
    fun malformedAckIsIgnored() {
        assertNull(WireMessages.decodeAck("not json".encodeToByteArray()))
        assertNull(WireMessages.decodeAck("""{"batchId":"not-a-uuid"}""".encodeToByteArray()))
        assertNull(WireMessages.decodeAck("{}".encodeToByteArray()))
    }
}
