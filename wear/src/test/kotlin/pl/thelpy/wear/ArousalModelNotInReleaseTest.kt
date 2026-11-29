package pl.thelpy.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Arousal field test (D-099) release guard, source side: the on-watch model (engine, runner, verdict outbox, codec,
 * model file) lives only in `src/debug`. No source set that can reach a release APK declares, references or
 * contributes to the model's hooks, and none carries the model asset. Comments are not scanned. Runs on the debug
 * and the release unit tests (`releaseTests` in `wear/build.gradle.kts`); `ReleaseArousalTest` checks the compiled
 * release variant itself, and `check<Variant>R8Output` rejects any `src/debug` class in the minified APK.
 */
class ArousalModelNotInReleaseTest {
    private val sourceRoot: File by lazy {
        val path = System.getProperty(SOURCE_ROOT_PROPERTY)
        require(!path.isNullOrBlank()) { "$SOURCE_ROOT_PROPERTY is not set (see wear/build.gradle.kts)" }
        File(path)
    }

    @Test
    fun theModelClassesAreDeclaredInTheDebugSourceSet() {
        val debugSources = sourcesOf(listOf("debug")).map { it.readText() }
        val missing =
            DEBUG_ONLY.filterNot { name ->
                val declaration = Regex("""\b(class|object|interface|fun interface) $name\b""")
                debugSources.any { declaration.containsMatchIn(it) }
            }

        assertEquals(emptyList<String>(), missing)
    }

    @Test
    fun theDebugSourceSetUsesTheHeartRateMember() {
        val debugSources = sourcesOf(listOf("debug")).map { it.readText() }
        val used = DEBUG_ONLY_MEMBERS.filter { name -> debugSources.any { Regex("""\b$name\b""").containsMatchIn(it) } }

        assertEquals(DEBUG_ONLY_MEMBERS, used)
    }

    @Test
    fun releaseSourceSetsNeverReferenceTheModel() {
        val names = DEBUG_ONLY + DEBUG_ONLY_MEMBERS + listOf("pl.thelpy.wear.arousal", "arousal/app_field.json")
        val offenders =
            codeLines(sourcesOf(SHIPPABLE_SOURCE_SETS)).filter { (_, line) ->
                names.any { Regex("""(?<![\w.])${Regex.escape(it)}\b""").containsMatchIn(line) }
            }

        assertEquals(emptyList<String>(), offenders.map { it.first })
    }

    @Test
    fun releaseSourceSetsContributeNothingToTheModelHooks() {
        val offenders =
            sourcesOf(SHIPPABLE_SOURCE_SETS)
                .filter { file ->
                    val code = codeLines(listOf(file)).joinToString("\n") { it.second }
                    MULTIBINDING.containsMatchIn(code) && HOOKS.any { Regex("""\b$it\b""").containsMatchIn(code) }
                }.map { it.relativeTo(sourceRoot).invariantSeparatorsPath }

        assertEquals(emptyList<String>(), offenders)
    }

    @Test
    fun onlyTheDebugSourceSetCarriesTheModelFile() {
        assertTrue(File(sourceRoot, "debug/$MODEL_ASSET").isFile)
        val shipped =
            SHIPPABLE_SOURCE_SETS
                .map { File(sourceRoot, it) }
                .filter(File::isDirectory)
                .flatMap { dir -> dir.walkTopDown().filter { it.isFile && it.name == MODEL_FILE_NAME }.toList() }

        assertEquals(emptyList<File>(), shipped)
    }

    private fun sourcesOf(sets: List<String>): List<File> =
        sets
            .map { File(sourceRoot, it) }
            .filter(File::isDirectory)
            .flatMap { dir -> dir.walkTopDown().filter { it.isFile && it.extension in CHECKED_EXTENSIONS }.toList() }

    /** Non-comment lines of [files] as (location, code). */
    private fun codeLines(files: List<File>): List<Pair<String, String>> =
        files.flatMap { file ->
            file.readLines().withIndex().mapNotNull { (index, raw) ->
                val code = raw.substringBefore("//").trim()
                val comment = code.isEmpty() || code.startsWith("*") || code.startsWith("/*") || code.startsWith("<!--")
                if (comment) null else "${file.relativeTo(sourceRoot).invariantSeparatorsPath}:${index + 1}" to code
            }
        }

    private companion object {
        const val SOURCE_ROOT_PROPERTY = "thelpy.wearSourceRoot"
        const val MODEL_FILE_NAME = "app_field.json"
        const val MODEL_ASSET = "assets/arousal/$MODEL_FILE_NAME"

        /** Source sets that can reach a release APK (as in NoLoggingInReleaseSourcesTest). */
        val SHIPPABLE_SOURCE_SETS = listOf("main", "release", "sim", "samsung", "simRelease", "samsungRelease")
        val CHECKED_EXTENSIONS = setOf("kt", "java", "xml")

        /** Model members (not classes) that no shippable source set may name: the heart rate of a verdict. */
        val DEBUG_ONLY_MEMBERS = listOf("hrBpm")

        val DEBUG_ONLY =
            listOf(
                "ArousalRunner",
                "ReadingMapper",
                "VerdictOutbox",
                "VerdictAckRoute",
                "VerdictQueue",
                "ArousalVerdictCodec",
                "WireVerdict",
                "ArousalPaths",
                "AssetArousalModelSource",
                "ArousalModelModule",
                "ArousalModelBindings",
                "ArousalLog",
                "AndroidArousalLog",
                "ArousalDirectory",
                "ArousalStepper",
                "RawBuffer",
                "ModelSpec",
                "PersonBaseline",
                "FilePdevStore",
            )

        /** The main hooks: declared in main, contributed to only by the debug source set. */
        val HOOKS = listOf("RawReadingListener", "WatchDataEraser", "AckRoute")
        val MULTIBINDING = Regex("""@(IntoSet|ElementsIntoSet|IntoMap)\b""")
    }
}
