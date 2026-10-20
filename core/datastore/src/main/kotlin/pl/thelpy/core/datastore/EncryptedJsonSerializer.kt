package pl.thelpy.core.datastore

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.okio.OkioSerializer
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import okio.BufferedSink
import okio.BufferedSource
import pl.thelpy.core.datastore.crypto.CryptoProvider
import java.security.GeneralSecurityException

/**
 * DataStore serializer storing a JSON document encrypted by [CryptoProvider]: nothing on disk is plaintext.
 *
 * An empty file yields [defaultValue]. A file that cannot be decrypted or decoded (lost Keystore key, tampering,
 * incompatible format) raises [CorruptionException]; the stores install a corruption handler that falls back to
 * the default, so the app starts signed out with default settings instead of crashing.
 */
internal class EncryptedJsonSerializer<T>(
    private val crypto: CryptoProvider,
    private val serializer: KSerializer<T>,
    override val defaultValue: T,
) : OkioSerializer<T> {
    override suspend fun readFrom(source: BufferedSource): T {
        val blob = source.readByteArray()
        if (blob.isEmpty()) return defaultValue
        val plaintext =
            try {
                crypto.decrypt(blob)
            } catch (e: GeneralSecurityException) {
                throw CorruptionException("Cannot decrypt DataStore file", e)
            }
        return try {
            StoreJson.decodeFromString(serializer, plaintext.decodeToString())
        } catch (e: IllegalArgumentException) {
            // Also covers kotlinx.serialization.SerializationException.
            throw CorruptionException("Cannot decode DataStore file", e)
        }
    }

    override suspend fun writeTo(
        t: T,
        sink: BufferedSink,
    ) {
        sink.write(crypto.encrypt(StoreJson.encodeToString(serializer, t).encodeToByteArray()))
    }
}

/** Lenient on read (documents written by newer or older app versions). */
internal val StoreJson: Json =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
