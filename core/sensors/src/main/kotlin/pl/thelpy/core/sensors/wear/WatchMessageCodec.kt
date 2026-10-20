package pl.thelpy.core.sensors.wear

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import pl.thelpy.core.model.EdaSample
import pl.thelpy.core.model.IbiSample
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.MotionSample
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.model.SensorBatchAck
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.UUID

/**
 * JSON of the Data Layer messages (SPEC §10.1), UTF-8. Field names are those of the `:core:model` types; instants are
 * ISO-8601 strings (`2026-03-02T08:00:00.812Z`), ids are UUID strings. Unknown fields are ignored (a newer watch app
 * may add some); `eda` and `motion` may be omitted (empty). Anything else that does not fit — invalid JSON, a missing
 * required field, a bad UUID or instant, a blank `deviceId`, a non-finite number — makes the whole message malformed:
 * the decoder returns `null` and the message is dropped without an acknowledgement.
 *
 * Example `/thelpy/sensor-batch` payload:
 * ```json
 * {"batchId":"5f0c…","deviceId":"watch-1","sentAt":"2026-03-02T08:01:00Z",
 *  "ibi":[{"ts":"2026-03-02T08:00:00.812Z","ms":812,"status":0}],
 *  "eda":[{"ts":"2026-03-02T08:00:00Z","value":2.1}],
 *  "motion":[{"ts":"2026-03-02T08:00:00Z","variance":0.02}]}
 * ```
 */
internal object WatchMessageCodec {
    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    fun decodeBatch(payload: ByteArray): SensorBatch? =
        decode(payload) {
            json.decodeFromString<SensorBatchJson>(it).toModel()
        }

    fun decodeMark(payload: ByteArray): MomentMarkEvent? =
        decode(payload) {
            json.decodeFromString<MomentMarkJson>(it).toModel()
        }

    fun encodeAck(ack: SensorBatchAck): ByteArray =
        json.encodeToString(AckJson(ack.batchId.toString())).encodeToByteArray()

    /** Encodes a batch exactly as the watch sends it (tests, simulator tools). */
    fun encodeBatch(batch: SensorBatch): ByteArray =
        json
            .encodeToString(
                SensorBatchJson(
                    batchId = batch.batchId.toString(),
                    deviceId = batch.deviceId,
                    sentAt = batch.sentAt.toString(),
                    ibi = batch.ibi.map { IbiJson(it.ts.toString(), it.ms, it.status) },
                    eda = batch.eda.map { EdaJson(it.ts.toString(), it.value) },
                    motion = batch.motion.map { MotionJson(it.ts.toString(), it.variance) },
                ),
            ).encodeToByteArray()

    fun encodeMark(event: MomentMarkEvent): ByteArray =
        json.encodeToString(MomentMarkJson(event.id.toString(), event.ts.toString())).encodeToByteArray()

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

private fun String.toUuid(): UUID = UUID.fromString(this)

private fun String.toInstant(): Instant = Instant.parse(this)

private fun SensorBatchJson.toModel(): SensorBatch {
    require(deviceId.isNotBlank()) { "blank deviceId" }
    return SensorBatch(
        batchId = batchId.toUuid(),
        deviceId = deviceId,
        sentAt = sentAt.toInstant(),
        ibi = ibi.map { IbiSample(it.ts.toInstant(), it.ms, it.status) },
        eda = eda.map { EdaSample(it.ts.toInstant(), it.value.finite()) },
        motion = motion.map { MotionSample(it.ts.toInstant(), it.variance.finite()) },
    )
}

private fun MomentMarkJson.toModel(): MomentMarkEvent = MomentMarkEvent(id.toUuid(), ts.toInstant())

private fun Float.finite(): Float {
    require(isFinite()) { "non-finite value" }
    return this
}

@Serializable
private data class SensorBatchJson(
    val batchId: String,
    val deviceId: String,
    val sentAt: String,
    val ibi: List<IbiJson>,
    val eda: List<EdaJson> = emptyList(),
    val motion: List<MotionJson> = emptyList(),
)

@Serializable
private data class IbiJson(
    val ts: String,
    val ms: Int,
    val status: Int,
)

@Serializable
private data class EdaJson(
    val ts: String,
    val value: Float,
)

@Serializable
private data class MotionJson(
    val ts: String,
    val variance: Float,
)

@Serializable
private data class MomentMarkJson(
    val id: String,
    val ts: String,
)

@Serializable
private data class AckJson(
    val batchId: String,
)
