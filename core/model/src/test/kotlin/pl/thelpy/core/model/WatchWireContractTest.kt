package pl.thelpy.core.model

import kotlinx.serialization.KSerializer
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import pl.thelpy.core.testing.jvm.WearContractExamples
import java.time.Instant
import java.util.UUID

/** Golden wire format of the watch ↔ phone messages (W-003, `contracts/wear`). */
class WatchWireContractTest {
    @Test
    fun encodedExamplesMatchTheGoldenFixturesByteForByte() {
        if (WearContractExamples.recording()) WearContractExamples.record()

        WearContractExamples.encoded().forEach { (name, json) ->
            assertArrayEquals(json.encodeToByteArray(), WearContractExamples.read(name), name)
        }
    }

    @Test
    fun fixturesDecodeBackToTheExamples() {
        assertEquals(
            WearContractExamples.batch,
            decode(SensorBatch.serializer(), WearContractExamples.SENSOR_BATCH_FILE),
        )
        assertEquals(
            WearContractExamples.mark,
            decode(MomentMarkEvent.serializer(), WearContractExamples.MOMENT_MARK_FILE),
        )
        assertEquals(WearContractExamples.ack, decode(SensorBatchAck.serializer(), WearContractExamples.ACK_FILE))
    }

    @Test
    fun wireFormatKeepsIsoInstantsUuidStringsAndOmitsDefaults() {
        val batch =
            SensorBatch(
                batchId = UUID.fromString("5f0c2a8e-4d1b-4b7a-9a52-2f7f3c1e9b10"),
                deviceId = "watch-1",
                sentAt = Instant.parse("2026-03-02T08:01:00Z"),
                ibi = listOf(IbiSample(Instant.parse("2026-03-02T08:00:00.812Z"), 812, 0)),
            )

        assertEquals(
            """{"batchId":"5f0c2a8e-4d1b-4b7a-9a52-2f7f3c1e9b10","deviceId":"watch-1",""" +
                """"sentAt":"2026-03-02T08:01:00Z","ibi":[{"ts":"2026-03-02T08:00:00.812Z","ms":812,"status":0}]}""",
            ThelpyWireJson.encodeToString(SensorBatch.serializer(), batch),
        )
        assertEquals(
            """{"ts":"2026-03-02T08:00:00Z","value":2.5}""",
            ThelpyWireJson.encodeToString(
                EdaSample.serializer(),
                EdaSample(Instant.parse("2026-03-02T08:00:00Z"), 2.5f),
            ),
        )
    }

    @Test
    fun edaStatusIsOptionalAndUnknownFieldsAreIgnored() {
        val eda =
            ThelpyWireJson.decodeFromString(
                EdaSample.serializer(),
                """{"ts":"2026-03-02T08:00:00Z","value":2.5,"quality":"good"}""",
            )

        assertEquals(EdaSample(Instant.parse("2026-03-02T08:00:00Z"), 2.5f, status = null), eda)
    }

    @Test
    fun watchPathsAndCapabilities() {
        assertEquals("thelpy_phone", WatchPaths.CAP_PHONE)
        assertEquals("thelpy_watch", WatchPaths.CAP_WATCH)
    }

    @Test
    fun arousalVerdictPathsAreTheContractValues() {
        assertEquals("/thelpy/arousal/verdicts", WatchPaths.AROUSAL_VERDICTS)
        assertEquals("/thelpy/ack/arousal-verdicts", WatchPaths.ACK_AROUSAL_VERDICTS)
    }

    private fun <T> decode(
        serializer: KSerializer<T>,
        name: String,
    ): T = ThelpyWireJson.decodeFromString(serializer, WearContractExamples.read(name).decodeToString())
}
