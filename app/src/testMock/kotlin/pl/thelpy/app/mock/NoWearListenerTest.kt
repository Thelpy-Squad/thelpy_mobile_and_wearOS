package pl.thelpy.app.mock

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The mock flavor (`pl.thelpy.app.mock`) can never pair with the watch app (SPEC §10.1), so it declares no Data Layer
 * listener (T-062) and no Data Layer capability (W-004): no exported component beyond `MainActivity` (SPEC §12).
 * Skipped only in mockDebug built with `-Pthelpy.realWatch=true` (D-082), where `WearWiringTest` runs instead.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class NoWearListenerTest {
    @Before
    fun simulatedWatchOnly() {
        assumeSimulatedWatch()
    }

    @Test
    fun noServiceReceivesWatchMessages() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val intent =
            Intent("com.google.android.gms.wearable.MESSAGE_RECEIVED")
                .setData(Uri.parse("wear://node-1/thelpy/sensor-batch"))
                .setPackage(context.packageName)

        assertEquals(0, context.packageManager.queryIntentServices(intent, 0).size)
    }

    @Test
    fun noWearCapabilityIsAdvertised() {
        val context: Context = ApplicationProvider.getApplicationContext()

        // Looked up by name: the resource exists only in the remote flavor (W-004).
        @Suppress("DiscouragedApi")
        val id = context.resources.getIdentifier("android_wear_capabilities", "array", context.packageName)

        assertEquals(0, id)
    }
}
