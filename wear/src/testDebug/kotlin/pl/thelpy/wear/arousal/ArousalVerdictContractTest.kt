package pl.thelpy.wear.arousal

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import pl.thelpy.core.testing.jvm.WearContractExamples

/**
 * Arousal field test, watch side of spec §1.1: the verdict message the watch writes is byte-for-byte the golden
 * example the phone decodes (`contracts/wear/arousal-verdicts.example.json`), and the watch reads the phone's golden
 * ack (`arousal-verdicts-ack.example.json`). Plain JUnit; the fixtures are owned by the phone side.
 */
class ArousalVerdictContractTest {
    @Test
    fun encodedVerdictsMatchTheGoldenFixture() {
        assertArrayEquals(WearContractExamples.read(VERDICTS_FILE), ArousalVerdictCodec.encode(EXAMPLE))
    }

    @Test
    fun theGoldenFixtureDecodesToTheExampleVerdicts() {
        assertEquals(EXAMPLE, ArousalVerdictCodec.decode(WearContractExamples.read(VERDICTS_FILE)))
    }

    @Test
    fun theFixtureWithoutHrBpmDecodesWithNoHeartRate() {
        assertEquals(
            EXAMPLE.map { it.copy(hrBpm = null) },
            ArousalVerdictCodec.decode(WearContractExamples.read(VERDICTS_WITHOUT_HR_FILE)),
        )
    }

    @Test
    fun decodesTheGoldenAck() {
        assertEquals(EXAMPLE.map { it.t }, ArousalVerdictCodec.decodeAck(WearContractExamples.read(ACK_FILE)))
        assertArrayEquals(WearContractExamples.read(ACK_FILE), ArousalVerdictCodec.encodeAck(EXAMPLE.map { it.t }))
    }

    private companion object {
        const val VERDICTS_FILE = "arousal-verdicts.example.json"

        /** The verdict message of the build before `hrBpm`: the same verdicts, no `hrBpm` key. */
        const val VERDICTS_WITHOUT_HR_FILE = "arousal-verdicts-without-hr.example.json"
        const val ACK_FILE = "arousal-verdicts-ack.example.json"

        /** One worn, fired verdict with every field, and one not-worn verdict with `p`, `motion` and `hrBpm` null. */
        val EXAMPLE =
            listOf(
                WireVerdict(
                    t = 1_764_331_230_000L,
                    p = 0.5321468723,
                    fired = true,
                    worn = true,
                    onWrist = true,
                    imputed = 3,
                    motion = 0.0123,
                    model = "app_field",
                    version = "step7-2026-11-25",
                    computeMs = 14,
                    hrBpm = 72.4,
                ),
                WireVerdict(
                    t = 1_764_331_260_000L,
                    p = null,
                    fired = false,
                    worn = false,
                    onWrist = false,
                    imputed = 41,
                    motion = null,
                    model = "app_field",
                    version = "step7-2026-11-25",
                    computeMs = 9,
                    hrBpm = null,
                ),
            )
    }
}
