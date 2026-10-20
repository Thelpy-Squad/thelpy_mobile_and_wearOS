package pl.thelpy.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * T-065 / CLAUDE.md privacy rule, checked in every variant of the gate: the debug CSV export (share sheet, its
 * content provider) lives only in `:app`'s `debug` source set, so it cannot reach a release build. No production
 * source set of any module may share files or open the share sheet. `ReleaseHasNoDebugExportTest`
 * (`src/testRelease`) checks the built release variant itself.
 */
class DebugExportReleaseGuardTest {
    /** Gradle runs unit tests in the module directory (`app/`). */
    private val appDir = File("").absoluteFile
    private val rootDir = requireNotNull(appDir.parentFile)

    @Test
    fun exportCodeIsOnlyInTheDebugSourceSet() {
        val offenders =
            sourceFiles(File(appDir, "src"))
                .filterNot { it.isUnder(File(appDir, "src/debug")) || it.isTestSource() }
                .filter { file -> file.readText().let { text -> EXPORT_MARKERS.any(text::contains) } }

        assertTrue("Export code outside src/debug: $offenders", offenders.isEmpty())
    }

    @Test
    fun noProductionSourceSetSharesFiles() {
        val productionDirs =
            rootDir
                .walkTopDown()
                .onEnter { it.name !in SKIPPED_DIRS }
                .filter { it.isDirectory && it.name in PRODUCTION_SOURCE_SETS && it.parentFile?.name == "src" }
                .filterNot { it.isUnder(File(appDir, "src/debug")) }
                .toList()
        assertTrue("no production source sets found under $rootDir", productionDirs.size > MIN_MODULES)

        val offenders =
            productionDirs
                .flatMap(::sourceFiles)
                .filter { file -> file.readText().let { text -> SHARE_MARKERS.any(text::contains) } }

        assertTrue("Share-sheet / FileProvider code in production sources: $offenders", offenders.isEmpty())
    }

    @Test
    fun debugManifestDeclaresTheExport() {
        // Positive control: if the export moves, the guards above must move with it.
        val manifest = File(appDir, "src/debug/AndroidManifest.xml").readText()
        assertTrue(manifest.contains(".debug.export.SensorCsvExportActivity"))
        assertTrue(manifest.contains(".debug.export.DebugExportFileProvider"))
    }

    private fun sourceFiles(dir: File): List<File> =
        dir
            .walkTopDown()
            .onEnter { it.name !in SKIPPED_DIRS }
            .filter { it.isFile && it.extension in SOURCE_EXTENSIONS }
            .toList()

    private fun File.isUnder(dir: File): Boolean = absoluteFile.startsWith(dir.absoluteFile)

    private fun File.isTestSource(): Boolean =
        absoluteFile
            .relativeTo(File(appDir, "src"))
            .invariantSeparatorsPath
            .substringBefore('/')
            .startsWith("test")

    private companion object {
        val SOURCE_EXTENSIONS = setOf("kt", "java", "xml")
        val SKIPPED_DIRS =
            setOf("build", ".gradle", ".git", ".idea", ".claude", ".agent", "screenshots", "node_modules")
        val PRODUCTION_SOURCE_SETS = setOf("main", "release", "mock", "remote", "mockRelease", "remoteRelease")
        const val MIN_MODULES = 10

        val EXPORT_MARKERS =
            listOf("SensorCsvExport", "SensorWindowCsv", "DebugExportFileProvider", "debug_export", ".debugexport")
        val SHARE_MARKERS =
            listOf("FileProvider", "ACTION_SEND", "createChooser", "EXTRA_STREAM", "ShareCompat", "debugexport")
    }
}
