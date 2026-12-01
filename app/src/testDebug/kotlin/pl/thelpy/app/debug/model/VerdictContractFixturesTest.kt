package pl.thelpy.app.debug.model

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import pl.thelpy.core.testing.jvm.WearContractExamples

/** The golden verdict messages in `contracts/wear` (arousal test, spec §1.1): decoded, and encoded byte for byte. */
class VerdictContractFixturesTest {
    private val verdictsFile = "arousal-verdicts.example.json"
    private val verdictsWithoutHrFile = "arousal-verdicts-without-hr.example.json"
    private val ackFile = "arousal-verdicts-ack.example.json"

    private val worn =
        WireVerdict(
            t = 1_764_331_230_000,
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
        )
    private val notWorn =
        WireVerdict(
            t = 1_764_331_260_000,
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
        )

    @Test
    fun decodesTheGoldenVerdictMessage() {
        val decoded = VerdictCodec.decode(WearContractExamples.read(verdictsFile))

        assertEquals(listOf(worn, notWorn), decoded?.valid)
        assertEquals(emptyList<Long>(), decoded?.discarded)
        assertEquals(listOf(worn.t, notWorn.t), decoded?.times)
    }

    @Test
    fun decodesTheGoldenMessageOfTheBuildBeforeHrBpmWithNoHeartRate() {
        val decoded = VerdictCodec.decode(WearContractExamples.read(verdictsWithoutHrFile))

        assertEquals(listOf(worn.copy(hrBpm = null), notWorn), decoded?.valid)
    }

    @Test
    fun encodesTheVerdictsExactlyAsTheGoldenFixture() {
        assertArrayEquals(WearContractExamples.read(verdictsFile), VerdictCodec.encode(listOf(worn, notWorn)))
    }

    @Test
    fun encodesTheGoldenAck() {
        assertArrayEquals(WearContractExamples.read(ackFile), VerdictCodec.encodeAck(listOf(worn.t, notWorn.t)))
    }
}
