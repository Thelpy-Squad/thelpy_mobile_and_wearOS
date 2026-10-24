package pl.thelpy.app.watch

import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.EntryPoints
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.R
import pl.thelpy.core.model.WatchConnection
import pl.thelpy.core.model.WatchPaths
import pl.thelpy.core.sensors.SensorDataSource
import pl.thelpy.core.sensors.wear.WearSensorSource
import pl.thelpy.core.sensors.wear.WearSensorSourceEntryPoint
import javax.inject.Inject

/**
 * Real watch wiring (`src/realWatch`): watch data comes from the Data Layer listener (T-062, SPEC §10.1). Runs in the
 * remote flavor and in mockDebug built with `-Pthelpy.realWatch=true` (D-082).
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class WearWiringTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var sensorDataSource: SensorDataSource

    @Inject
    lateinit var wearSensorSource: WearSensorSource

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun inject() {
        hiltRule.inject()
    }

    @Test
    fun sensorDataSourceIsTheWearSource() {
        assertSame(wearSensorSource, sensorDataSource)
        // Not observed yet: no Data Layer client has been asked.
        assertEquals(WatchConnection.Disconnected, sensorDataSource.connection.value)
    }

    @Test
    fun listenerServiceReachesTheSameSourceThroughTheEntryPoint() {
        val fromEntryPoint = EntryPoints.get(context, WearSensorSourceEntryPoint::class.java).wearSensorSource()

        assertSame(wearSensorSource, fromEntryPoint)
    }

    @Test
    fun listenerServiceReceivesThelpyMessagesOnly() {
        val resolved = services("wear://node-1/thelpy/sensor-batch").single().serviceInfo
        assertEquals(LISTENER_SERVICE, resolved.name)
        assertTrue(resolved.exported)
        assertEquals(1, services("wear://node-1/thelpy/moment-mark").size)
        assertEquals(0, services("wear://node-1/other/path").size)
    }

    @Test
    fun phoneAdvertisesTheThelpyPhoneCapability() {
        val capabilities = context.resources.getStringArray(R.array.android_wear_capabilities)

        assertEquals(listOf(WatchPaths.CAP_PHONE), capabilities.toList())
    }

    private fun services(uri: String): List<ResolveInfo> =
        context.packageManager.queryIntentServices(
            Intent(MESSAGE_RECEIVED).setData(Uri.parse(uri)).setPackage(context.packageName),
            0,
        )

    private companion object {
        const val MESSAGE_RECEIVED = "com.google.android.gms.wearable.MESSAGE_RECEIVED"

        // By name: :app has no Play Services classes on its compile classpath (only :core:sensors depends on them).
        const val LISTENER_SERVICE = "pl.thelpy.core.sensors.wear.WearSensorListenerService"
    }
}
