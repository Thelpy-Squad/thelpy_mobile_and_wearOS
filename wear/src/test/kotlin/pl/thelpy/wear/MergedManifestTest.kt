package pl.thelpy.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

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
 *   MarkMomentActivity stays unexported (library components in release are W-012's test).
 */
class MergedManifestTest {
    private val manifest: Element by lazy {
        val path = System.getProperty(MANIFEST_PROPERTY)
        require(!path.isNullOrBlank()) { "$MANIFEST_PROPERTY is not set (see WearApplicationConventionPlugin)" }
        DocumentBuilderFactory
            .newInstance()
            .apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(File(path))
            .documentElement
    }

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
        assertEquals(emptySet<String>(), requested - allowed)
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

        assertEquals(setOf("pl.thelpy.wear.MainActivity", ACK_LISTENER, MARK_MOMENT_TILE), exported.toSet())
    }

    private fun Element.android(attribute: String): String = getAttributeNS(ANDROID_NS, attribute)

    private fun Element.children(tag: String): List<Element> =
        (0 until childNodes.length)
            .map { childNodes.item(it) }
            .filterIsInstance<Element>()
            .filter { it.tagName == tag }

    private companion object {
        const val MANIFEST_PROPERTY = "thelpy.mergedManifest"
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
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

        /**
         * Grows with W-009/W-010 (sensors, foreground service, boot); never INTERNET or network state. VIBRATE: the
         * "Oznacz moment" haptic (W-008).
         */
        val ALLOWED_PERMISSIONS = setOf("android.permission.VIBRATE")
    }
}
