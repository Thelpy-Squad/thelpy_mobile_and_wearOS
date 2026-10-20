package pl.thelpy.core.sensors.wear

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import dagger.hilt.EntryPoints
import kotlinx.coroutines.runBlocking

/**
 * Receives the watch messages (SPEC §10.1) and hands them to [WearSensorSource]. Declared only in the manifest of
 * `:app/src/remote`: `exported="true"`, intent filter action `com.google.android.gms.wearable.MESSAGE_RECEIVED` with
 * `<data android:scheme="wear" android:host="*" android:pathPrefix="/thelpy" />` (SPEC §10.1, §12).
 *
 * Not an `@AndroidEntryPoint`: that would be aggregated into every Hilt component with this module on its classpath
 * (the mock flavor and library tests too). The source comes from [WearSensorSourceEntryPoint], which only the remote
 * flavor's component implements.
 */
public class WearSensorListenerService : WearableListenerService() {
    private val source: WearSensorSource by lazy {
        EntryPoints.get(applicationContext, WearSensorSourceEntryPoint::class.java).wearSensorSource()
    }

    /**
     * Called on a background thread of the listener service. Blocks until the batch is stored and acknowledged, so
     * the work finishes while the system keeps the service bound (an unacknowledged batch is resent by the watch).
     */
    override fun onMessageReceived(messageEvent: MessageEvent) {
        val nodeId = messageEvent.sourceNodeId
        val path = messageEvent.path
        val payload = messageEvent.data
        runBlocking { source.onMessage(nodeId, path, payload) }
    }
}

/**
 * How [WearSensorListenerService] reaches the app's [WearSensorSource]. Deliberately not an `@EntryPoint` here:
 * `:app/src/remote` declares an `@EntryPoint @InstallIn(SingletonComponent::class)` interface extending this one.
 */
public interface WearSensorSourceEntryPoint {
    public fun wearSensorSource(): WearSensorSource
}
