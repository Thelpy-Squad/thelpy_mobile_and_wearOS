package pl.thelpy.core.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.modules.SerializersModule
import pl.thelpy.core.network.generated.infrastructure.LocalDateAdapter
import pl.thelpy.core.network.generated.infrastructure.OffsetDateTimeAdapter
import pl.thelpy.core.network.generated.infrastructure.UUIDAdapter
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID

/** JSON configurations for the generated contract DTOs (SPEC §8). */
public object NetworkJson {
    /** Serializers for the `@Contextual` types the generated DTOs use (`date`, `date-time`, `uuid`). */
    public val contractModule: SerializersModule =
        SerializersModule {
            contextual(LocalDate::class, LocalDateAdapter)
            contextual(OffsetDateTime::class, OffsetDateTimeAdapter)
            contextual(UUID::class, UUIDAdapter)
        }

    /**
     * Production decoding: tolerant to fields and enum values added by newer servers (unknown enum values map
     * to `unknown_default_open_api`), and nulls are omitted when encoding requests.
     */
    public val production: Json =
        Json {
            serializersModule = contractModule
            ignoreUnknownKeys = true
            coerceInputValues = true
            explicitNulls = false
        }

    /**
     * Strict decoding for contract-conformance tests of fixtures (SPEC §9.1): unknown keys and invalid values
     * fail instead of being dropped.
     */
    public val strict: Json =
        Json {
            serializersModule = contractModule
            ignoreUnknownKeys = false
            coerceInputValues = false
        }
}
