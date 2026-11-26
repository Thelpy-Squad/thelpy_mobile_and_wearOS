package pl.thelpy.core.sensors.wear

import kotlinx.serialization.SerializationException
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.RawFileAck
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.model.SensorBatchAck
import pl.thelpy.core.model.ThelpyWireJson
import java.time.format.DateTimeParseException

/**
 * JSON of the Data Layer messages (SPEC §10.1), UTF-8, through the shared [ThelpyWireJson] and the `@Serializable`
 * `:core:model` types (W-003; golden examples in `contracts/wear`). Instants are ISO-8601 strings, ids are UUID
 * strings. Unknown fields are ignored (a newer watch app may add some); `eda` and `motion` may be omitted (empty), as
 * may `eda[].status`. Anything else that does not fit — invalid JSON, a missing required field, a bad UUID or
 * instant, a blank `deviceId`, a non-finite number — makes the whole message malformed: the decoder returns `null`
 * and the message is dropped without an acknowledgement.
 *
 * Example `/thelpy/sensor-batch` payload:
 * ```json
 * {"batchId":"5f0c…","deviceId":"a7e3…","sentAt":"2026-03-02T08:01:00Z",
 *  "ibi":[{"ts":"2026-03-02T08:00:00.812Z","ms":812,"status":0}],
 *  "eda":[{"ts":"2026-03-02T08:00:00Z","value":2.1,"status":0}],
 *  "motion":[{"ts":"2026-03-02T08:00:00Z","variance":0.02}]}
 * ```
 */
internal object WatchMessageCodec {
    fun decodeBatch(payload: ByteArray): SensorBatch? =
        decode(payload) {
            ThelpyWireJson.decodeFromString(SensorBatch.serializer(), it).validated()
        }

    fun decodeMark(payload: ByteArray): MomentMarkEvent? =
        decode(payload) {
            ThelpyWireJson.decodeFromString(MomentMarkEvent.serializer(), it)
        }

    fun encodeAck(ack: SensorBatchAck): ByteArray =
        ThelpyWireJson.encodeToString(SensorBatchAck.serializer(), ack).encodeToByteArray()

    /** Arousal test: acknowledgement of a raw watch file, `{"fileId":"…"}`, sent on `WatchPaths.ACK_RAW`. */
    fun encodeRawAck(ack: RawFileAck): ByteArray =
        ThelpyWireJson.encodeToString(RawFileAck.serializer(), ack).encodeToByteArray()

    /** Encodes a batch exactly as the watch sends it (tests, simulator tools). */
    fun encodeBatch(batch: SensorBatch): ByteArray =
        ThelpyWireJson.encodeToString(SensorBatch.serializer(), batch).encodeToByteArray()

    fun encodeMark(event: MomentMarkEvent): ByteArray =
        ThelpyWireJson.encodeToString(MomentMarkEvent.serializer(), event).encodeToByteArray()

    private inline fun <T> decode(
        payload: ByteArray,
        block: (String) -> T,
    ): T? =
        try {
            block(payload.decodeToString(throwOnInvalidSequence = true))
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            // Invalid UTF-8, UUID, failed require(), and kotlinx.serialization's own IllegalArgumentExceptions.
            null
        } catch (_: DateTimeParseException) {
            null
        } catch (_: CharacterCodingException) {
            null
        }
}

/** What the JSON schema cannot express: a non-blank `deviceId` and finite numbers. */
private fun SensorBatch.validated(): SensorBatch {
    require(deviceId.isNotBlank()) { "blank deviceId" }
    require(eda.all { it.value.isFinite() } && motion.all { it.variance.isFinite() }) { "non-finite value" }
    return this
}
