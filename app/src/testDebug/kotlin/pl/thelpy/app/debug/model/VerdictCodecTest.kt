package pl.thelpy.app.debug.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The phone's verdict codec on what the watch can send: extra and missing keys, garbage, and invalid verdicts. */
class VerdictCodecTest {
    private val t0 = 1_764_331_230_000L

    private val expected =
        WireVerdict(
            t = t0,
            p = 0.4,
            fired = false,
            worn = true,
            onWrist = true,
            imputed = 0,
            motion = 0.01,
            model = "app_field",
            version = "step7-2026-11-25",
            computeMs = 10,
        )

    /** One verdict as JSON text. Each argument is a raw JSON value, so a test changes exactly the field it names. */
    private fun verdictJson(
        t: String = "$t0",
        p: String = "0.4",
        fired: String = "false",
        worn: String = "true",
        onWrist: String = "true",
        imputed: String = "0",
        motion: String = "0.01",
        model: String = "\"app_field\"",
        version: String = "\"step7-2026-11-25\"",
        computeMs: String = "10",
    ): String {
        val fields =
            listOf(
                "\"t\":$t",
                "\"p\":$p",
                "\"fired\":$fired",
                "\"worn\":$worn",
                "\"onWrist\":$onWrist",
                "\"imputed\":$imputed",
                "\"motion\":$motion",
                "\"model\":$model",
                "\"version\":$version",
                "\"computeMs\":$computeMs",
            )
        return fields.joinToString(prefix = "{", postfix = "}")
    }

    private fun message(vararg verdicts: String): ByteArray =
        """{"v":1,"verdicts":[${verdicts.joinToString(",")}]}""".encodeToByteArray()

    @Test
    fun unknownKeysAreIgnored() {
        val newerVerdict = verdictJson().removeSuffix("}") + ",\"quality\":{\"level\":2}}"
        val payload = """{"v":1,"from":"newer watch","verdicts":[$newerVerdict]}"""

        assertEquals(listOf(expected), VerdictCodec.decode(payload.encodeToByteArray()))
    }

    @Test
    fun missingOptionalKeysReadAsNull() {
        val fields =
            listOf(
                "\"t\":$t0",
                "\"fired\":false",
                "\"worn\":false",
                "\"imputed\":41",
                "\"model\":\"app_field\"",
                "\"version\":\"step7-2026-11-25\"",
            )
        val payload = """{"v":1,"verdicts":[${fields.joinToString(prefix = "{", postfix = "}")}]}"""

        assertEquals(
            listOf(
                WireVerdict(
                    t = t0,
                    p = null,
                    fired = false,
                    worn = false,
                    imputed = 41,
                    motion = null,
                    model = "app_field",
                    version = "step7-2026-11-25",
                    computeMs = null,
                ),
            ),
            VerdictCodec.decode(payload.encodeToByteArray()),
        )
    }

    @Test
    fun missingOnWristReadsAsOffWrist() {
        val withoutKey = verdictJson().replace("\"onWrist\":true,", "")

        assertEquals(listOf(expected.copy(onWrist = false)), VerdictCodec.decode(message(withoutKey)))
    }

    @Test
    fun onWristFalseIsKept() {
        val offWrist = verdictJson(onWrist = "false")

        assertEquals(listOf(expected.copy(onWrist = false)), VerdictCodec.decode(message(offWrist)))
    }

    @Test
    fun otherVersionIsGarbage() {
        val payload = """{"v":2,"verdicts":[${verdictJson()}]}""".encodeToByteArray()

        assertNull(VerdictCodec.decode(payload))
    }

    @Test
    fun garbagePayloadsAreNullNotAnEmptyList() {
        val garbage =
            listOf(
                "".encodeToByteArray(),
                "not json".encodeToByteArray(),
                "{}".encodeToByteArray(),
                "[]".encodeToByteArray(),
                """{"v":1}""".encodeToByteArray(),
                """{"v":"one","verdicts":[]}""".encodeToByteArray(),
                """{"v":1,"verdicts":[{"t":$t0}]}""".encodeToByteArray(),
                // Numbers the Double parser cannot hold make the whole message garbage, as NaN does (not one verdict).
                message(verdictJson(p = "NaN")),
                message(verdictJson(p = "1e400")),
                byteArrayOf(0xFF.toByte()),
            )

        garbage.forEach { payload -> assertNull(VerdictCodec.decode(payload)) }
    }

    @Test
    fun eachInvalidVerdictIsDroppedAloneAndTheRestKept() {
        val invalid =
            listOf(
                "time not positive" to verdictJson(t = "0"),
                "time off the 30 s grid" to verdictJson(t = "${t0 + 1_000}"),
                "probability above one" to verdictJson(p = "1.5"),
                "probability negative" to verdictJson(p = "-0.1"),
                "motion negative" to verdictJson(motion = "-1.0"),
                "imputed negative" to verdictJson(imputed = "-1"),
                "computeMs negative" to verdictJson(computeMs = "-5"),
                "fired without probability" to verdictJson(fired = "true", p = "null"),
                "fired while not worn" to verdictJson(fired = "true", worn = "false"),
                "blank model" to verdictJson(model = "\" \""),
                "blank version" to verdictJson(version = "\"\""),
            )

        invalid.forEach { (rule, bad) ->
            assertEquals(rule, listOf(expected), VerdictCodec.decode(message(verdictJson(), bad)))
        }
    }

    @Test
    fun boundaryValuesAreKept() {
        val edge = verdictJson(p = "1.0", fired = "true", motion = "0.0", imputed = "0", computeMs = "0")

        assertEquals(
            listOf(expected.copy(p = 1.0, fired = true, motion = 0.0, computeMs = 0)),
            VerdictCodec.decode(message(edge)),
        )
    }

    @Test
    fun emptyVerdictListIsEmptyNotGarbage() {
        assertEquals(emptyList<WireVerdict>(), VerdictCodec.decode("""{"v":1,"verdicts":[]}""".encodeToByteArray()))
    }
}
