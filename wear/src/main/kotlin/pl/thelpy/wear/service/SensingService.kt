package pl.thelpy.wear.service

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import pl.thelpy.core.common.DefaultDispatcher
import javax.inject.Inject

/**
 * Foreground service of type `health` that collects the watch's sensor data (W-009): it runs [SensingPipeline] while
 * the "Zbieraj dane" toggle is on. It starts only with the required permissions granted ([SensingPermissions]),
 * shows the ongoing notification without values ([SensingNotification]) and stops itself when the toggle goes off.
 * A refused start (missing permission, platform refusal) still enters the foreground first and then leaves it, so
 * the platform never sees a foreground start without startForeground. Started and stopped by [CollectionController];
 * restarted by the system (sticky) and after boot ([BootReceiver]).
 * It logs nothing (no `Log` calls in this app; never sensor values).
 */
@AndroidEntryPoint
internal class SensingService : Service() {
    @Inject lateinit var pipeline: SensingPipeline

    @Inject lateinit var permissions: SensingPermissions

    @Inject lateinit var settings: CollectionSettings

    @Inject
    @DefaultDispatcher
    lateinit var defaultDispatcher: CoroutineDispatcher

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collection: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        // A start through startForegroundService must call startForeground before anything else, even when the
        // service then refuses to run: stopping without it crashes the app ("did not then call startForeground()").
        val foreground = enterForeground()
        if (!foreground || permissions.missingRequired().isNotEmpty()) {
            if (foreground) ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (collection == null) {
            collection = scope.launch(defaultDispatcher) { collect() }
            scope.launch {
                settings.enabled.first { enabled -> !enabled }
                stopSelf()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        // The pipeline stores its open window under NonCancellable after this.
        scope.cancel()
        collection = null
        super.onDestroy()
    }

    /**
     * Enters the foreground with the notification; `false` when the platform refused (no exception escapes). Without a
     * health permission a health-type service is refused with a SecurityException (API 34+).
     */
    private fun enterForeground(): Boolean =
        try {
            ServiceCompat.startForeground(
                this,
                SensingNotification.ID,
                SensingNotification.build(this),
                foregroundType(),
            )
            true
        } catch (
            @Suppress("SwallowedException") e: IllegalStateException,
        ) {
            // ForegroundServiceStartNotAllowedException (API 31+) is one: a start the platform does not allow now.
            false
        } catch (
            @Suppress("SwallowedException") e: SecurityException,
        ) {
            // A health-type foreground service without a granted health or activity permission.
            false
        }

    private suspend fun collect() {
        try {
            pipeline.run()
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
        ) {
            // A tracker or storage failure ends this collection; nothing is logged (no values may leak).
            scope.launch { stopSelf() }
        }
    }

    private fun foregroundType(): Int =
        if (Build.VERSION.SDK_INT >=
            Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        ) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
        } else {
            0
        }
}
