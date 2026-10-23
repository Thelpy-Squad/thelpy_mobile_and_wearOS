package pl.thelpy.wear.link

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
}
