package pl.thelpy.wear.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import pl.thelpy.wear.di.ApplicationScope
import javax.inject.Inject

/**
 * Restarts the collection after the watch boots, or after the app was updated, if "Zbieraj dane" is on (W-009). Not
 * exported: the platform still delivers these system broadcasts. Both are allowed background starts of a foreground
 * service. The toggle is read from DataStore asynchronously ([goAsync]).
 */
@AndroidEntryPoint
internal class BootReceiver : BroadcastReceiver() {
    @Inject lateinit var controller: CollectionController

    @Inject
    @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action !in HANDLED) return
        val pending: PendingResult? = goAsync()
        scope.launch {
            try {
                controller.restore()
            } finally {
                pending?.finish()
            }
        }
    }

    private companion object {
        val HANDLED = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)
    }
}
