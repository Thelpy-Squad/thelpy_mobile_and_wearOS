@file:Suppress("TooManyFunctions") // The reader: one check per key of replay/model_spec.py, all private.

package pl.thelpy.wear.arousal.engine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/*
 * Arousal field test (debug builds only): the v1 model file of `uni-ml-project/replay/model_spec.py` (format
 * thelpy-arousal-logreg, format_version 1), read and checked the way its `_from_v1` and `_check` do. Messages name keys
 * and features, never values.
 */

/** A model file that fails a check of the reference. The message names a key or a feature, never a value. */
internal class ModelSpecException(
    message: String,
) : IllegalArgumentException(message)

/** HR in excess of motion: per heart-rate column its motion columns, their imputation and the regression line. */
internal class HrExcess(
    val hrCols: List<String>,
    val motionCols: List<String>,
    val motionImpute: Map<String, Double>,
    val intercept: Map<String, Double>,
    val coef: Map<String, Map<String, Double>>,
)

/** The person baseline: the base features centred per person, and how many earlier values a median needs. */
internal class PersonBaselineSpec(
    val columns: List<String>,
    val minPrior: Int,
)

/** A checked model: its inputs, the optional HR-excess and person-baseline steps, and the arrays in feature order. */
@Suppress("LongParameterList") // One parameter per key of the model file.
internal class ModelSpec(
    val name: String,
    val version: String?,
    val inputFeatures: List<String>,
    val featureOrder: List<String>,
    val imputeMedian: DoubleArray,
    val scalerMean: DoubleArray,
    val scalerScale: DoubleArray,
    val coef: DoubleArray,
    val intercept: Double,
    val threshold: Double,
    val hrExcess: HrExcess?,
    val personBaseline: PersonBaselineSpec?,
) {
    /** The input features without the `_pdev` ones: the base features the engine computes. */
    val baseFeatures: List<String> = inputFeatures.filterNot { it.endsWith(FeatureNames.PDEV_SUFFIX) }

    companion object {
        /** The only model format the engine reads. */
        const val FORMAT: String = "thelpy-arousal-logreg"

        /**
         * Reads and checks a model file. Stricter than the reference about features: every base feature and every
         * baseline column must be in [knownFeatures], while the reference also accepts other registry names.
         */
        fun parse(
            json: String,
            knownFeatures: Set<String> = FeatureNames.ALL.toSet(),
        ): ModelSpec {
            val root = readRoot(json)
            if (root["format"].stringOrNull() != FORMAT) reject("model format must be $FORMAT")
            val spec = readV1(root)
            checkModel(spec, knownFeatures)
            return spec
        }
    }
}

private const val FORMAT_VERSION: Double = 1.0
private const val DEFAULT_MIN_PRIOR: Int = 5

private fun reject(message: String): Nothing = throw ModelSpecException(message)

private fun readRoot(json: String): JsonObject {
    val parsed = parseOrNull(json) ?: reject("model is not valid JSON")
    return parsed as? JsonObject ?: reject("model must be a JSON object")
}

/** The parsed JSON, or null when the text is not JSON at all. */
private fun parseOrNull(json: String): JsonElement? = runCatching { Json.parseToJsonElement(json) }.getOrNull()

private fun readV1(root: JsonObject): ModelSpec {
    requireKeys(root, "model", "impute_median", "coef", "intercept", "threshold")
    checkFormatVersion(root)
    val inputs = names(pick(root, "input_features", "features"), "input_features")
    val hr = readHrExcess(root["hr_excess"], inputs)
    val baseline = readPersonBaseline(root["person_baseline"], inputs)
    val order = hr?.let { inputs + it.hrCols.map(::excessName) } ?: inputs
    root["feature_order"]?.let {
        if (names(it, "feature_order") != order) {
            reject("feature_order must be input_features followed by the <hr_col>_excess names")
        }
    }
    checkLookback(root)
    checkInputUnits(root)
    val (mean, scale) = scaler(root)
    val count = order.size
    return ModelSpec(
        name = modelName(pick(root, "model", "name")),
        version = modelVersion(root),
        inputFeatures = inputs,
        featureOrder = order,
        imputeMedian = vector(root.getValue("impute_median"), "impute_median", count),
        scalerMean = vector(mean, "scaler_mean", count),
        scalerScale = vector(scale, "scaler_scale", count),
        coef = vector(root.getValue("coef"), "coef", count),
        intercept = number(root.getValue("intercept"), "intercept"),
        threshold = number(root.getValue("threshold"), "threshold"),
        hrExcess = hr,
        personBaseline = baseline,
    )
}

/** The checks that need the whole model: feature names, the scale and the threshold (`_check`). */
private fun checkModel(
    spec: ModelSpec,
    known: Set<String>,
) {
    val baselineColumns = spec.personBaseline?.columns.orEmpty()
    val unknown = (spec.baseFeatures + baselineColumns).distinct().filterNot { it in known }
    if (unknown.isNotEmpty()) reject("unknown feature(s): ${unknown.joinToString()}")
    if (spec.scalerScale.any { it <= 0.0 }) reject("scaler scale values must be > 0")
    if (spec.threshold <= 0.0 || spec.threshold >= 1.0) reject("threshold must be in (0, 1)")
}

private fun requireKeys(
    data: JsonObject,
    label: String,
    vararg keys: String,
) {
    val missing = keys.filterNot { it in data }
    if (missing.isNotEmpty()) reject("$label is missing key(s): ${missing.joinToString()}")
}

/** The value of [key], or of its alias when [key] is absent. */
private fun pick(
    root: JsonObject,
    key: String,
    alias: String,
): JsonElement = root[key] ?: root[alias] ?: reject("model is missing key(s): $key")

private fun checkFormatVersion(root: JsonObject) {
    val value = root["format_version"] ?: return
    if (value.numberOrNull() != FORMAT_VERSION) reject("format_version must be 1")
}

private fun modelName(value: JsonElement): String =
    value.stringOrNull()?.takeIf { it.isNotEmpty() } ?: reject("model name must be a non-empty string")

private fun modelVersion(root: JsonObject): String? {
    val value = root["version"] ?: return null
    return value.stringOrNull() ?: reject("version must be a string")
}

/** The scaler mean and scale: the keys scaler_mean and scaler_scale, or the alias scaler {mean, scale}. */
private fun scaler(root: JsonObject): Pair<JsonElement, JsonElement> {
    if ("scaler" !in root) {
        requireKeys(root, "model", "scaler_mean", "scaler_scale")
        return Pair(root.getValue("scaler_mean"), root.getValue("scaler_scale"))
    }
    val nested = root.getValue("scaler") as? JsonObject
    if (nested == null || "mean" !in nested || "scale" !in nested) reject("scaler must hold mean and scale")
    return Pair(nested.getValue("mean"), nested.getValue("scale"))
}

/** `lookback_s` is optional; the engine has no use for it, but the reference rejects a value that is not above 0. */
private fun checkLookback(root: JsonObject) {
    val value = root["lookback_s"]
    if (value == null || value is JsonNull) return
    if (number(value, "lookback_s") <= 0.0) reject("lookback_s must be > 0")
}

/** `input_units` is optional and informational: its keys and values must be strings. */
private fun checkInputUnits(root: JsonObject) {
    val value = root["input_units"] ?: return
    val valid = value is JsonObject && value.values.all { it.stringOrNull() != null }
    if (!valid) reject("input_units must map feature prefixes to unit strings")
}

/** The HR-excess step (`hr_excess`): null when absent, else its heart-rate columns, motion columns and lines. */
private fun readHrExcess(
    value: JsonElement?,
    inputs: List<String>,
): HrExcess? {
    if (value == null || value is JsonNull) return null
    val step = value as? JsonObject ?: reject("hr_excess must be an object or null")
    requireKeys(step, "hr_excess", "hr_cols", "motion_cols", "motion_impute", "regressions")
    val hrCols = names(step.getValue("hr_cols"), "hr_excess.hr_cols")
    val motionCols = names(step.getValue("motion_cols"), "hr_excess.motion_cols")
    val outside = (hrCols + motionCols).filterNot { it in inputs }
    if (outside.isNotEmpty()) reject("hr_excess feature(s) not in input_features: ${outside.joinToString()}")
    val clash = hrCols.map(::excessName).filter { it in inputs }
    if (clash.isNotEmpty()) reject("input_features must not hold the HR-excess name(s): ${clash.joinToString()}")
    val lines = regressionLines(step.getValue("regressions"), hrCols)
    return HrExcess(
        hrCols = hrCols,
        motionCols = motionCols,
        motionImpute = numbersByName(step.getValue("motion_impute"), "hr_excess.motion_impute", motionCols),
        intercept =
            hrCols.associateWith {
                number(lines.getValue(it).getValue("intercept"), "hr_excess.regressions.intercept")
            },
        coef =
            hrCols.associateWith {
                numbersByName(lines.getValue(it).getValue("coef"), "hr_excess.regressions.coef", motionCols)
            },
    )
}

/** The regression object of each heart-rate column: exactly those names, each with an intercept and a coef. */
private fun regressionLines(
    value: JsonElement,
    hrCols: List<String>,
): Map<String, JsonObject> {
    val lines = value as? JsonObject
    if (lines == null || lines.keys != hrCols.toSet()) {
        reject("hr_excess.regressions must hold exactly the names ${hrCols.joinToString()}")
    }
    return hrCols.associateWith {
        val line = lines.getValue(it) as? JsonObject
        if (line == null || "intercept" !in line || "coef" !in line) {
            reject("hr_excess.regressions must hold an intercept and a coef per name")
        }
        line
    }
}

/** The person-baseline step (`person_baseline`): null when absent, and then no `_pdev` input may exist. */
private fun readPersonBaseline(
    value: JsonElement?,
    inputs: List<String>,
): PersonBaselineSpec? {
    val stray = inputs.filter { it.endsWith(FeatureNames.PDEV_SUFFIX) }
    if (value == null || value is JsonNull) {
        if (stray.isNotEmpty()) {
            reject("input_features hold *_pdev feature(s) without a person_baseline: ${stray.joinToString()}")
        }
        return null
    }
    val baseline = value as? JsonObject ?: reject("person_baseline must be an object or null")
    requireKeys(baseline, "person_baseline", "columns")
    val suffix = baseline["suffix"]
    if (suffix != null && suffix.stringOrNull() != FeatureNames.PDEV_SUFFIX) {
        reject("person_baseline.suffix must be _pdev")
    }
    val minPrior = minPriorOf(baseline["min_prior"])
    val columns = names(baseline.getValue("columns"), "person_baseline.columns")
    if (columns.any { it.endsWith(FeatureNames.PDEV_SUFFIX) }) {
        reject("person_baseline.columns must be base features, not *_pdev names")
    }
    val expected = columns.map(::pdevName)
    val missing = expected.filterNot { it in inputs }
    val extra = stray.filterNot { it in expected }
    if (missing.isNotEmpty() || extra.isNotEmpty()) {
        reject(
            "input_features must hold the *_pdev features of person_baseline.columns exactly " +
                "(missing: ${listOrNone(missing)}; extra: ${listOrNone(extra)})",
        )
    }
    return PersonBaselineSpec(columns = columns, minPrior = minPrior)
}

/** A JSON integer of at least 1; a fraction, an exponent, a string or a boolean is rejected like the reference does. */
private fun minPriorOf(value: JsonElement?): Int {
    if (value == null) return DEFAULT_MIN_PRIOR
    val count = (value as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toIntOrNull()
    if (count == null || count < 1) reject("person_baseline.min_prior must be an integer of at least 1")
    return count
}

/** A non-empty list of distinct, non-empty feature names. */
private fun names(
    value: JsonElement?,
    label: String,
): List<String> {
    val items = (value as? JsonArray)?.map { it.stringOrNull().orEmpty() }
    val valid =
        items != null && items.isNotEmpty() && items.all { it.isNotEmpty() } && items.distinct().size == items.size
    if (items == null || !valid) reject("$label must be a non-empty list of distinct feature names")
    return items
}

private fun vector(
    value: JsonElement,
    label: String,
    count: Int,
): DoubleArray {
    val items =
        (value as? JsonArray)?.takeIf { it.size == count }
            ?: reject("$label must be a list of $count numbers, one per feature")
    return DoubleArray(count) { number(items[it], label) }
}

/** One finite number per name, and no other key. */
private fun numbersByName(
    value: JsonElement,
    label: String,
    names: List<String>,
): Map<String, Double> {
    val entries = value as? JsonObject
    if (entries == null || entries.keys != names.toSet()) {
        reject("$label must hold exactly one number per name: ${names.joinToString()}")
    }
    return names.associateWith { number(entries.getValue(it), label) }
}

private fun number(
    value: JsonElement,
    label: String,
): Double = value.numberOrNull() ?: reject("$label must be a finite number")

/** A finite JSON number, or null: strings, booleans and null are not numbers here. */
private fun JsonElement.numberOrNull(): Double? {
    val primitive = this as? JsonPrimitive
    if (primitive == null || primitive.isString) return null
    return primitive.content.toDoubleOrNull()?.takeIf { it.isFinite() }
}

private fun JsonElement?.stringOrNull(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun listOrNone(items: List<String>): String = items.joinToString().ifEmpty { "none" }

private fun excessName(hrCol: String): String = hrCol + FeatureNames.EXCESS_SUFFIX

private fun pdevName(column: String): String = column + FeatureNames.PDEV_SUFFIX
