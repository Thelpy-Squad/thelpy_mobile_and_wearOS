package pl.thelpy.app.debug.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The phone's verdict codec on what the watch can send: extra and missing keys, garbage at the top level, and elements
 * read one by one (an unusable element is dropped, its readable time is discarded and acked).
 */
class VerdictCodecTest {
    private val t0 = 1_764_331_230_000L
    private val t1 = t0 + STEP_MS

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
        hrBpm: String? = null,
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
            ) + listOfNotNull(hrBpm?.let { "\"hrBpm\":$it" })
        return fields.joinToString(prefix = "{", postfix = "}")
    }

    private fun message(vararg verdicts: String): ByteArray =
        """{"v":1,"verdicts":[${verdicts.joinToString(",")}]}""".encodeToByteArray()

    @Test
    fun unknownKeysAreIgnored() {
        val newerVerdict = verdictJson().removeSuffix("}") + ",\"quality\":{\"level\":2}}"
        val payload = """{"v":1,"from":"newer watch","verdicts":[$newerVerdict]}"""

        assertEquals(listOf(expected), VerdictCodec.decode(payload.encodeToByteArray())?.valid)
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
            VerdictCodec.decode(payload.encodeToByteArray())?.valid,
        )
    }

    @Test
    fun missingOnWristReadsAsOffWrist() {
        val withoutKey = verdictJson().replace("\"onWrist\":true,", "")

        assertEquals(listOf(expected.copy(onWrist = false)), VerdictCodec.decode(message(withoutKey))?.valid)
    }

    @Test
    fun onWristFalseIsKept() {
        val offWrist = verdictJson(onWrist = "false")

        assertEquals(listOf(expected.copy(onWrist = false)), VerdictCodec.decode(message(offWrist))?.valid)
    }

    @Test
    fun otherVersionIsGarbage() {
        val payload = """{"v":2,"verdicts":[${verdictJson()}]}""".encodeToByteArray()

        assertNull(VerdictCodec.decode(payload))
    }

    @Test
    fun garbageAtTheTopLevelIsNullNotAnEmptyMessage() {
        val garbage =
            listOf(
                "".encodeToByteArray(),
                "not json".encodeToByteArray(),
                "{}".encodeToByteArray(),
                "[]".encodeToByteArray(),
                """[{"v":1,"verdicts":[]}]""".encodeToByteArray(),
                """{"v":1}""".encodeToByteArray(),
                """{"v":"1","verdicts":[]}""".encodeToByteArray(),
                """{"v":1.0,"verdicts":[]}""".encodeToByteArray(),
                """{"v":1,"verdicts":{}}""".encodeToByteArray(),
                """{"v":1,"verdicts":"none"}""".encodeToByteArray(),
                byteArrayOf(0xFF.toByte()),
            )

        garbage.forEach { payload -> assertNull(VerdictCodec.decode(payload)) }
    }

    @Test
    fun eachInvalidVerdictIsDroppedAloneAndTheRestKept() {
        val invalid =
            listOf(
                "time not positive" to verdictJson(t = "0"),
                "time off the 30 s grid" to verdictJson(t = "${t1 + 1_000}"),
                "probability above one" to verdictJson(t = "$t1", p = "1.5"),
                "probability negative" to verdictJson(t = "$t1", p = "-0.1"),
                "motion negative" to verdictJson(t = "$t1", motion = "-1.0"),
                "imputed negative" to verdictJson(t = "$t1", imputed = "-1"),
                "computeMs negative" to verdictJson(t = "$t1", computeMs = "-5"),
                "fired without probability" to verdictJson(t = "$t1", fired = "true", p = "null"),
                "fired while not worn" to verdictJson(t = "$t1", fired = "true", worn = "false"),
                "blank model" to verdictJson(t = "$t1", model = "\" \""),
                "blank version" to verdictJson(t = "$t1", version = "\"\""),
            )

        invalid.forEach { (rule, bad) ->
            assertEquals(rule, listOf(expected), VerdictCodec.decode(message(verdictJson(), bad))?.valid)
        }
    }

    @Test
    fun aNonFiniteNumberDiscardsItsElementWithItsTime() {
        // NaN and 1e400 are not finite doubles: the element is unusable, its readable time is acked.
        listOf("NaN", "1e400").forEach { value ->
            val decoded = VerdictCodec.decode(message(verdictJson(t = "$t1", p = value), verdictJson()))

            assertEquals(value, listOf(expected), decoded?.valid)
            assertEquals(value, listOf(t1), decoded?.discarded)
        }
    }

    @Test
    fun badElementAmongGoodOnesIsDiscardedAndTheTimesKeepTheElementOrder() {
        val payload =
            message(verdictJson(t = "$t1", p = "\"x\""), verdictJson(), verdictJson(t = "${t0 + 1_000}"))

        val decoded = VerdictCodec.decode(payload)

        assertEquals(listOf(expected), decoded?.valid)
        assertEquals(listOf(t1, t0 + 1_000), decoded?.discarded)
        assertEquals(listOf(t1, t0, t0 + 1_000), decoded?.times)
    }

    @Test
    fun anElementWithoutAReadableTimeIsDroppedSilently() {
        val payload =
            message(
                """{"p":0.5,"fired":false}""",
                """{"t":"$t1","p":"x"}""",
                """{"t":1.5,"fired":false}""",
                """{"t":true}""",
                "5",
                verdictJson(),
            )

        val decoded = VerdictCodec.decode(payload)

        assertEquals(listOf(expected), decoded?.valid)
        assertEquals(emptyList<Long>(), decoded?.discarded)
        assertEquals(listOf(t0), decoded?.times)
    }

    @Test
    fun aTimeThatIsValidInOneElementAndDiscardedInAnotherCountsAsValidOnly() {
        val decoded = VerdictCodec.decode(message(verdictJson(t = "$t0", p = "\"x\""), verdictJson()))

        assertEquals(listOf(expected), decoded?.valid)
        assertEquals(emptyList<Long>(), decoded?.discarded)
        assertEquals(listOf(t0), decoded?.times)
    }

    @Test
    fun aMessageWithoutHrBpmIsValidWithNoHeartRate() {
        assertEquals(listOf(expected), VerdictCodec.decode(message(verdictJson()))?.valid)
    }

    @Test
    fun aHeartRateInRangeIsKept() {
        val decoded = VerdictCodec.decode(message(verdictJson(hrBpm = "72.4"), verdictJson(t = "$t1", hrBpm = "300.0")))

        assertEquals(listOf(expected.copy(hrBpm = 72.4), expected.copy(t = t1, hrBpm = 300.0)), decoded?.valid)
    }

    @Test
    fun anOutOfRangeHeartRateReadsAsNullAndTheVerdictIsKept() {
        listOf("0", "-3.5", "300.5", "301", "NaN", "1e400").forEach { value ->
            val decoded = VerdictCodec.decode(message(verdictJson(t = "$t1", hrBpm = value)))

            assertEquals(value, listOf(expected.copy(t = t1, hrBpm = null)), decoded?.valid)
            assertEquals(value, emptyList<Long>(), decoded?.discarded)
        }
    }

    @Test
    fun boundaryValuesAreKept() {
        val edge = verdictJson(p = "1.0", fired = "true", motion = "0.0", imputed = "0", computeMs = "0")

        assertEquals(
            listOf(expected.copy(p = 1.0, fired = true, motion = 0.0, computeMs = 0)),
            VerdictCodec.decode(message(edge))?.valid,
        )
    }

    @Test
    fun emptyVerdictListIsEmptyNotGarbage() {
        assertEquals(
            DecodedVerdicts(valid = emptyList(), discarded = emptyList(), times = emptyList()),
            VerdictCodec.decode("""{"v":1,"verdicts":[]}""".encodeToByteArray()),
        )
    }

    private companion object {
        const val STEP_MS = 30_000L
    }
}
