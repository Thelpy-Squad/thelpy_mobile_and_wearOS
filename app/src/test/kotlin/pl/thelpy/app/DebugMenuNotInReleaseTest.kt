package pl.thelpy.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * T-028: the debug menu exists only in the `debug` source set, so release builds contain no debug menu class, no
 * clock override and no launcher entry. Checks every source set that goes into a release variant (code and
 * manifests); comments may mention the classes. Runs on the debug variants and, through `:app:checkReleaseBuild`
 * (T-083), on `remoteReleaseCheck`, whose `releaseCheck` source sets are rooted at `src/release` / `src/remoteRelease`.
 * `ReleaseHasNoDebugMenuTest` (`src/testRelease`) checks the compiled release variant itself.
 */
class DebugMenuNotInReleaseTest {
    private val src: File = listOf(File("src"), File("app/src")).first { File(it, "main").isDirectory }

    @Test
    fun debugMenuClassesAreDeclaredInTheDebugSourceSet() {
        DEBUG_ONLY.forEach { name ->
            val declaration = Regex("""\b(class|object|interface|fun) $name\b""")
            val declared =
                File(src, "debug")
                    .walk()
                    .filter { it.isFile && it.extension == "kt" }
                    .any { file -> file.readLines().any { declaration.containsMatchIn(it) } }
            assertTrue("$name is not declared in src/debug", declared)
        }
    }

    @Test
    fun releaseSourceSetsNeverReferenceTheDebugMenu() {
        val offenders =
            RELEASE_SOURCE_SETS
                .map { File(src, it) }
                .filter { it.isDirectory }
                .flatMap { dir -> dir.walk().filter { it.isFile && it.extension in CHECKED_EXTENSIONS }.toList() }
                .flatMap { file ->
                    file
                        .readLines()
                        .filterNot { it.isComment() }
                        .filter { line -> DEBUG_ONLY.any { Regex("""\b$it\b""").containsMatchIn(line) } }
                        .map { "${file.relativeTo(src)}: ${it.trim()}" }
                }

        assertEquals(emptyList<String>(), offenders)
    }

    private fun String.isComment(): Boolean {
        val line = trim()
        return line.startsWith("//") || line.startsWith("*") || line.startsWith("/*") || line.startsWith("<!--")
    }

    private companion object {
        /** Source sets compiled into `mockRelease` / `remoteRelease`. */
        val RELEASE_SOURCE_SETS = listOf("main", "release", "mock", "remote", "mockRelease", "remoteRelease")
        val CHECKED_EXTENSIONS = setOf("kt", "java", "xml")
        val DEBUG_ONLY =
            listOf(
                "DebugMenuActivity",
                "DebugNavHost",
                "DebugMenuScreen",
                "DebugMenuViewModel",
                "DebugClock",
                "DebugClockModule",
                "DebugSampleData",
                "DebugVerdictIngest",
                "ModelPromptEvaluator",
                "ModelFilters",
                "VerdictCodec",
                "DebugModelModule",
                "DataStoreModelSettingsStore",
                "PersonalOffset",
                "PersonalOffsetSource",
                "DayChartViewModel",
                "DayChartScreen",
                "DayChartRoute",
                "DayChartData",
            )
    }
}
