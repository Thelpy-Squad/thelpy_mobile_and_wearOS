package pl.thelpy.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import pl.thelpy.wear.MergedManifestXml.android
import pl.thelpy.wear.MergedManifestXml.children

/**
 * W-001 / watch privacy (CLAUDE.md): the merged manifest of the variant under test (the `thelpy.wear.application`
 * convention passes its path as `thelpy.mergedManifest`). Plain JUnit, no Robolectric.
 *
 * - no INTERNET permission: the watch talks only to the paired phone over the Wear Data Layer;
 * - permissions: an allowlist, so every new capability is a deliberate change here;
 * - a watch app (`android.hardware.type.watch`) that is not standalone, with the phone's applicationId;
 * - no backup or device transfer;
 * - the only exported app components: the launcher activity, AckListenerService (W-007), which receives exactly
 *   the phone's ack path, and the "Oznacz moment" tile (W-008), bindable only by the system tile host; the tile's
 *   MarkMomentActivity stays unexported (all components, library ones included, in release: ReleaseManifestTest);
 * - the sensing service is a not-exported foreground service of type health; the boot receiver is not exported and
 *   hears only boot and app update (W-009).
 */
class MergedManifestTest {
    private val manifest: Element by lazy { MergedManifestXml.load() }

    private val application: Element get() = manifest.children("application").single()

    @Test
    fun manifestIsTheVariantUnderTest() {
        assertEquals(BuildConfig.APPLICATION_ID, manifest.getAttribute("package"))
        assertEquals(PHONE_APPLICATION_ID, BuildConfig.APPLICATION_ID)
        assertEquals(BuildConfig.DEBUG, application.android("debuggable") == "true")
    }

    @Test
    fun noInternetPermission() {
        val requested = manifest.children("uses-permission").map { it.android("name") }
        assertFalse(requested.toString(), INTERNET in requested)
    }

    @Test
    fun onlyAllowedPermissionsAreRequested() {
        val requested = manifest.children("uses-permission").map { it.android("name") }.toSet()
        val allowed = ALLOWED_PERMISSIONS + "${BuildConfig.APPLICATION_ID}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        // Arousal test (feat/arousal-test): the wake lock of the Android sensors, debug builds only.
        val debugOnly = if (BuildConfig.DEBUG) setOf(WAKE_LOCK) else emptySet()
        assertEquals(emptySet<String>(), requested - allowed - debugOnly)
    }

    @Test
    fun isACompanionWatchApp() {
        val features = manifest.children("uses-feature").map { it.android("name") }
        assertEquals(listOf(WATCH_FEATURE), features.filter { it == WATCH_FEATURE })
        val standalone = application.children("meta-data").single { it.android("name") == STANDALONE }
        assertEquals("false", standalone.android("value"))
    }

    @Test
    fun noBackupNoDeviceTransfer() {
        assertEquals("false", application.android("allowBackup"))
        assertEquals("@xml/data_extraction_rules", application.android("dataExtractionRules"))
        assertEquals("@xml/backup_rules", application.android("fullBackupContent"))
    }

    @Test
    fun ackListenerReceivesOnlyTheAckPath() {
        val service = application.children("service").single { it.android("name") == ACK_LISTENER }
        assertEquals("true", service.android("exported"))
        val filter = service.children("intent-filter").single()
        assertEquals(listOf(MESSAGE_RECEIVED), filter.children("action").map { it.android("name") })
        val data = filter.children("data").single()
        assertEquals("wear", data.android("scheme"))
        assertEquals("*", data.android("host"))
        assertEquals("/thelpy/ack", data.android("pathPrefix"))
    }

    @Test
    fun sensingServiceIsAPrivateHealthForegroundService() {
        val service = application.children("service").single { it.android("name") == SENSING_SERVICE }
        assertEquals("false", service.android("exported"))
        assertEquals("health", service.android("foregroundServiceType"))
        val requested = manifest.children("uses-permission").map { it.android("name") }
        assertTrue(requested.containsAll(listOf(FOREGROUND_SERVICE, FOREGROUND_SERVICE_HEALTH)))
    }

    @Test
    fun bootReceiverIsPrivateAndHearsOnlyBootAndUpdate() {
        val receiver = application.children("receiver").single { it.android("name") == BOOT_RECEIVER }
        assertEquals("false", receiver.android("exported"))
        val actions = receiver.children("intent-filter").flatMap { it.children("action") }.map { it.android("name") }
        assertEquals(
            setOf("android.intent.action.BOOT_COMPLETED", "android.intent.action.MY_PACKAGE_REPLACED"),
            actions.toSet(),
        )
        assertTrue(manifest.children("uses-permission").any { it.android("name") == RECEIVE_BOOT_COMPLETED })
    }

    @Test
    fun theMarkMomentTileIsBindableOnlyByTheTileHost() {
        val tile = application.children("service").single { it.android("name") == MARK_MOMENT_TILE }
        assertEquals("true", tile.android("exported"))
        assertEquals(BIND_TILE_PROVIDER_PERMISSION, tile.android("permission"))
        val filter = tile.children("intent-filter").single()
        assertEquals(listOf(BIND_TILE_PROVIDER_ACTION), filter.children("action").map { it.android("name") })
        val preview = tile.children("meta-data").single { it.android("name") == TILE_PREVIEW }
        assertTrue(preview.android("resource").isNotBlank())
        assertTrue(tile.android("label").isNotBlank())
        assertTrue(tile.android("description").isNotBlank())
    }

    @Test
    fun theMarkMomentActivityIsNotExported() {
        val activity = application.children("activity").single { it.android("name") == MARK_MOMENT_ACTIVITY }
        assertEquals("false", activity.android("exported"))
        assertEquals(emptyList<Element>(), activity.children("intent-filter"))
    }

    @Test
    fun onlyTheLauncherTheAckListenerAndTheTileAreExportedAppComponents() {
        val exported =
            listOf("activity", "service", "receiver", "provider")
                .flatMap { application.children(it) }
                .filter { it.android("exported") == "true" }
                .map { it.android("name") }
                .filter { it.startsWith("pl.thelpy.") }

        // The samsung debug probe (arousal test, samsungDebug source set) is exported on purpose: `am start` re-runs it.
        // Only that variant declares it; in every other variant it must be absent.
        val expected = setOf("pl.thelpy.wear.MainActivity", ACK_LISTENER, MARK_MOMENT_TILE) + debugProbe()
        assertEquals(expected, exported.toSet())
    }

    private fun debugProbe(): Set<String> =
        if (BuildConfig.DEBUG && BuildConfig.FLAVOR == "samsung") setOf(SENSOR_PROBE_ACTIVITY) else emptySet()

    private companion object {
        const val PHONE_APPLICATION_ID = "pl.thelpy.app"
        const val INTERNET = "android.permission.INTERNET"
        const val WATCH_FEATURE = "android.hardware.type.watch"
        const val STANDALONE = "com.google.android.wearable.standalone"
        const val ACK_LISTENER = "pl.thelpy.wear.link.AckListenerService"
        const val MESSAGE_RECEIVED = "com.google.android.gms.wearable.MESSAGE_RECEIVED"
        const val MARK_MOMENT_TILE = "pl.thelpy.wear.moment.MarkMomentTileService"
        const val MARK_MOMENT_ACTIVITY = "pl.thelpy.wear.moment.MarkMomentActivity"
        const val BIND_TILE_PROVIDER_PERMISSION = "com.google.android.wearable.permission.BIND_TILE_PROVIDER"
        const val BIND_TILE_PROVIDER_ACTION = "androidx.wear.tiles.action.BIND_TILE_PROVIDER"
        const val TILE_PREVIEW = "androidx.wear.tiles.PREVIEW"
        const val SENSING_SERVICE = "pl.thelpy.wear.service.SensingService"
        const val BOOT_RECEIVER = "pl.thelpy.wear.service.BootReceiver"
        const val FOREGROUND_SERVICE = "android.permission.FOREGROUND_SERVICE"
        const val FOREGROUND_SERVICE_HEALTH = "android.permission.FOREGROUND_SERVICE_HEALTH"
        const val RECEIVE_BOOT_COMPLETED = "android.permission.RECEIVE_BOOT_COMPLETED"
        const val WAKE_LOCK = "android.permission.WAKE_LOCK"
        const val SENSOR_PROBE_ACTIVITY = "pl.thelpy.wear.probe.SensorProbeActivity"

        /**
         * Collection (W-009: foreground service, boot, haptics; ACTIVITY_RECOGNITION lets a health-type service start)
         * and the samsung flavor's sensors (W-010). Never INTERNET or network state.
         */
        val ALLOWED_PERMISSIONS =
            setOf(
                FOREGROUND_SERVICE,
                FOREGROUND_SERVICE_HEALTH,
                RECEIVE_BOOT_COMPLETED,
                "android.permission.VIBRATE",
                "android.permission.ACTIVITY_RECOGNITION",
                // the ongoing collection notification, asked on API 33+ (W-011)
                "android.permission.POST_NOTIFICATIONS",
                // samsung flavor only (src/samsung/AndroidManifest.xml)
                "android.permission.health.READ_HEART_RATE",
                "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND",
                "android.permission.BODY_SENSORS",
                "com.samsung.android.hardware.sensormanager.permission.READ_ADDITIONAL_HEALTH_DATA",
            )
    }
}
