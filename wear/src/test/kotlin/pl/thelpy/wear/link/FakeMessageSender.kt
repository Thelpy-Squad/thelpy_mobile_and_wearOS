package pl.thelpy.wear.link

import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.model.ThelpyWireJson
import pl.thelpy.core.model.WatchPaths

/** [MessageSender] that records what it was given. [nearbyNode] `null` = no phone nearby. */
internal class FakeMessageSender(
    var nearbyNode: String? = PHONE,
) : MessageSender {
    val sent = mutableListOf<SentMessage>()

    /** Refuse sends after this many accepted ones (`null` = accept all). */
    var acceptOnly: Int? = null

    var nodeQueries: Int = 0
        private set

    override suspend fun nearbyPhoneNode(): String? {
        nodeQueries++
        return nearbyNode
    }

    override suspend fun send(
        nodeId: String,
        path: String,
        payload: ByteArray,
    ): Boolean {
        val limit = acceptOnly
        if (limit != null && sent.size >= limit) return false
        sent += SentMessage(nodeId, path, payload.decodeToString())
        return true
    }

    fun batches(): List<SensorBatch> =
        sent
            .filter { it.path == WatchPaths.SENSOR_BATCH }
            .map { ThelpyWireJson.decodeFromString(SensorBatch.serializer(), it.payload) }

    fun marks(): List<MomentMarkEvent> =
        sent
            .filter { it.path == WatchPaths.MOMENT_MARK }
            .map { ThelpyWireJson.decodeFromString(MomentMarkEvent.serializer(), it.payload) }

    companion object {
        const val PHONE = "phone-node"
    }
}

internal data class SentMessage(
    val nodeId: String,
    val path: String,
    val payload: String,
)
