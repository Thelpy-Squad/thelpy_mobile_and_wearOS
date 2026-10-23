package pl.thelpy.wear.link

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Wearable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import pl.thelpy.core.model.WatchPaths
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * [MessageSender] on the Wearable Data Layer: `CapabilityClient` finds the phone app (capability
 * [WatchPaths.CAP_PHONE], reachable), [selectNearbyPhone] keeps only a node with `isNearby == true` (a node reached
 * through the cloud relay is never used), `MessageClient.sendMessage` sends one message. The clients are created on
 * first use. [phoneReachability] listens for changes of the phone capability (`addListener`, removed when the
 * collector stops). Checked on the JVM only by compilation; the on-device check is in WEAR_DEVICE_CHECKS.
 */
@Singleton
internal class DataLayerSender
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : MessageSender {
        private val appContext = context.applicationContext
        private val capabilityClient by lazy { Wearable.getCapabilityClient(appContext) }
        private val messageClient by lazy { Wearable.getMessageClient(appContext) }

        override suspend fun nearbyPhoneNode(): String? =
            dataLayerCall {
                val info =
                    capabilityClient
                        .getCapability(
                            WatchPaths.CAP_PHONE,
                            CapabilityClient.FILTER_REACHABLE,
                        ).await()
                selectNearbyPhone(info.nodes.map { PhoneNode(id = it.id, nearby = it.isNearby) })
            }

        override suspend fun send(
            nodeId: String,
            path: String,
            payload: ByteArray,
        ): Boolean =
            dataLayerCall {
                messageClient.sendMessage(nodeId, path, payload).await()
                true
            } ?: false

        override fun phoneReachability(): Flow<Boolean> =
            callbackFlow {
                val listener =
                    CapabilityClient.OnCapabilityChangedListener { info ->
                        trySend(
                            selectNearbyPhone(info.nodes.map { PhoneNode(id = it.id, nearby = it.isNearby) }) != null,
                        )
                    }
                val registered =
                    dataLayerCall {
                        capabilityClient.addListener(listener, WatchPaths.CAP_PHONE).await()
                        true
                    } ?: false
                if (!registered) {
                    close()
                    return@callbackFlow
                }
                // A phone that became reachable before the listener was registered.
                send(nearbyPhoneNode() != null)
                awaitClose { capabilityClient.removeListener(listener, WatchPaths.CAP_PHONE) }
            }

        /** Play Services failures (not connected, API unavailable, …) become `null`: the outbox keeps the data. */
        @Suppress("TooGenericExceptionCaught")
        private suspend fun <T> dataLayerCall(block: suspend () -> T): T? =
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
    }

/** A node advertising the phone capability, as far as the choice needs it. */
internal data class PhoneNode(
    val id: String,
    val nearby: Boolean,
)

/** The nearby phone node (lowest id when several), never one reached only through the cloud. */
internal fun selectNearbyPhone(nodes: List<PhoneNode>): String? = nodes.filter { it.nearby }.minByOrNull { it.id }?.id

/** `Task.await()` without the kotlinx-coroutines-play-services artifact. */
@Suppress("RedundantSuspendModifier")
private suspend fun <T> Task<T>.await(): T =
    suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { result -> continuation.resume(result) }
        addOnFailureListener { error -> continuation.resumeWithException(error) }
        addOnCanceledListener { continuation.cancel() }
    }
