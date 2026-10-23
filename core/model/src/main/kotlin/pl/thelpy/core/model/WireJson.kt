package pl.thelpy.core.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import java.time.Instant
import java.util.UUID

/**
 * The one JSON configuration of the watch ↔ phone messages (Watch.kt), used by the phone codec and the `:wear` app.
 * Unknown fields are ignored (a newer peer may add some), `null`s and default values (empty `eda`/`motion`) are not
 * written. Changing it changes the wire format: the golden fixtures in `contracts/wear` must keep matching.
 */
public val ThelpyWireJson: Json =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

/** [Instant] as an ISO-8601 string (`Instant.toString()` / `Instant.parse()`). */
internal object InstantIsoSerializer : KSerializer<Instant> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("pl.thelpy.core.model.Instant", PrimitiveKind.STRING)

    override fun serialize(
        encoder: Encoder,
        value: Instant,
    ) {
        encoder.encodeString(value.toString())
    }

    override fun deserialize(decoder: Decoder): Instant = Instant.parse(decoder.decodeString())
}

/** [UUID] as its canonical string. */
internal object UuidStringSerializer : KSerializer<UUID> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("pl.thelpy.core.model.UUID", PrimitiveKind.STRING)

    override fun serialize(
        encoder: Encoder,
        value: UUID,
    ) {
        encoder.encodeString(value.toString())
    }

    override fun deserialize(decoder: Decoder): UUID = UUID.fromString(decoder.decodeString())
}
