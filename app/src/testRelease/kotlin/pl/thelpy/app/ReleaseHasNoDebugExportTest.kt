package pl.thelpy.app

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * T-065 / CLAUDE.md privacy rule: the debug CSV export is the single allowed way for private data to leave the phone
 * and must not exist in release. Runs against the release variant (`:app:testMockReleaseUnitTest`,
 * `:app:testRemoteReleaseUnitTest`, and in the gate `:app:testRemoteReleaseCheckUnitTest` through `checkReleaseBuild`,
 * T-083): no export classes, no export activity or content provider, one launcher entry.
 * `DebugExportReleaseGuardTest` (all variants, in the gate) checks the same through the source sets.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class ReleaseHasNoDebugExportTest {
    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun exportClassesAreNotCompiledIntoRelease() {
        EXPORT_CLASSES.forEach { name ->
            assertThrows(name, ClassNotFoundException::class.java) { Class.forName(name) }
        }
    }

    @Test
    fun manifestHasNoExportActivityOrFileProvider() {
        @Suppress("DEPRECATION") // getPackageInfo(String, Int) is the variant available on every API level.
        val info =
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.GET_ACTIVITIES or PackageManager.GET_PROVIDERS,
            )

        val activities = info.activities.orEmpty().map { it.name }
        assertFalse(activities.toString(), activities.any { it.contains(".debug.") })
        val providers = info.providers.orEmpty()
        assertFalse(
            providers.joinToString { it.name },
            providers.any {
                it.name == FILE_PROVIDER || it.name.contains(".debug.") ||
                    it.authority.orEmpty().endsWith(".debugexport")
            },
        )
    }

    @Test
    fun onlyTheAppItselfIsInTheLauncher() {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)

        val entries = context.packageManager.queryIntentActivities(launcher, 0).map { it.activityInfo.name }

        assertEquals(listOf(MainActivity::class.java.name), entries)
    }

    private companion object {
        const val FILE_PROVIDER = "androidx.core.content.FileProvider"
        val EXPORT_CLASSES =
            listOf(
                "pl.thelpy.app.debug.export.SensorCsvExportActivity",
                "pl.thelpy.app.debug.export.SensorCsvExporter",
                "pl.thelpy.app.debug.export.SensorWindowCsv",
                "pl.thelpy.app.debug.export.SensorCsvExportViewModel",
                "pl.thelpy.app.debug.export.DebugExportFileProvider",
            )
    }
}
