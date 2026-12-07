package pl.thelpy.app.debug.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.app.debug.daychart.MODEL_THRESHOLD
import pl.thelpy.core.model.SurveyTrigger

private const val GOLDEN_PATH = "/arousal/personal_golden.json"

/** The generator writes at least this many cases; fewer means a truncated file. */
private const val MIN_CASES = 30
private const val OFFSET_TOLERANCE = 1e-9

/**
 * Parity with the Python replay (replay/personal.py): personal_golden.json holds, for each synthetic case, what the real
 * PersonalizedDetector produced with its default configs (generate_personal_golden.py): the labelled and used counts,
 * the fit time, the offset and the fire flag of every recorded step. Every mismatch names the case.
 */
class PersonalOffsetGoldenTest {
    @Test
    fun everyCaseMatchesThePythonReplay() {
        val cases = loadCases()

        assertTrue("only ${cases.size} golden cases", cases.size >= MIN_CASES)
        for (case in cases) {
            assertCaseMatches(case)
        }
    }

    private fun assertCaseMatches(case: GoldenCase) {
        val name = case.name
        val surveys = case.surveys.map { it.toPersonalSurvey() }
        val logitSteps =
            case.steps.mapNotNull { step ->
                step.probability?.let { LogitStep(step.tMs, PersonalOffset.logit(it)) }
            }
        val fit = PersonalOffset.fit(surveys, logitSteps)

        assertEquals("$name: labelled", case.labelled, fit.labelled)
        assertEquals("$name: fitted", case.fitted, fit.fitTimeMs != null)
        assertEquals("$name: fit time", case.fitTimeMs, fit.fitTimeMs)
        assertEquals("$name: used", case.used, fit.used)
        assertEquals("$name: offset", case.offset, fit.offset, OFFSET_TOLERANCE)

        val filterSteps =
            case.steps.map { step ->
                val probability = step.probability
                FilterStep(
                    tMs = step.tMs,
                    fired = probability != null && probability >= MODEL_THRESHOLD,
                    worn = probability != null,
                    probability = probability,
                    motion = null,
                )
            }
        val personalised = PersonalOffset.personalise(filterSteps, fit, MODEL_THRESHOLD)
        assertEquals("$name: one fire flag per step", case.steps.size, case.fire.size)
        assertEquals("$name: fire", case.fire, personalised.map { if (it.fired) 1 else 0 })
    }

    private fun loadCases(): List<GoldenCase> {
        val url =
            requireNotNull(PersonalOffsetGoldenTest::class.java.getResource(GOLDEN_PATH)) { "missing $GOLDEN_PATH" }
        val root = Json.parseToJsonElement(url.readText()).jsonObject
        return root.getValue("cases").jsonArray.map { it.jsonObject.toGoldenCase() }
    }
}

/** One golden case: its recorded steps, its surveys in the loader's order, and what the Python detector produced. */
private class GoldenCase(
    val name: String,
    val steps: List<GoldenStep>,
    val surveys: List<GoldenSurvey>,
    val labelled: Int,
    val fitted: Boolean,
    val fitTimeMs: Long?,
    val offset: Double,
    val used: Int,
    val fire: List<Int>,
)

/** A recorded step: its time (epoch ms) and its probability, null when the watch was not worn. */
private class GoldenStep(
    val tMs: Long,
    val probability: Double?,
)

/** A survey row as the generator writes it; a missing time or arousal is null. */
private class GoldenSurvey(
    val trigger: String,
    val refMs: Long?,
    val answeredMs: Long?,
    val arousal: Int?,
) {
    fun toPersonalSurvey(): PersonalSurvey =
        PersonalSurvey(
            trigger = triggerOf(trigger),
            refAtMs = refMs,
            answeredAtMs = answeredMs,
            arousal = arousal,
        )
}

/**
 * The generator's trigger names. OTHER is the replay's name for the model's surveys (replay/loader.py maps MODEL to it);
 * SurveyTrigger has no OTHER, so it is MODEL here. Both are excluded from the fit, so the mapping changes nothing.
 */
private fun triggerOf(name: String): SurveyTrigger =
    when (name) {
        "OTHER" -> SurveyTrigger.MODEL
        else -> SurveyTrigger.valueOf(name)
    }

private fun JsonObject.toGoldenCase(): GoldenCase =
    GoldenCase(
        name = getValue("name").jsonPrimitive.content,
        steps = getValue("steps").jsonArray.map { it.jsonArray.toGoldenStep() },
        surveys = getValue("surveys").jsonArray.map { it.jsonObject.toGoldenSurvey() },
        labelled = getValue("expected").jsonObject.getValue("labelled").asInt(),
        fitted =
            getValue("expected")
                .jsonObject
                .getValue("fitted")
                .jsonPrimitive.boolean,
        fitTimeMs = getValue("expected").jsonObject.getValue("fit_time_ms").nullableLong(),
        offset =
            getValue("expected")
                .jsonObject
                .getValue("offset")
                .jsonPrimitive.content
                .toDouble(),
        used = getValue("expected").jsonObject.getValue("used").asInt(),
        fire =
            getValue("expected")
                .jsonObject
                .getValue("fire")
                .jsonArray
                .map { it.asInt() },
    )

/** A step as the generator writes it: [t_ms, p or null]. */
private fun JsonArray.toGoldenStep(): GoldenStep {
    val values = map { it.jsonPrimitive }
    return GoldenStep(
        tMs = values[0].content.toLong(),
        probability = if (values[1] is JsonNull) null else values[1].content.toDouble(),
    )
}

private fun JsonObject.toGoldenSurvey(): GoldenSurvey =
    GoldenSurvey(
        trigger = getValue("trigger").jsonPrimitive.content,
        refMs = getValue("ref_ms").nullableLong(),
        answeredMs = getValue("answered_ms").nullableLong(),
        arousal = getValue("arousal").nullableInt(),
    )

private fun JsonElement.asInt(): Int = jsonPrimitive.content.toInt()

private fun JsonElement.nullableInt(): Int? = if (this is JsonNull) null else asInt()

private fun JsonElement.nullableLong(): Long? = if (this is JsonNull) null else jsonPrimitive.content.toLong()
