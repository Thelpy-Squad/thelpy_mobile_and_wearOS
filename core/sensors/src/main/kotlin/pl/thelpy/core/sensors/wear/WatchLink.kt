package pl.thelpy.core.sensors.wear

import kotlinx.coroutines.flow.Flow
import pl.thelpy.core.model.WatchPaths

/**
 * The parts of the Wearable Data Layer that [WearSensorSource] uses, behind small seams so the receiver logic is
 * tested on the JVM with fakes (`GmsWatchLink` is the real implementation; no device is available to the agent).
 */
internal interface WatchMessenger {
    /** Sends [payload] on [path] to the node [nodeId]; throws when the Data Layer rejects the message. */
    suspend fun send(
        nodeId: String,
        path: String,
        payload: ByteArray,
    )
}

/** A watch reachable over the Data Layer that runs the Thelpy watch app (advertises [WatchPaths.CAP_WATCH]). */
internal data class WatchNode(
    val id: String,
    val displayName: String,
    val nearby: Boolean,
)

internal interface WatchNodes {
    /** Reachable nodes with the Thelpy capability: the current list first, then every change. */
    fun observeReachable(): Flow<List<WatchNode>>
}
