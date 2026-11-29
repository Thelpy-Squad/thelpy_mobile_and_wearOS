package pl.thelpy.wear.arousal

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * Arousal field test (debug builds only, D-099): the watch end of the verdict messages (spec §1.1; golden examples in
 * `contracts/wear/arousal-verdicts*.example.json`, owned by the phone side). Field names are the wire keys and their
 * declaration order is the byte order on the wire.
 */

/** Message paths of the verdicts. Both sit under the existing Data Layer filters (`/thelpy`, `/thelpy/ack`). */
internal object ArousalPaths {
    /** Watch → nearby phone: up to [ArousalVerdictCodec.MAX_PER_MESSAGE] verdicts, oldest first. */
    const val VERDICTS: String = "/thelpy/arousal/verdicts"

    /** Phone → watch: the times of the verdicts the phone has stored. */
    const val ACK: String = "/thelpy/ack/arousal-verdicts"
}

/**
 * One model step's verdict. [t] end of the 150 s window (epoch ms, a multiple of 30 s, the key); [p] null when not
 * [worn]; [onWrist] = not charging and a valid heart rate in the minute before [t] (spec §2.7; read as false when
 * missing); [motion] null when there was no accelerometer sample; [computeMs] the step's compute time.
 */
@Serializable
internal data class WireVerdict(
    val t: Long,
    val p: Double? = null,
    val fired: Boolean,
    val worn: Boolean,
    val onWrist: Boolean = false,
    val imputed: Int,
    val motion: Double? = null,
    val model: String,
    val version: String,
    val computeMs: Long,
    /**
     * [hrBpm]: the step's mean heart rate (bpm, one decimal), null when the window had no valid beat. An older phone
     * ignores it (unknown keys are ignored); an older message without it reads null.
     */
    val hrBpm: Double? = null,
)

/** `{"v":1,"verdicts":[...]}`. */
@Serializable
internal data class WireVerdictMessage(
    val v: Int,
    val verdicts: List<WireVerdict>,
)

/** `{"v":1,"t":[...]}`. */
@Serializable
internal data class WireVerdictAck(
    val v: Int,
    val t: List<Long>,
)

/** Encodes the verdict messages and decodes the phone's acks. */
internal object ArousalVerdictCodec {
    const val VERSION: Int = 1

    /** Most verdicts in one message. */
    const val MAX_PER_MESSAGE: Int = 120

    /**
     * Nulls are written (`"p":null`, `"motion":null`) and every key is written, as in the golden example; unknown keys
     * are ignored on read. Not `ThelpyWireJson`, which omits nulls.
     */
    val json: Json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = true
            encodeDefaults = true
        }

    /** The message for [verdicts] (UTF-8, no trailing newline). */
    fun encode(verdicts: List<WireVerdict>): ByteArray =
        json.encodeToString(WireVerdictMessage.serializer(), WireVerdictMessage(VERSION, verdicts)).encodeToByteArray()

    /** The verdicts of a message, or `null` when [payload] is not one of version [VERSION]. */
    fun decode(payload: ByteArray): List<WireVerdict>? =
        parse(payload) { json.decodeFromString(WireVerdictMessage.serializer(), it) }
            ?.takeIf { it.v == VERSION }
            ?.verdicts

    /** The ack for [times] (used by tests; the phone sends it). */
    fun encodeAck(times: List<Long>): ByteArray =
        json.encodeToString(WireVerdictAck.serializer(), WireVerdictAck(VERSION, times)).encodeToByteArray()

    /** The acked times, or `null` when [payload] is not an ack of version [VERSION] (ignored). */
    fun decodeAck(payload: ByteArray): List<Long>? =
        parse(payload) { json.decodeFromString(WireVerdictAck.serializer(), it) }
            ?.takeIf { it.v == VERSION }
            ?.t

    private fun <T> parse(
        payload: ByteArray,
        read: (String) -> T,
    ): T? =
        try {
            read(payload.decodeToString(throwOnInvalidSequence = true))
        } catch (_: IllegalArgumentException) {
            // SerializationException is one: not JSON of this shape.
            null
        } catch (_: CharacterCodingException) {
            null
        }
}
