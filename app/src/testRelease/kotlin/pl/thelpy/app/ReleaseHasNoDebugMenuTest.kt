package pl.thelpy.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

/**
 * T-028 / SPEC §12: the debug menu (clock override, sample data, component catalog, CSV export) is compiled only into
 * debug builds. `DebugMenuNotInReleaseTest` (all variants) checks the source sets; this test checks the compiled release
 * variant itself, in the gate as `:app:testRemoteReleaseCheckUnitTest` through `checkReleaseBuild` (T-083): no debug
 * menu class on the variant's classpath, and every compiled class in `pl.thelpy.app.debug` (e.g. the `DebugControls`
 * interface `main` talks to) is declared in a release source set, so nothing from `src/debug` reaches release.
 */
class ReleaseHasNoDebugMenuTest {
    @Test
    fun debugMenuClassesAreNotCompiledIntoRelease() {
        DEBUG_MENU_CLASSES.forEach { name ->
            assertThrows(name, ClassNotFoundException::class.java) {
                Class.forName(name, false, javaClass.classLoader)
            }
        }
    }

    @Test
    fun everyDebugPackageClassComesFromAReleaseSourceSet() {
        val codeSource = requireNotNull(MainActivity::class.java.protectionDomain?.codeSource) { "no app classes" }
        val location = File(codeSource.location.toURI())
        val allowed = releaseDeclarations()

        val offenders =
            classNames(location)
                .filter { it.startsWith(DEBUG_PACKAGE_PATH) }
                .filterNot { it.removeSuffix(".class").substringBefore('$') in allowed }

        assertEquals(emptyList<String>(), offenders)
    }

    /** `package/path/Name` of every type and `FileKt` facade declared in the source sets of `remoteRelease(Check)`. */
    private fun releaseDeclarations(): Set<String> {
        val src = listOf(File("src"), File("app/src")).first { File(it, "main").isDirectory }
        return RELEASE_SOURCE_SETS
            .map { File(src, it) }
            .filter { it.isDirectory }
            .flatMap { dir -> dir.walk().filter { it.isFile && it.extension == "kt" }.toList() }
            .flatMap { file ->
                val lines = file.readLines()
                val pkg =
                    lines
                        .firstNotNullOfOrNull { PACKAGE.matchEntire(it.trim())?.groupValues?.get(1) }
                        .orEmpty()
                        .replace('.', '/')
                val types = lines.mapNotNull { DECLARATION.find(it)?.groupValues?.get(1) }
                (types + "${file.nameWithoutExtension}Kt").map { "$pkg/$it" }
            }.toSet()
    }

    private fun classNames(location: File): List<String> =
        if (location.isDirectory) {
            location
                .walk()
                .filter { it.isFile && it.extension == "class" }
                .map { it.relativeTo(location).invariantSeparatorsPath }
                .toList()
        } else {
            ZipFile(location).use { zip ->
                zip
                    .entries()
                    .asSequence()
                    .map { it.name }
                    .filter { it.endsWith(".class") }
                    .toList()
            }
        }

    private companion object {
        const val DEBUG_PACKAGE_PATH = "pl/thelpy/app/debug/"

        /** Source sets compiled into `remoteRelease`; `remoteReleaseCheck` uses the same roots (T-083). */
        val RELEASE_SOURCE_SETS = listOf("main", "release", "remote", "remoteRelease")
        val PACKAGE = Regex("""package ([\w.]+)""")
        val DECLARATION = Regex("""^(?:[a-z]+ )*(?:class|interface|object) (\w+)""")
        val DEBUG_MENU_CLASSES =
            listOf(
                "pl.thelpy.app.debug.DebugMenuActivity",
                "pl.thelpy.app.debug.DebugMenuScreenKt",
                "pl.thelpy.app.debug.DebugNavHostKt",
                "pl.thelpy.app.debug.DebugMenuViewModel",
                "pl.thelpy.app.debug.DebugClock",
                "pl.thelpy.app.debug.DebugClockModule",
                "pl.thelpy.app.debug.DebugSampleData",
                "pl.thelpy.app.debug.model.DebugVerdictIngest",
                "pl.thelpy.app.debug.model.ModelPromptEvaluator",
                "pl.thelpy.app.debug.model.ModelFilters",
                "pl.thelpy.app.debug.model.VerdictCodec",
                "pl.thelpy.app.debug.model.DebugModelModule",
                "pl.thelpy.app.debug.model.DataStoreModelSettingsStore",
            )
    }
}
