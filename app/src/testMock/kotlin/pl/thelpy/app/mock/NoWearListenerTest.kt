package pl.thelpy.app.mock

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The mock flavor (`pl.thelpy.app.mock`) can never pair with the watch app (SPEC §10.1), so it declares no Data Layer
 * listener (T-062): no exported component beyond `MainActivity` (SPEC §12).
 */
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class NoWearListenerTest {
    @Test
    fun noServiceReceivesWatchMessages() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val intent =
            Intent("com.google.android.gms.wearable.MESSAGE_RECEIVED")
                .setData(Uri.parse("wear://node-1/thelpy/sensor-batch"))
                .setPackage(context.packageName)

        assertEquals(0, context.packageManager.queryIntentServices(intent, 0).size)
    }
}
