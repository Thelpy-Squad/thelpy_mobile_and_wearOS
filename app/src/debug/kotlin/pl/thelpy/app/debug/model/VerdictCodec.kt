package pl.thelpy.app.debug.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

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

internal object VerdictCodec {
    const val VERSION: Int = 1

    /** The watch's cap per message; the phone accepts a longer list without complaint (it only documents the limit). */
    const val MAX_PER_MESSAGE: Int = 120

    /** One verdict per 30 s step; a verdict time is the end of its 150 s window, on this grid. */
    private const val STEP_MS: Long = 30_000

    /**
     * Explicit nulls and ignored unknown keys: the golden fixture writes `"p":null` and `"motion":null`, so a null is a
     * value on the wire and is written as one. A newer watch may add keys, which are ignored. Missing `p`, `motion` and
     * `computeMs` read as null. This is deliberately not [pl.thelpy.core.model.ThelpyWireJson], which omits nulls.
     */
    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = true
            encodeDefaults = true
        }

    /**
     * The verdicts of one message, or `null` when the payload is garbage: not UTF-8 JSON of this shape, or a `v` other
     * than [VERSION]. Garbage is ignored and never acked. Invalid verdicts (see [isValid]) are dropped, the rest kept;
     * they are never acked either, so the watch keeps them until its 24 h retention runs out.
     */
    fun decode(payload: ByteArray): List<WireVerdict>? {
        val message = parseMessage(payload)
        return if (message != null && message.v == VERSION) message.verdicts.filter { isValid(it) } else null
    }

    /** The message as the watch wrote it, or `null` when the bytes are not UTF-8 JSON of [WireVerdictMessage]. */
    private fun parseMessage(payload: ByteArray): WireVerdictMessage? =
        runCatching {
            val text = payload.decodeToString(throwOnInvalidSequence = true)
            json.decodeFromString(WireVerdictMessage.serializer(), text)
        }.getOrNull()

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

    /** A verdict that fired has a probability and was worn: the watch sets `fired` only from a worn step's score. */
    private fun WireVerdict.hasValidFlags(): Boolean = !(fired && p == null) && !(fired && !worn)
}
