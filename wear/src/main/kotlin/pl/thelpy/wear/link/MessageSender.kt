package pl.thelpy.wear.link

import kotlinx.coroutines.flow.Flow
import java.io.File

/**
 * The watch's only way out (M9 brief §7): Data Layer messages to the paired phone. Implementations talk only to a
 * node that advertises [pl.thelpy.core.model.WatchPaths.CAP_PHONE] and is nearby (Bluetooth / local Wi-Fi), never
 * through the cloud relay and never to a server. Real one: [DataLayerSender]; tests use a fake.
 */
internal interface MessageSender {
    /** Id of a nearby phone node running Thelpy, or `null` when none is nearby (or the query failed). */
    suspend fun nearbyPhoneNode(): String?

    /** Hands [payload] to the Data Layer for [nodeId] on [path]; `false` when it was refused (retried later). */
    suspend fun send(
        nodeId: String,
        path: String,
        payload: ByteArray,
    ): Boolean

    /**
     * Arousal test: streams [file] to [nodeId] over a channel on [path] (a raw minute is too large for a message).
     * `true` once the whole file was written and the channel closed; `false` on any failure, and the file stays for
     * the next flush.
     */
    suspend fun sendFile(
        nodeId: String,
        path: String,
        file: File,
    ): Boolean

    /**
     * Whether a nearby phone node running Thelpy is reachable, emitted when that may have changed (CapabilityClient
     * capability-changed listener, registered only while collected; no polling). Ends without a value when the Data
     * Layer is unavailable.
     */
    fun phoneReachability(): Flow<Boolean>
}
