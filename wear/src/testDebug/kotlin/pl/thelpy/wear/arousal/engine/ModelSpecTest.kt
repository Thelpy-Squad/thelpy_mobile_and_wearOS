package pl.thelpy.wear.arousal.engine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The shipped app_field model parses; every check of replay/model_spec.py rejects its bad file with the key named. */
internal class ModelSpecTest {
    @Test
    fun assetParsesWithItsDocumentedShape() {
        val spec = ModelSpec.parse(assetText())
        assertEquals("app_field", spec.name)
        assertEquals("step7-2026-11-25", spec.version)
        assertEquals(64, spec.inputFeatures.size)
        assertEquals(39, spec.baseFeatures.size)
        assertEquals(66, spec.featureOrder.size)
        assertEquals(0.51, spec.threshold, 0.0)
        assertEquals(25, spec.personBaseline?.columns?.size)
        assertEquals(5, spec.personBaseline?.minPrior)
        assertEquals(listOf("ppg_hr_mean_pre", "ppg_rmssd_pre"), spec.hrExcess?.hrCols)
        assertEquals(16, spec.hrExcess?.motionCols?.size)
    }

    @Test
    fun wrongFormatIsRejected() {
        val message = rejection(mutated { this["format"] = JsonPrimitive("replay-logreg-v0") })
        assertTrue(message.contains("format"))
    }

    @Test
    fun formatVersionTwoIsRejected() {
        val message = rejection(mutated { this["format_version"] = JsonPrimitive(2) })
        assertTrue(message.contains("format_version"))
    }

    @Test
    fun featureOrderMismatchIsRejected() {
        val message = rejection(mutated { this["feature_order"] = JsonArray(featureOrder().drop(1)) })
        assertTrue(message.contains("feature_order"))
    }

    @Test
    fun coefLengthMismatchIsRejected() {
        val message = rejection(mutated { this["coef"] = JsonArray(array("coef").drop(1)) })
        assertTrue(message.contains("coef"))
    }

    @Test
    fun zeroScaleIsRejected() {
        val scales = array("scaler_scale").toMutableList()
        scales[0] = JsonPrimitive(0.0)
        val message = rejection(mutated { this["scaler_scale"] = JsonArray(scales) })
        assertTrue(message.contains("scale"))
    }

    @Test
    fun thresholdOfOneIsRejected() {
        val message = rejection(mutated { this["threshold"] = JsonPrimitive(1.0) })
        assertTrue(message.contains("threshold"))
    }

    @Test
    fun thresholdOfZeroIsRejected() {
        val message = rejection(mutated { this["threshold"] = JsonPrimitive(0.0) })
        assertTrue(message.contains("threshold"))
    }

    @Test
    fun unknownBaseFeatureIsRejected() {
        val inputs = inputFeatures().map { if (it == "cov_ACC_pre") "bogus_feature" else it }
        val message =
            rejection(
                mutated {
                    this["input_features"] = JsonArray(inputs.map { JsonPrimitive(it) })
                    remove("feature_order")
                },
            )
        assertTrue(message.contains("bogus_feature"))
    }

    @Test
    fun pdevInputWithoutPersonBaselineIsRejected() {
        val message =
            rejection(
                mutated {
                    remove("person_baseline")
                    remove("feature_order")
                },
            )
        assertTrue(message.contains("person_baseline"))
    }

    @Test
    fun missingPdevInputIsRejected() {
        val inputs = inputFeatures().filterNot { it == "motion_linmag_mean_pre_pdev" }
        val message =
            rejection(
                mutated {
                    this["input_features"] = JsonArray(inputs.map { JsonPrimitive(it) })
                    remove("feature_order")
                },
            )
        assertTrue(message.contains("motion_linmag_mean_pre_pdev"))
    }

    @Test
    fun hrColNotInInputsIsRejected() {
        val message =
            rejection(
                mutated {
                    setHrExcess("hr_cols", JsonArray(listOf(JsonPrimitive("ppg_hr_mean_early"))))
                },
            )
        assertTrue(message.contains("ppg_hr_mean_early"))
    }

    @Test
    fun regressionKeysMismatchIsRejected() {
        val message =
            rejection(
                mutated {
                    val hr = hrExcess().toMutableMap()
                    val regressions = (hr.getValue("regressions") as JsonObject).toMutableMap()
                    regressions.remove("ppg_rmssd_pre")
                    hr["regressions"] = JsonObject(regressions)
                    this["hr_excess"] = JsonObject(hr)
                },
            )
        assertTrue(message.contains("regressions"))
    }

    @Test
    fun booleanAsNumberIsRejected() {
        val message = rejection(mutated { this["intercept"] = JsonPrimitive(true) })
        assertTrue(message.contains("intercept"))
    }

    @Test
    fun stringAsNumberIsRejected() {
        val coef = array("coef").toMutableList()
        coef[0] = JsonPrimitive("0.5")
        val message = rejection(mutated { this["coef"] = JsonArray(coef) })
        assertTrue(message.contains("coef"))
    }

    @Test
    fun minPriorOfZeroIsRejected() {
        val message = rejection(mutated { setPersonBaseline("min_prior", JsonPrimitive(0)) })
        assertTrue(message.contains("min_prior"))
    }

    @Test
    fun fractionalMinPriorIsRejected() {
        val message = rejection(mutated { setPersonBaseline("min_prior", JsonPrimitive(5.0)) })
        assertTrue(message.contains("min_prior"))
    }

    @Test
    fun invalidJsonIsRejected() {
        val message = rejection("{")
        assertTrue(message.contains("JSON"))
    }

    @Test
    fun unknownKeysAreIgnored() {
        val spec = ModelSpec.parse(mutated { this["unrelated_key"] = JsonPrimitive("anything") })
        assertFalse(spec.inputFeatures.isEmpty())
    }

    private fun assetText(): String = File(ASSET).readText()

    private fun rejection(json: String): String =
        assertThrows(ModelSpecException::class.java) { ModelSpec.parse(json) }.message.orEmpty()

    /** The asset as JSON text, with [edit] applied to its top-level fields. */
    private fun mutated(edit: MutableMap<String, JsonElement>.() -> Unit): String {
        val fields = Json.parseToJsonElement(assetText()).jsonObject.toMutableMap()
        fields.edit()
        return JsonObject(fields).toString()
    }

    private fun MutableMap<String, JsonElement>.setHrExcess(
        key: String,
        value: JsonElement,
    ) {
        val hr = hrExcess().toMutableMap()
        hr[key] = value
        this["hr_excess"] = JsonObject(hr)
    }

    private fun MutableMap<String, JsonElement>.setPersonBaseline(
        key: String,
        value: JsonElement,
    ) {
        val baseline = getValue("person_baseline").jsonObject.toMutableMap()
        baseline[key] = value
        this["person_baseline"] = JsonObject(baseline)
    }

    private fun asset(): JsonObject = Json.parseToJsonElement(assetText()).jsonObject

    private fun array(key: String): List<JsonElement> = asset().getValue(key).jsonArray

    private fun inputFeatures(): List<String> = array("input_features").map { it.jsonPrimitive.content }

    private fun featureOrder(): List<JsonElement> = array("feature_order")

    private fun hrExcess(): JsonObject = asset().getValue("hr_excess").jsonObject

    private companion object {
        const val ASSET = "src/debug/assets/arousal/app_field.json"
    }
}
