package pl.thelpy.wear.link

import kotlinx.serialization.SerializationException
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.model.SensorBatchAck
import pl.thelpy.core.model.ThelpyWireJson

/**
 * The watch end of the Data Layer contract (W-003): the shared [ThelpyWireJson] encoding of the `:core:model`
 * messages, so the watch and the phone produce and read the same bytes (golden fixtures in `contracts/wear`).
 */
internal object WireMessages {
    fun encodeBatch(batch: SensorBatch): String = ThelpyWireJson.encodeToString(SensorBatch.serializer(), batch)

    fun encodeMark(mark: MomentMarkEvent): String = ThelpyWireJson.encodeToString(MomentMarkEvent.serializer(), mark)

    /** The phone's ack, or `null` when the payload is not a valid ack (ignored: the batch stays pending). */
    fun decodeAck(payload: ByteArray): SensorBatchAck? =
        try {
            ThelpyWireJson.decodeFromString(SensorBatchAck.serializer(), payload.decodeToString())
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
}
