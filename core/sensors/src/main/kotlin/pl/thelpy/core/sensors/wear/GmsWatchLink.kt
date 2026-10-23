package pl.thelpy.core.sensors.wear

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.CapabilityInfo
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import pl.thelpy.core.model.WatchPaths
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * The real Data Layer behind [WatchMessenger] and [WatchNodes]: `MessageClient` for the ack, `CapabilityClient` for
 * the connection state. The clients are created on first use, so building the graph touches no Play Services code.
 * Compile-checked only on the JVM; the on-device test needs the team's `:wear` build (BLOCKERS B-002).
 */
internal class GmsWatchLink(
    context: Context,
) : WatchMessenger,
    WatchNodes {
    private val appContext = context.applicationContext
    private val messageClient by lazy { Wearable.getMessageClient(appContext) }
    private val capabilityClient by lazy { Wearable.getCapabilityClient(appContext) }

    override suspend fun send(
        nodeId: String,
        path: String,
        payload: ByteArray,
    ) {
        messageClient.sendMessage(nodeId, path, payload).await()
    }

    override fun observeReachable(): Flow<List<WatchNode>> =
        callbackFlow {
            val listener = CapabilityClient.OnCapabilityChangedListener { info -> trySend(info.toNodes()) }
            capabilityClient.addListener(listener, WatchPaths.CAP_WATCH).await()
            send(
                capabilityClient
                    .getCapability(
                        WatchPaths.CAP_WATCH,
                        CapabilityClient.FILTER_REACHABLE,
                    ).await()
                    .toNodes(),
            )
            awaitClose { capabilityClient.removeListener(listener, WatchPaths.CAP_WATCH) }
        }

    private fun CapabilityInfo.toNodes(): List<WatchNode> =
        nodes.map { WatchNode(id = it.id, displayName = it.displayName, nearby = it.isNearby) }.sortedBy { it.id }
}

/**
 * `Task.await()` without the extra kotlinx-coroutines-play-services artifact. (detekt does not see that the inline
 * `suspendCancellableCoroutine` suspends, hence the suppression.)
 */
@Suppress("RedundantSuspendModifier")
internal suspend fun <T> Task<T>.await(): T =
    suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { result -> continuation.resume(result) }
        addOnFailureListener { error -> continuation.resumeWithException(error) }
        addOnCanceledListener { continuation.cancel() }
    }
