package pl.thelpy.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import pl.thelpy.core.model.WatchPaths
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * T-072 / SPEC §12: the merged manifest of the variant under test (`app/build.gradle.kts` passes its path as
 * `thelpy.mergedManifest`). Plain JUnit, no Robolectric, so it also runs for release: in the gate through
 * `:app:checkReleaseBuild` (check-only `remoteReleaseCheck` variant, T-083), or for the shippable variant with
 * `./gradlew :app:testRemoteReleaseUnitTest --tests '*MergedManifestTest*' -Pthelpy.baseUrl=https://example.invalid/`.
 *
 * - exported components: only `MainActivity` (launcher + deep links), the Wear listener service in `remote`, library
 *   components protected by `BIND_JOB_SERVICE` or `DUMP`, and in debug builds the debug launchers and tooling;
 * - permissions: an allowlist, so a new capability (camera, location, accounts, …) needs a deliberate change here;
 * - no backup or device transfer (every domain excluded), no cleartext traffic.
 */
class MergedManifestTest {
    private val manifest: Element by lazy {
        val path = System.getProperty(MANIFEST_PROPERTY)
        require(!path.isNullOrBlank()) { "$MANIFEST_PROPERTY is not set (see app/build.gradle.kts)" }
        parse(File(path))
    }

    private fun parse(file: File): Element =
        DocumentBuilderFactory
            .newInstance()
            .apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(file)
            .documentElement

    private val applicationId: String get() = manifest.getAttribute("package")

    private val application: Element get() = manifest.children("application").single()

    @Test
    fun manifestIsTheVariantUnderTest() {
        assertEquals(BuildConfig.APPLICATION_ID, applicationId)
        val debuggable = application.android("debuggable") == "true"
        assertEquals(BuildConfig.DEBUG, debuggable)
    }

    @Test
    fun onlyAllowedComponentsAreExported() {
        val exported =
            COMPONENT_TAGS
                .flatMap { tag -> application.children(tag) }
                .filter { it.isExported() }
        val unexpected =
            exported
                .filterNot { component ->
                    val name = component.android("name")
                    name in allowedExported() || component.android("permission") in SYSTEM_ONLY_PERMISSIONS
                }.map { "<${it.tagName}> ${it.android("name")}" }

        assertEquals(emptyList<String>(), unexpected)
        assertTrue(exported.any { it.android("name") == MAIN_ACTIVITY })
    }

    @Test
    fun surveyDeepLinkOpensOnlyInDebugBuilds() {
        // Arousal field test: `thelpy://survey/{id}` is declared by the debug manifest only (flag-off parity).
        val hosts =
            application
                .children("activity")
                .single { it.android("name") == MAIN_ACTIVITY }
                .children("intent-filter")
                .flatMap { it.children("data") }
                .map { it.getAttributeNS(ANDROID_NS, "host") }
        assertEquals(BuildConfig.DEBUG, "survey" in hosts)
    }

    @Test
    fun ourOwnReceiversAreNotExported() {
        val ours =
            application
                .children("receiver")
                .filter { it.android("name").startsWith("pl.thelpy.") }
        assertTrue("no receivers of ours found", ours.isNotEmpty())
        assertTrue(ours.none { it.isExported() })
    }

    @Test
    fun wearListenerAcceptsOnlyThelpyMessages() {
        val service = application.children("service").singleOrNull { it.android("name") == WEAR_LISTENER }
        if (!hasRealWatch()) {
            // The mock flavor never receives watch data (SPEC §10.1), unless built with -Pthelpy.realWatch (D-082).
            assertEquals(null, service)
            return
        }
        val filter = checkNotNull(service).children("intent-filter").single()
        assertEquals(
            listOf(
                "com.google.android.gms.wearable.MESSAGE_RECEIVED",
                "com.google.android.gms.wearable.CHANNEL_EVENT",
            ),
            filter.children("action").map { it.android("name") },
        )
        val data = filter.children("data").single()
        assertEquals("wear", data.android("scheme"))
        assertEquals(WatchPaths.PREFIX, data.android("pathPrefix"))
    }

    @Test
    fun onlyAllowedPermissionsAreRequested() {
        val requested = manifest.children("uses-permission").map { it.android("name") }.toSet()
        val allowed = ALLOWED_PERMISSIONS + "$applicationId.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"

        assertEquals(emptySet<String>(), requested - allowed)
        assertTrue("android.permission.INTERNET" in requested)
    }

    @Test
    fun noBackupNoDeviceTransferNoCleartext() {
        assertEquals("false", application.android("allowBackup"))
        assertEquals("false", application.android("usesCleartextTraffic"))
        assertEquals("@xml/data_extraction_rules", application.android("dataExtractionRules"))
        assertEquals("@xml/backup_rules", application.android("fullBackupContent"))
        assertEquals("@xml/network_security_config", application.android("networkSecurityConfig"))
    }

    @Test
    fun backupRulesExcludeEveryDomain() {
        // Gradle runs unit tests in the module directory (`app/`).
        val xml = File("src/main/res/xml")
        val extraction = parse(File(xml, "data_extraction_rules.xml"))
        listOf("cloud-backup", "device-transfer").forEach { section ->
            val excluded =
                extraction
                    .children(section)
                    .single()
                    .children("exclude")
                    .map { it.getAttribute("domain") }
            assertEquals(section, BACKUP_DOMAINS, excluded.toSet())
        }
        val fullBackup = parse(File(xml, "backup_rules.xml"))
        assertEquals(BACKUP_DOMAINS, fullBackup.children("exclude").map { it.getAttribute("domain") }.toSet())
        assertTrue(fullBackup.children("include").isEmpty() && extraction.getElementsByTagName("include").length == 0)
    }

    private fun hasRealWatch(): Boolean = BuildConfig.FLAVOR == "remote" || BuildConfig.REAL_WATCH

    private fun allowedExported(): Set<String> =
        buildSet {
            add(MAIN_ACTIVITY)
            if (hasRealWatch()) add(WEAR_LISTENER)
            if (BuildConfig.DEBUG) addAll(DEBUG_ONLY_EXPORTED)
        }

    /** `android:exported`, or (unset) the pre-API-31 default: exported when it has an intent filter. */
    private fun Element.isExported(): Boolean =
        when (android("exported")) {
            "true" -> true
            "false" -> false
            else -> children("intent-filter").isNotEmpty()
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
        const val MAIN_ACTIVITY = "pl.thelpy.app.MainActivity"
        const val WEAR_LISTENER = "pl.thelpy.core.sensors.wear.WearSensorListenerService"

        /** Every backup domain, device-protected storage included. */
        val BACKUP_DOMAINS =
            setOf(
                "root",
                "file",
                "database",
                "sharedpref",
                "external",
                "device_root",
                "device_file",
                "device_database",
                "device_sharedpref",
            )

        val COMPONENT_TAGS = listOf("activity", "activity-alias", "service", "receiver", "provider")

        /** Only the system can bind or send to components protected by these (WorkManager, ProfileInstaller). */
        val SYSTEM_ONLY_PERMISSIONS =
            setOf("android.permission.BIND_JOB_SERVICE", "android.permission.DUMP")

        /** Debug builds only: debug menu (T-017), CSV export (T-065), Compose preview and UI-test host activities. */
        val DEBUG_ONLY_EXPORTED =
            setOf(
                "pl.thelpy.app.debug.DebugMenuActivity",
                "pl.thelpy.app.debug.export.SensorCsvExportActivity",
                "androidx.compose.ui.tooling.PreviewActivity",
                "androidx.activity.ComponentActivity",
            )

        val ALLOWED_PERMISSIONS =
            setOf(
                // Backend calls (only the CLAUDE.md allowlist, see OutboundDataAllowlistTest in :core:data).
                "android.permission.INTERNET",
                "android.permission.ACCESS_NETWORK_STATE",
                // Notifications and reminders (T-042).
                "android.permission.POST_NOTIFICATIONS",
                "android.permission.RECEIVE_BOOT_COMPLETED",
                // WorkManager.
                "android.permission.WAKE_LOCK",
                "android.permission.FOREGROUND_SERVICE",
                // App lock (T-071, androidx.biometric).
                "android.permission.USE_BIOMETRIC",
                "android.permission.USE_FINGERPRINT",
                // QR code on P04 (T-080): CameraX preview + analysis only, frames never stored or sent.
                "android.permission.CAMERA",
            )
    }
}
