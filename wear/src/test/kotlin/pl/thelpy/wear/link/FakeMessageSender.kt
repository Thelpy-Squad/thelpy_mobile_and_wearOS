package pl.thelpy.wear.link

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.model.ThelpyWireJson
import pl.thelpy.core.model.WatchPaths
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList

/**
 * [MessageSender] that records what it was given. [nearbyNode] `null` = no phone nearby. [sendDelay] makes every send
 * take that long (virtual time in coroutine tests). [phoneReturns] is the fake reachability source: it makes the phone
 * nearby and tells the listeners ([phoneReachability]). Thread-safe, so Hilt tests may send from the app scope.
 */
internal class FakeMessageSender(
    nearbyNode: String? = PHONE,
) : MessageSender {
    @Volatile var nearbyNode: String? = nearbyNode

    val sent: MutableList<SentMessage> = CopyOnWriteArrayList()

    /** Refuse sends after this many accepted ones (`null` = accept all). */
    @Volatile var acceptOnly: Int? = null

    @Volatile var sendDelay: Duration = Duration.ZERO

    @Volatile var nodeQueries: Int = 0
        private set

    private val reachability = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)

    /** How many collectors listen for the phone (a registered capability listener each). */
    val reachabilityListeners: StateFlow<Int> get() = reachability.subscriptionCount

    override suspend fun nearbyPhoneNode(): String? {
        nodeQueries++
        return nearbyNode
    }

    override suspend fun send(
        nodeId: String,
        path: String,
        payload: ByteArray,
    ): Boolean {
        if (!sendDelay.isZero) delay(sendDelay.toMillis())
        val limit = acceptOnly
        if (limit != null && sent.size >= limit) return false
        sent += SentMessage(nodeId, path, payload.decodeToString())
        return true
    }

    override fun phoneReachability(): Flow<Boolean> = reachability

    /** The phone comes back in range: [nearbyNode] is set and the capability listeners hear it. */
    fun phoneReturns(node: String = PHONE) {
        nearbyNode = node
        reachability.tryEmit(true)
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
