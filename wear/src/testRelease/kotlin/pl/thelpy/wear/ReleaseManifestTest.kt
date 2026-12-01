package pl.thelpy.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import pl.thelpy.wear.MergedManifestXml.COMPONENT_TAGS
import pl.thelpy.wear.MergedManifestXml.android
import pl.thelpy.wear.MergedManifestXml.children

/**
 * W-012 acceptance: the merged manifest of the release build (`:wear:testSimReleaseUnitTest`, also samsungRelease
 * where the SDK exists), library components included.
 *
 * - no INTERNET permission;
 * - exported: exactly the launcher MainActivity, AckListenerService and the "Oznacz moment" tile service, nothing
 *   from a library (profileinstaller's receiver is removed in `src/main/AndroidManifest.xml`);
 * - no debug components: nothing from `src/debug` (`pl.thelpy.wear.debug`), no Compose tooling `PreviewActivity`,
 *   no `ComponentActivity` of ui-test-manifest; not debuggable.
 */
class ReleaseManifestTest {
    private val manifest: Element by lazy { MergedManifestXml.load() }

    private val application: Element get() = manifest.children("application").single()

    private val components: List<Element> get() = COMPONENT_TAGS.flatMap { application.children(it) }

    @Test
    fun isAReleaseBuild() {
        assertFalse(BuildConfig.DEBUG)
        assertNotEquals("true", application.android("debuggable"))
    }

    @Test
    fun noInternetPermission() {
        val requested = manifest.children("uses-permission").map { it.android("name") }
        assertFalse(requested.toString(), "android.permission.INTERNET" in requested)
    }

    /** The on-watch model needs the Android sensors with the screen off (AndroidSensorBackend, D-104). */
    @Test
    fun wakeLockIsRequestedForTheModel() {
        val requested = manifest.children("uses-permission").map { it.android("name") }
        assertTrue(requested.toString(), "android.permission.WAKE_LOCK" in requested)
    }

    @Test
    fun onlyTheLauncherTheAckListenerAndTheTileAreExported() {
        val exported = components.filter { it.isExported() }.map { it.android("name") }

        assertEquals(listOf(MAIN_ACTIVITY, ACK_LISTENER, MARK_MOMENT_TILE).sorted(), exported.sorted())
    }

    @Test
    fun theExportedActivityIsTheLauncher() {
        val main = application.children("activity").single { it.android("name") == MAIN_ACTIVITY }
        val filter = main.children("intent-filter").single()
        assertEquals(listOf("android.intent.action.MAIN"), filter.children("action").map { it.android("name") })
        assertEquals(
            listOf("android.intent.category.LAUNCHER"),
            filter.children("category").map { it.android("name") },
        )
    }

    @Test
    fun noDebugComponents() {
        val debugOnly =
            components.map { it.android("name") }.filter { name ->
                DEBUG_COMPONENT_PREFIXES.any(name::startsWith) || name in DEBUG_COMPONENTS
            }

        assertEquals(emptyList<String>(), debugOnly)
    }

    /** Exported explicitly, or implicitly (no attribute but an intent filter, pre-API 31 rule). */
    private fun Element.isExported(): Boolean =
        when (android("exported")) {
            "true" -> true
            "false" -> false
            else -> children("intent-filter").isNotEmpty()
        }

    private companion object {
        const val MAIN_ACTIVITY = "pl.thelpy.wear.MainActivity"
        const val ACK_LISTENER = "pl.thelpy.wear.link.AckListenerService"
        const val MARK_MOMENT_TILE = "pl.thelpy.wear.moment.MarkMomentTileService"

        val DEBUG_COMPONENT_PREFIXES = listOf("pl.thelpy.wear.debug.", "androidx.compose.ui.tooling.", "leakcanary.")
        val DEBUG_COMPONENTS = setOf("androidx.activity.ComponentActivity")
    }
}
