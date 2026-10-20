package pl.thelpy.core.sensors.wear

import kotlinx.coroutines.flow.Flow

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

/** A watch reachable over the Data Layer that runs the Thelpy watch app (advertises [WatchCapability.NAME]). */
internal data class WatchNode(
    val id: String,
    val displayName: String,
    val nearby: Boolean,
)

internal interface WatchNodes {
    /** Reachable nodes with the Thelpy capability: the current list first, then every change. */
    fun observeReachable(): Flow<List<WatchNode>>
}

/**
 * Capability the team's `:wear` app must declare in `res/values/wear.xml`
 * (`<string-array name="android_wear_capabilities"><item>thelpy_watch</item></string-array>`), so the phone shows
 * a watch as connected only when the Thelpy watch app is installed on it, not for any paired watch.
 */
public object WatchCapability {
    public const val NAME: String = "thelpy_watch"
}
