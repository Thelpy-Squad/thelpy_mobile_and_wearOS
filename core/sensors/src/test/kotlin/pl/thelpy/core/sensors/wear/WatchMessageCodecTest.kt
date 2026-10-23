package pl.thelpy.core.sensors.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.thelpy.core.model.EdaSample
import pl.thelpy.core.model.IbiSample
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.MotionSample
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.model.SensorBatchAck
import java.time.Instant
import java.util.UUID

class WatchMessageCodecTest {
    private fun bytes(json: String): ByteArray = json.trimIndent().encodeToByteArray()

    @Test
    fun decodesAWatchBatch() {
        val batch =
            WatchMessageCodec.decodeBatch(
                bytes(
                    """
                    {
                      "batchId": "5f0c2a8e-4d1b-4b7a-9a52-2f7f3c1e9b10",
                      "deviceId": "watch-1",
                      "sentAt": "2026-03-02T08:01:00Z",
                      "ibi": [
                        {"ts": "2026-03-02T08:00:00.812Z", "ms": 812, "status": 0},
                        {"ts": "2026-03-02T08:00:01.610Z", "ms": 798, "status": 1}
                      ],
                      "eda": [{"ts": "2026-03-02T08:00:00Z", "value": 2.5}],
                      "motion": [{"ts": "2026-03-02T08:00:00Z", "variance": 0.25}]
                    }
                    """,
                ),
            )

        assertEquals(
            SensorBatch(
                batchId = UUID.fromString("5f0c2a8e-4d1b-4b7a-9a52-2f7f3c1e9b10"),
                deviceId = "watch-1",
                sentAt = Instant.parse("2026-03-02T08:01:00Z"),
                ibi =
                    listOf(
                        IbiSample(Instant.parse("2026-03-02T08:00:00.812Z"), 812, 0),
                        IbiSample(Instant.parse("2026-03-02T08:00:01.610Z"), 798, 1),
                    ),
                eda = listOf(EdaSample(Instant.parse("2026-03-02T08:00:00Z"), 2.5f)),
                motion = listOf(MotionSample(Instant.parse("2026-03-02T08:00:00Z"), 0.25f)),
            ),
            batch,
        )
    }

    @Test
    fun unknownFieldsAreIgnoredAndEdaMotionAreOptional() {
        val batch =
            WatchMessageCodec.decodeBatch(
                bytes(
                    """
                    {"batchId":"5f0c2a8e-4d1b-4b7a-9a52-2f7f3c1e9b10","deviceId":"watch-1",
                     "sentAt":"2026-03-02T08:01:00Z","ibi":[],"schema":2,"battery":0.8}
                    """,
                ),
            )

        assertEquals(emptyList<EdaSample>(), batch?.eda)
        assertEquals(emptyList<MotionSample>(), batch?.motion)
    }

    @Test
    fun edaStatusIsPassedThroughWhenPresent() {
        val batch =
            WatchMessageCodec.decodeBatch(
                bytes(
                    """
                    {"batchId":"5f0c2a8e-4d1b-4b7a-9a52-2f7f3c1e9b10","deviceId":"watch-1",
                     "sentAt":"2026-03-02T08:01:00Z","ibi":[],
                     "eda":[{"ts":"2026-03-02T08:00:00Z","value":2.5,"status":1},{"ts":"2026-03-02T08:00:01Z","value":2.4}]}
                    """,
                ),
            )

        assertEquals(
            listOf(
                EdaSample(Instant.parse("2026-03-02T08:00:00Z"), 2.5f, status = 1),
                EdaSample(Instant.parse("2026-03-02T08:00:01Z"), 2.4f, status = null),
            ),
            batch?.eda,
        )
    }

    @Test
    fun roundTripsBatchesAndMarks() {
        val batch =
            SensorBatch(
                batchId = UUID.randomUUID(),
                deviceId = "watch-1",
                sentAt = Instant.parse("2026-03-02T08:01:00Z"),
                ibi = listOf(IbiSample(Instant.parse("2026-03-02T08:00:00.812Z"), 812, 0)),
                eda = listOf(EdaSample(Instant.parse("2026-03-02T08:00:00Z"), 2.5f)),
                motion = listOf(MotionSample(Instant.parse("2026-03-02T08:00:00Z"), 0.25f)),
            )
        val mark = MomentMarkEvent(UUID.randomUUID(), Instant.parse("2026-03-02T08:30:00Z"))

        assertEquals(batch, WatchMessageCodec.decodeBatch(WatchMessageCodec.encodeBatch(batch)))
        assertEquals(mark, WatchMessageCodec.decodeMark(WatchMessageCodec.encodeMark(mark)))
    }

    @Test
    fun decodesAMomentMark() {
        val mark =
            WatchMessageCodec.decodeMark(
                bytes("""{"id":"0b8f2c4e-1111-4a2b-8c3d-000000000001","ts":"2026-03-02T08:30:00Z"}"""),
            )

        assertEquals(
            MomentMarkEvent(
                UUID.fromString("0b8f2c4e-1111-4a2b-8c3d-000000000001"),
                Instant.parse("2026-03-02T08:30:00Z"),
            ),
            mark,
        )
    }

    @Test
    fun encodesTheAck() {
        val id = UUID.fromString("5f0c2a8e-4d1b-4b7a-9a52-2f7f3c1e9b10")

        assertEquals(
            """{"batchId":"5f0c2a8e-4d1b-4b7a-9a52-2f7f3c1e9b10"}""",
            WatchMessageCodec.encodeAck(SensorBatchAck(id)).decodeToString(),
        )
    }

    @Test
    fun malformedBatchesDecodeToNull() {
        val valid = """"deviceId":"watch-1","sentAt":"2026-03-02T08:01:00Z","ibi":[]"""
        val id = """"batchId":"5f0c2a8e-4d1b-4b7a-9a52-2f7f3c1e9b10""""
        val malformed =
            listOf(
                "",
                "not json",
                "[]",
                "{$valid}", // no batchId
                """{"batchId":"not-a-uuid",$valid}""",
                """{$id,"deviceId":"watch-1","sentAt":"yesterday","ibi":[]}""",
                """{$id,"deviceId":" ","sentAt":"2026-03-02T08:01:00Z","ibi":[]}""",
                """{$id,"deviceId":"watch-1","sentAt":"2026-03-02T08:01:00Z"}""", // no ibi
                """{$id,$valid,"eda":[{"ts":"2026-03-02T08:00:00Z","value":null}]}""",
                """{$id,$valid,"eda":[{"ts":"2026-03-02T08:00:00Z","value":1e39}]}""",
                """{$id,$valid,"motion":[{"ts":"2026-03-02T08:00:00Z","variance":-1e40}]}""",
                """{$id,$valid,"eda":[{"ts":"2026-03-02T08:00:00Z","value":2.0,"status":"ok"}]}""",
                """{$id,"deviceId":"watch-1","sentAt":"2026-03-02T08:01:00Z","ibi":[{"ts":"x","ms":800,"status":0}]}""",
                """{$id,"deviceId":"watch-1","sentAt":"2026-03-02T08:01:00Z","ibi":[{"ts":"2026-03-02T08:00:00Z","ms":"a","status":0}]}""",
            )

        malformed.forEach { json -> assertNull(json, WatchMessageCodec.decodeBatch(json.encodeToByteArray())) }
        assertNull(WatchMessageCodec.decodeBatch(byteArrayOf(0xC3.toByte(), 0x28)))
    }

    @Test
    fun malformedMarksDecodeToNull() {
        listOf("{}", """{"id":"x","ts":"2026-03-02T08:30:00Z"}""", """{"id":"0b8f2c4e-1111-4a2b-8c3d-000000000001"}""")
            .forEach { json -> assertNull(json, WatchMessageCodec.decodeMark(json.encodeToByteArray())) }
    }
}
