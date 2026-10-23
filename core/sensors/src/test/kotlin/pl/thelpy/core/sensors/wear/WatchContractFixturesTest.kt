package pl.thelpy.core.sensors.wear

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import pl.thelpy.core.model.SensorBatchAck
import pl.thelpy.core.testing.jvm.WearContractExamples

/** The phone reads the golden watch messages in `contracts/wear` (W-003) and answers with the golden ack. */
class WatchContractFixturesTest {
    @Test
    fun decodesTheGoldenSensorBatch() {
        val batch = WatchMessageCodec.decodeBatch(WearContractExamples.read(WearContractExamples.SENSOR_BATCH_FILE))

        assertEquals(WearContractExamples.batch, batch)
    }

    @Test
    fun decodesTheGoldenMomentMark() {
        val mark = WatchMessageCodec.decodeMark(WearContractExamples.read(WearContractExamples.MOMENT_MARK_FILE))

        assertEquals(WearContractExamples.mark, mark)
    }

    @Test
    fun encodesTheGoldenAck() {
        val ack = WatchMessageCodec.encodeAck(SensorBatchAck(WearContractExamples.batch.batchId))

        assertArrayEquals(WearContractExamples.read(WearContractExamples.ACK_FILE), ack)
    }

    @Test
    fun encodesBatchesAndMarksExactlyAsTheGoldenFixtures() {
        assertArrayEquals(
            WearContractExamples.read(WearContractExamples.SENSOR_BATCH_FILE),
            WatchMessageCodec.encodeBatch(WearContractExamples.batch),
        )
        assertArrayEquals(
            WearContractExamples.read(WearContractExamples.MOMENT_MARK_FILE),
            WatchMessageCodec.encodeMark(WearContractExamples.mark),
        )
    }
}
