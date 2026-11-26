package pl.thelpy.wear.link

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.model.WatchPaths
import java.io.File
import java.time.Duration
import java.util.concurrent.atomic.AtomicBoolean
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
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : MessageSender {
        private val appContext = context.applicationContext
        private val capabilityClient by lazy { Wearable.getCapabilityClient(appContext) }
        private val messageClient by lazy { Wearable.getMessageClient(appContext) }
        private val channelClient by lazy { Wearable.getChannelClient(appContext) }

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

        /**
         * Opens a channel to [nodeId] on [path] and writes [file] into it. The channel is not closed here: the phone
         * closes it once it has read, validated and stored the file and sent its ack (seen by [closedCallback]), so
         * nothing still in flight is cut off. A write past [RAW_WRITE_TIMEOUT] is cut by closing the channel (see
         * [writeWithinTimeout]); the wait for the phone's close is bounded by [RAW_PEER_CLOSE_TIMEOUT]. A timeout or
         * any other failure returns `false` and the file stays in the outbox. The callback is unregistered and the
         * channel closed on every path. Runs on the IO dispatcher.
         */
        @Suppress("TooGenericExceptionCaught")
        override suspend fun sendFile(
            nodeId: String,
            path: String,
            file: File,
        ): Boolean =
            withContext(ioDispatcher) {
                var opened: ChannelClient.Channel? = null
                var callback: ChannelClient.ChannelCallback? = null
                try {
                    val channel = channelClient.openChannel(nodeId, path).await()
                    opened = channel
                    val closed = CompletableDeferred<Unit>()
                    val listener = closedCallback(closed)
                    callback = listener
                    channelClient.registerChannelCallback(channel, listener).await()
                    if (writeWithinTimeout(channel, file)) {
                        withTimeoutOrNull(RAW_PEER_CLOSE_TIMEOUT.toMillis()) { closed.await() } != null
                    } else {
                        false
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                } finally {
                    withContext(NonCancellable) { opened?.let { cleanUp(it, callback) } }
                }
            }

        /**
         * Writes [file] into [channel] and closes the output stream. A watchdog closes the channel once
         * [RAW_WRITE_TIMEOUT] has passed without the write finishing: a blocked write then fails with an IOException,
         * even when the Play Services stream ignores thread interrupts. Whichever of the two finishes first wins, so a
         * write the watchdog cut returns `false` even if the copy had just returned.
         */
        @Suppress("TooGenericExceptionCaught", "RedundantSuspendModifier") // False positive: await() suspends.
        private suspend fun writeWithinTimeout(
            channel: ChannelClient.Channel,
            file: File,
        ): Boolean {
            val settled = AtomicBoolean(false)
            return coroutineScope {
                val watchdog =
                    launch {
                        delay(RAW_WRITE_TIMEOUT.toMillis())
                        if (settled.compareAndSet(false, true)) {
                            try {
                                channelClient.close(channel).await()
                            } catch (_: Exception) {
                                // Already closed: the blocked write fails on its own.
                            }
                        }
                    }
                try {
                    val out = channelClient.getOutputStream(channel).await()
                    runInterruptible(ioDispatcher) {
                        out.use { stream -> file.inputStream().use { input -> input.copyTo(stream) } }
                    }
                    settled.compareAndSet(false, true)
                } finally {
                    watchdog.cancel()
                }
            }
        }

        /** Completes [closed] when the channel is closed, which after the last byte is the phone's close. */
        private fun closedCallback(closed: CompletableDeferred<Unit>): ChannelClient.ChannelCallback =
            object : ChannelClient.ChannelCallback() {
                override fun onChannelClosed(
                    channel: ChannelClient.Channel,
                    closeReason: Int,
                    appSpecificErrorCode: Int,
                ) {
                    closed.complete(Unit)
                }
            }

        /** Unregisters [callback] and closes [channel]; each step ignores a failure (already closed, service gone). */
        @Suppress("TooGenericExceptionCaught", "RedundantSuspendModifier") // False positive: await() suspends.
        private suspend fun cleanUp(
            channel: ChannelClient.Channel,
            callback: ChannelClient.ChannelCallback?,
        ) {
            try {
                if (callback != null) channelClient.unregisterChannelCallback(channel, callback).await()
            } catch (_: Exception) {
                // Already gone: the close below still runs.
            }
            try {
                channelClient.close(channel).await()
            } catch (_: Exception) {
                // Closed already, by the phone or by an earlier attempt.
            }
        }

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

        private companion object {
            /**
             * Upper bound for writing one raw file. A stalled Data Layer link must not hold the flush (and the new
             * minute files behind it); a write that takes longer is cut off, counts as not sent and goes again later.
             */
            val RAW_WRITE_TIMEOUT: Duration = Duration.ofSeconds(60)

            /**
             * How long to wait for the phone to close the channel after the last byte. The phone closes it only once it
             * has read, validated and stored the file and sent its ack. Without that close the file is not confirmed:
             * the flush stops and the file goes again after the send interval (a truncated copy is rejected).
             */
            val RAW_PEER_CLOSE_TIMEOUT: Duration = Duration.ofSeconds(30)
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
