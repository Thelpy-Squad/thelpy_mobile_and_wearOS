package pl.thelpy.wear.service

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Starts and stops data collection (W-009). The "Zbieraj dane" toggle calls [setEnabled]; boot (and app update)
 * calls [restore]. The service starts only with the required permissions granted ([SensingPermissions]); without
 * them the toggle still remembers the choice and the status screen asks for the permissions (W-011).
 */
@Singleton
internal class CollectionController
    @Inject
    constructor(
        private val settings: CollectionSettings,
        private val permissions: SensingPermissions,
        private val service: SensingServiceStarter,
    ) {
        /** Stores the toggle and starts or stops the service accordingly. */
        suspend fun setEnabled(enabled: Boolean): CollectionState {
            settings.setEnabled(enabled)
            return if (enabled) {
                startIfPermitted()
            } else {
                service.stop()
                CollectionState.STOPPED
            }
        }

        /** Starts the service again if the toggle is on (after boot); does nothing when it is off. */
        @Suppress("RedundantSuspendModifier") // False positive: reads the toggle from DataStore.
        suspend fun restore(): CollectionState =
            if (settings.enabled.first()) startIfPermitted() else CollectionState.STOPPED

        private fun startIfPermitted(): CollectionState =
            if (permissions.missingRequired().isEmpty()) {
                service.start()
                CollectionState.STARTED
            } else {
                CollectionState.NEEDS_PERMISSIONS
            }
    }

/** Outcome of a toggle or restore. */
internal enum class CollectionState {
    STARTED,
    STOPPED,

    /** The toggle is on but a required permission is missing: nothing was started. */
    NEEDS_PERMISSIONS,
}

/** Starts and stops [SensingService]; a fake in JVM tests of callers that must not start services. */
internal interface SensingServiceStarter {
    fun start()

    fun stop()
}

/** [SensingServiceStarter] with the platform: a foreground-service start (boot is an allowed background start). */
internal class AndroidSensingServiceStarter
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : SensingServiceStarter {
        private val context = context.applicationContext

        override fun start() {
            ContextCompat.startForegroundService(context, intent())
        }

        override fun stop() {
            context.stopService(intent())
        }

        private fun intent(): Intent = Intent(context, SensingService::class.java)
    }
