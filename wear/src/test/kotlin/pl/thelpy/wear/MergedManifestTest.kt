package pl.thelpy.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * - no backup or device transfer.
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

        /** Grows with W-009/W-010 (sensors, foreground service, boot); never INTERNET or network state. */
        val ALLOWED_PERMISSIONS = emptySet<String>()
    }
}
