package pl.thelpy.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Arousal field test (spec §5.8), checked in every variant of the gate: the model's verdict ingest and the MODEL
 * survey prompts exist only in `:app`'s `debug` source set. Scans every production source set of every module, as
 * `DebugExportReleaseGuardTest` does. The test helpers `:core:testing` and `:core:testing-jvm` are exempt: they are
 * test dependencies only, and their fakes implement the interfaces. `ReleaseHasNoDebugMenuTest` checks the compiled
 * release.
 */
class ModelVerdictReleaseGuardTest {
    /** Gradle runs unit tests in the module directory (`app/`). */
    private val appDir = File("").absoluteFile
    private val rootDir = requireNotNull(appDir.parentFile)

    @Test
    fun scanSeesTheProductionRepositoryThatCreatesTheRow() {
        // Positive control: the scan reaches production code, so the checks below are not vacuous.
        val paths = productionFiles().map { it.relativePath() }

        assertTrue("scan found ${paths.size} production files", paths.size > MIN_PRODUCTION_FILES)
        assertTrue("scan misses the repository", paths.any { it in MODEL_PROMPT_OWNERS })
    }

    @Test
    fun onlyDebugCodeCreatesModelPrompts() {
        val offenders =
            productionFiles()
                .filterNot { it.relativePath() in MODEL_PROMPT_OWNERS || it.relativePath().startsWith(CORE_MODEL) }
                .filter { file -> file.readText().let { text -> MODEL_PROMPT_MARKERS.any(text::contains) } }
                .map { it.relativePath() }

        assertTrue("MODEL prompt code outside src/debug: $offenders", offenders.isEmpty())
    }

    @Test
    fun verdictReceiverIsReferencedOnlyInCoreSensors() {
        val offenders =
            productionFiles()
                .filterNot { it.relativePath().startsWith(CORE_SENSORS_MAIN) }
                .filter { it.readText().contains(RECEIVER) }
                .map { it.relativePath() }

        assertTrue("ArousalVerdictReceiver outside core/sensors/src/main: $offenders", offenders.isEmpty())
    }

    @Test
    fun noProductionSourceSetBindsTheVerdictReceiver() {
        val bindings =
            productionFiles()
                .filter { file -> BINDS_RECEIVER.containsMatchIn(file.readText()) }
                .map { it.relativePath() }

        assertTrue("production source binds ArousalVerdictReceiver: $bindings", bindings.isEmpty())
    }

    @Test
    fun debugSourceSetDeclaresAndBindsTheIngest() {
        // Positive control: if the ingest moves, the guards above must move with it.
        val debugText =
            File(appDir, "src/debug")
                .walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .joinToString("\n") { it.readText() }

        assertTrue(
            "src/debug does not declare class DebugVerdictIngest",
            debugText.contains("class DebugVerdictIngest"),
        )
        assertTrue("src/debug does not bind ArousalVerdictReceiver", BINDS_RECEIVER.containsMatchIn(debugText))
    }

    @Test
    fun onlyTheDebugBuildPostsAModelSurvey() {
        // The MODEL slot of the survey notification is used by the debug poster and by nothing else in production.
        val offenders =
            productionFiles()
                .filterNot { it.relativePath().startsWith(CORE_NOTIFICATIONS_MAIN) }
                .filter { it.readText().contains(MODEL_SLOT) }
                .map { it.relativePath() }

        assertTrue("SurveyPromptSlot.MODEL outside core/notifications/src/main: $offenders", offenders.isEmpty())
    }

    @Test
    fun debugSourceSetPostsTheModelSurvey() {
        // Positive control: the debug poster really uses the MODEL slot, so the check above is not vacuous.
        val debugText =
            File(appDir, "src/debug")
                .walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .joinToString("\n") { it.readText() }

        assertTrue("src/debug does not post the MODEL slot", debugText.contains(MODEL_SLOT))
    }

    @Test
    fun dayChartStringsAreOnlyInTheDebugResources() {
        // Positive control: the day chart's strings are in src/debug/res, so the check below is not vacuous.
        val debugStrings = File(appDir, "src/debug/res/values/strings_debug.xml").readText()
        assertTrue("src/debug/res does not declare debug_day_chart strings", debugStrings.contains(DAY_CHART_RESOURCES))

        val offenders =
            productionFiles()
                .filter {
                    it.readText().contains(
                        DAY_CHART_RESOURCES,
                    )
                }.map { it.relativePath() }

        assertTrue("debug_day_chart resources outside src/debug: $offenders", offenders.isEmpty())
    }

    private fun productionFiles(): List<File> =
        rootDir
            .walkTopDown()
            .onEnter { it.name !in SKIPPED_DIRS }
            .filter { it.isDirectory && it.name in PRODUCTION_SOURCE_SETS && it.parentFile?.name == "src" }
            .filterNot { dir ->
                dir.isUnder(File(appDir, "src/debug")) || TEST_HELPERS.any { dir.relativePath().startsWith(it) }
            }.flatMap { dir ->
                dir.walkTopDown().filter { it.isFile && it.extension in SOURCE_EXTENSIONS }.toList()
            }.toList()

    private fun File.relativePath(): String = relativeTo(rootDir).invariantSeparatorsPath

    private fun File.isUnder(dir: File): Boolean = absoluteFile.startsWith(dir.absoluteFile)

    private companion object {
        val SOURCE_EXTENSIONS = setOf("kt", "java", "xml")
        val SKIPPED_DIRS =
            setOf("build", ".gradle", ".git", ".idea", ".claude", ".agent", "screenshots", "node_modules")
        val PRODUCTION_SOURCE_SETS =
            setOf("main", "release", "mock", "remote", "mockRelease", "remoteRelease", "realWatch", "mockSimWatch")

        /** Test helper modules: only ever a test dependency, so their fakes may implement the interfaces. */
        val TEST_HELPERS = listOf("core/testing/", "core/testing-jvm/")
        const val CORE_MODEL = "core/model/"
        const val CORE_SENSORS_MAIN = "core/sensors/src/main/"
        const val CORE_NOTIFICATIONS_MAIN = "core/notifications/src/main/"

        /** The MODEL survey slot: declared in core:notifications, posted only by the debug build. */
        const val MODEL_SLOT = "SurveyPromptSlot.MODEL"

        /** The MODEL prompt is created by the repository's implementation and declared in `core/model`. */
        val MODEL_PROMPT_OWNERS =
            setOf("core/data/src/main/kotlin/pl/thelpy/core/data/repository/ArousalTestRepository.kt")
        val MODEL_PROMPT_MARKERS = listOf("onModelPrompted(", "SurveyTrigger.MODEL")
        const val MIN_PRODUCTION_FILES = 100
        const val RECEIVER = "ArousalVerdictReceiver"

        /** The day chart's string resources (`debug_day_chart_*`): declared in src/debug/res only. */
        const val DAY_CHART_RESOURCES = "debug_day_chart"
        val BINDS_RECEIVER = Regex("""@Binds\s+fun\s+\w+\([^)]*\)\s*:\s*ArousalVerdictReceiver\b""")
    }
}
