package pl.thelpy.app.debug.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

// Phone side of the arousal field test's verdict messages (spec §1.1; golden examples in contracts/wear). Debug only:
// the verdicts are read here and stored in the debug build, never sent anywhere. The wire keys are the watch's short
// names, so the data classes below use them as property names.

/** One verdict as it travels on the wire (spec §1.1). Field names are the wire keys. */
@Serializable
internal data class WireVerdict(
    val t: Long,
    val p: Double? = null,
    val fired: Boolean,
    val worn: Boolean,
    /** Spec §1.1 and §2.7: a verdict without the key (an older watch) is off-wrist. */
    val onWrist: Boolean = false,
    val imputed: Int,
    val motion: Double? = null,
    val model: String,
    val version: String,
    val computeMs: Int? = null,
    /**
     * Spec §1.1: the step's mean heart rate; a verdict without the key (an older watch) reads as null, and so does a
     * heart rate outside (0, 300] bpm: the verdict itself is kept.
     */
    val hrBpm: Double? = null,
)

/** The watch's message `{"v":1,"verdicts":[...]}`, oldest first. */
@Serializable
internal data class WireVerdictMessage(
    val v: Int,
    val verdicts: List<WireVerdict>,
)

/** The phone's ack `{"v":1,"t":[...]}`: the verdict times it has stored. */
@Serializable
internal data class WireVerdictAck(
    val v: Int,
    val t: List<Long>,
)

/**
 * One message as the phone reads it, element by element. [valid]: the usable verdicts, in element order. [discarded]:
 * the readable `t` of each unusable element; it is acked too, so the watch stops resending it. A `t` that is valid in
 * one element counts as valid only. [times]: every readable `t` of the message, in element order and distinct, which
 * is the order of the ack.
 */
internal data class DecodedVerdicts(
    val valid: List<WireVerdict>,
    val discarded: List<Long>,
    val times: List<Long>,
)

/** Whether the `v` of a message is the integer [VerdictCodec.VERSION] (a quoted or fractional one is not). */
private fun isVersionOne(version: JsonElement?): Boolean =
    (version as? JsonPrimitive)?.let { !it.isString && it.intOrNull == VerdictCodec.VERSION } == true

/** The `t` of an element when it is a JSON integer that fits a Long; a quoted or fractional one is not readable. */
private fun readableTime(element: JsonElement): Long? {
    val time = (element as? JsonObject)?.get("t") as? JsonPrimitive ?: return null
    return if (time.isString) null else time.content.toLongOrNull()
}

internal object VerdictCodec {
    const val VERSION: Int = 1

    /** The watch's cap per message; the phone accepts a longer list without complaint (it only documents the limit). */
    const val MAX_PER_MESSAGE: Int = 120

    /** One verdict per 30 s step; a verdict time is the end of its 150 s window, on this grid. */
    private const val STEP_MS: Long = 30_000

    /** A heart rate above this (bpm) is not a reading: the verdict is kept with a null heart rate. */
    private const val MAX_HEART_RATE_BPM: Double = 300.0

    /**
     * Explicit nulls and ignored unknown keys: the golden fixture writes `"p":null` and `"motion":null`, so a null is a
     * value on the wire and is written as one. A newer watch may add keys, which are ignored. Missing `p`, `motion`,
     * `computeMs` and `hrBpm` read as null. This is deliberately not [pl.thelpy.core.model.ThelpyWireJson], which omits
     * nulls.
     */
    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = true
            encodeDefaults = true
        }

    /**
     * The message's verdicts, or `null` when the payload is garbage: not UTF-8 JSON of an object, a `v` other than
     * [VERSION], or a `verdicts` that is not an array. Garbage is ignored and never acked. Every element is read on its
     * own, so one bad element does not cost the others (see [DecodedVerdicts]).
     */
    fun decode(payload: ByteArray): DecodedVerdicts? {
        val message = parseObject(payload)
        val elements = message?.get("verdicts") as? JsonArray
        if (message == null || elements == null || !isVersionOne(message["v"])) return null
        return decodeElements(elements)
    }

    private fun decodeElements(elements: JsonArray): DecodedVerdicts {
        val valid = mutableListOf<WireVerdict>()
        val discarded = mutableListOf<Long>()
        val times = mutableListOf<Long>()
        elements.forEach { element ->
            val verdict = decodeElement(element)?.withHeartRateInRange()?.takeIf(::isValid)
            val time = verdict?.t ?: readableTime(element)
            if (verdict != null) valid += verdict else time?.let { discarded += it }
            time?.let { times += it }
        }
        val validTimes = valid.map { it.t }.toSet()
        return DecodedVerdicts(
            valid = valid,
            discarded = discarded.filterNot { it in validTimes }.distinct(),
            times = times.distinct(),
        )
    }

    /** The message as a JSON object, or `null` when the bytes are not UTF-8 JSON of one. */
    private fun parseObject(payload: ByteArray): JsonObject? =
        runCatching {
            val text = payload.decodeToString(throwOnInvalidSequence = true)
            json.parseToJsonElement(text) as? JsonObject
        }.getOrNull()

    /** One element as a verdict, or `null` when it does not have the shape of [WireVerdict]. */
    private fun decodeElement(element: JsonElement): WireVerdict? =
        runCatching { json.decodeFromJsonElement(WireVerdict.serializer(), withFiniteHeartRate(element)) }.getOrNull()

    /**
     * The element with a non-finite `hrBpm` (NaN, or 1e400, which the decoder refuses) read as JSON null, so that the rest
     * of the verdict is still decoded. [withHeartRateInRange] then keeps the verdict with a null heart rate.
     */
    private fun withFiniteHeartRate(element: JsonElement): JsonElement {
        val fields = element as? JsonObject ?: return element
        val heartRate = fields["hrBpm"] as? JsonPrimitive ?: return element
        val number = if (heartRate.isString) null else heartRate.content.toDoubleOrNull()
        return if (number != null && !number.isFinite()) JsonObject(fields + ("hrBpm" to JsonNull)) else element
    }

    /** The ack `{"v":1,"t":[...]}` for [times], in the given order. */
    fun encodeAck(times: List<Long>): ByteArray =
        json.encodeToString(WireVerdictAck.serializer(), WireVerdictAck(VERSION, times)).encodeToByteArray()

    /** The message for [verdicts], as the watch writes it. Used by tests and the golden fixture. */
    fun encode(verdicts: List<WireVerdict>): ByteArray =
        json.encodeToString(WireVerdictMessage.serializer(), WireVerdictMessage(VERSION, verdicts)).encodeToByteArray()

    /**
     * Whether a decoded verdict is usable: a time on the 30 s grid, readings within their ranges, and `fired` only when
     * worn with a probability. Nothing else is checked, so a verdict from a newer model still passes.
     */
    fun isValid(verdict: WireVerdict): Boolean =
        verdict.hasValidTime() &&
            verdict.hasValidReadings() &&
            verdict.hasValidFlags() &&
            verdict.model.isNotBlank() &&
            verdict.version.isNotBlank()

    private fun WireVerdict.hasValidTime(): Boolean = t > 0 && t % STEP_MS == 0L

    private fun WireVerdict.hasValidReadings(): Boolean {
        val probability = p
        val motionValue = motion
        val computed = computeMs
        return (probability == null || (probability.isFinite() && probability in 0.0..1.0)) &&
            (motionValue == null || (motionValue.isFinite() && motionValue >= 0.0)) &&
            imputed >= 0 &&
            (computed == null || computed >= 0)
    }

    /** A heart rate outside (0, [MAX_HEART_RATE_BPM]] bpm is not a reading: the verdict keeps its other readings. */
    private fun WireVerdict.withHeartRateInRange(): WireVerdict {
        val heartRate = hrBpm ?: return this
        val inRange = heartRate.isFinite() && heartRate > 0.0 && heartRate <= MAX_HEART_RATE_BPM
        return if (inRange) this else copy(hrBpm = null)
    }

    /** A verdict that fired has a probability and was worn: the watch sets `fired` only from a worn step's score. */
    private fun WireVerdict.hasValidFlags(): Boolean = !(fired && p == null) && !(fired && !worn)
}
