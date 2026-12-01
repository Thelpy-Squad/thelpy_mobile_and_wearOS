package pl.thelpy.wear.arousal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.model.WatchPaths

private const val MODEL_NAME = "app_field"
private const val MODEL_VERSION = "step7-2026-11-25"

/** The golden message of the two verdicts below (spec §1.1), byte for byte. */
private const val GOLDEN_MESSAGE =
    "{\"v\":1,\"verdicts\":[" +
        "{\"t\":1764331230000,\"p\":0.5321468723,\"fired\":true,\"worn\":true,\"onWrist\":true,\"imputed\":3," +
        "\"motion\":0.0123,\"model\":\"app_field\",\"version\":\"step7-2026-11-25\",\"computeMs\":14,\"hrBpm\":72.4}," +
        "{\"t\":1764331260000,\"p\":null,\"fired\":false,\"worn\":false,\"onWrist\":false,\"imputed\":41," +
        "\"motion\":null,\"model\":\"app_field\",\"version\":\"step7-2026-11-25\",\"computeMs\":9,\"hrBpm\":null}]}"

/** JSON written with single quotes, so the test literals stay readable. */
private fun wire(text: String): ByteArray = text.replace('\'', '"').encodeToByteArray()

/** Arousal test: the verdict wire format (encode, decode, acks) and the message paths. */
internal class ArousalVerdictCodecTest {
    private val worn =
        WireVerdict(
            t = 1764331230000,
            p = 0.5321468723,
            fired = true,
            worn = true,
            onWrist = true,
            imputed = 3,
            motion = 0.0123,
            model = MODEL_NAME,
            version = MODEL_VERSION,
            computeMs = 14,
            hrBpm = 72.4,
        )

    private val notWorn =
        WireVerdict(
            t = 1764331260000,
            p = null,
            fired = false,
            worn = false,
            onWrist = false,
            imputed = 41,
            motion = null,
            model = MODEL_NAME,
            version = MODEL_VERSION,
            computeMs = 9,
            hrBpm = null,
        )

    @Test
    fun encodeWritesTheGoldenMessageExactly() {
        val text = ArousalVerdictCodec.encode(listOf(worn, notWorn)).decodeToString()

        assertEquals(GOLDEN_MESSAGE, text)
    }

    @Test
    fun aMessageDecodesBackToItsVerdicts() {
        val payload = ArousalVerdictCodec.encode(listOf(worn, notWorn))

        assertEquals(listOf(worn, notWorn), ArousalVerdictCodec.decode(payload))
    }

    @Test
    fun aVerdictWithoutOnWristDecodesAsNotOnWrist() {
        val payload =
            wire(
                "{'v':1,'verdicts':[{'t':1,'fired':true,'worn':true,'imputed':0," +
                    "'model':'m','version':'v','computeMs':1}]}",
            )

        val verdict = ArousalVerdictCodec.decode(payload)?.single()

        assertEquals(false, verdict?.onWrist)
    }

    @Test
    fun aVerdictWithoutHrBpmDecodesAsNoHeartRate() {
        val payload =
            wire(
                "{'v':1,'verdicts':[{'t':1,'fired':false,'worn':false,'imputed':0," +
                    "'model':'m','version':'v','computeMs':1}]}",
            )

        val verdict = ArousalVerdictCodec.decode(payload)?.single()

        assertNull(verdict?.hrBpm)
    }

    @Test
    fun theHeartRateIsWrittenAsItsDecimalOrNull() {
        val text = ArousalVerdictCodec.encode(listOf(worn, notWorn)).decodeToString()

        assertTrue(text.contains("\"hrBpm\":72.4}"))
        assertTrue(text.contains("\"hrBpm\":null}"))
    }

    @Test
    fun missingPAndMotionReadAsNull() {
        val payload =
            wire(
                "{'v':1,'verdicts':[{'t':1,'fired':false,'worn':false,'imputed':0," +
                    "'model':'m','version':'v','computeMs':1}]}",
            )

        val verdict = ArousalVerdictCodec.decode(payload)?.single()

        assertNull(verdict?.p)
        assertNull(verdict?.motion)
    }

    @Test
    fun unknownKeysAreIgnored() {
        val payload =
            wire(
                "{'v':1,'extra':{'a':[1,2]},'verdicts':[{'t':1,'fired':false,'worn':false,'imputed':0," +
                    "'model':'m','version':'v','computeMs':1,'later':true}]}",
            )

        val verdicts = ArousalVerdictCodec.decode(payload)

        assertEquals(listOf(WireVerdict(1, null, false, false, false, 0, null, "m", "v", 1)), verdicts)
    }

    @Test
    fun aMessageOfAnotherVersionIsNull() {
        assertNull(ArousalVerdictCodec.decode(wire("{'v':2,'verdicts':[]}")))
    }

    @Test
    fun aMessageThatIsNotAVerdictMessageIsNull() {
        assertNull(ArousalVerdictCodec.decode("not json".encodeToByteArray()))
        assertNull(ArousalVerdictCodec.decode("{}".encodeToByteArray()))
        assertNull(ArousalVerdictCodec.decode(byteArrayOf(0xC3.toByte(), 0x28)))
    }

    @Test
    fun anAckEncodesAndDecodesBack() {
        assertEquals("""{"v":1,"t":[1,2]}""", ArousalVerdictCodec.encodeAck(listOf(1, 2)).decodeToString())
        assertEquals(listOf(1L, 2L), ArousalVerdictCodec.decodeAck(ArousalVerdictCodec.encodeAck(listOf(1, 2))))
    }

    @Test
    fun aGarbageAckIsNull() {
        assertNull(ArousalVerdictCodec.decodeAck("not json".encodeToByteArray()))
        assertNull(ArousalVerdictCodec.decodeAck("{}".encodeToByteArray()))
        assertNull(ArousalVerdictCodec.decodeAck(byteArrayOf(0xC3.toByte(), 0x28)))
        assertNull(ArousalVerdictCodec.decodeAck("""{"v":2,"t":[1]}""".encodeToByteArray()))
    }

    @Test
    fun theMessagePathsSitUnderTheDataLayerFiltersAndHaveTheirLiterals() {
        assertTrue(ArousalPaths.VERDICTS.startsWith(WatchPaths.PREFIX))
        assertTrue(ArousalPaths.ACK.startsWith(WatchPaths.ACK + "/"))
        assertEquals("/thelpy/arousal/verdicts", ArousalPaths.VERDICTS)
        assertEquals("/thelpy/ack/arousal-verdicts", ArousalPaths.ACK)
    }
}
