package pl.thelpy.app

import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Arousal field test (spec §5.8): the MODEL survey decision and the model section of the debug menu are compiled only
 * into debug builds; the verdict ingest and the filters that make moments are in every build (D-104). Checks the compiled release variant
 * (`releaseCheckTests`, through `checkReleaseBuild`): no class or `FileKt` facade declared in those sources is on its
 * classpath. The names are read from the sources, so a new file in them is covered at once; a positive control keeps
 * the scan honest. The day chart ("Wykres dnia", `daychart/`) is covered the same way.
 */
class ReleaseHasNoArousalModelTest {
    @Test
    fun arousalModelClassesAreNotCompiledIntoRelease() {
        val names = arousalModelDeclarations()

        assertTrue("scan misses the model's classes: $names", names.containsAll(EXPECTED))
        names.forEach { name ->
            assertThrows(name, ClassNotFoundException::class.java) {
                Class.forName(name, false, javaClass.classLoader)
            }
        }
    }

    @Test
    fun theModelsIngestIsCompiledIntoRelease() {
        // D-104: the on-watch model makes moments in release too; positive control for the scan above.
        RELEASE_MODEL.forEach { name -> Class.forName(name, false, javaClass.classLoader) }
    }

    /** `package.Name` of every type and `FileKt` facade declared in the model sources and the model section's files. */
    private fun arousalModelDeclarations(): Set<String> {
        val src = listOf(File("src"), File("app/src")).first { File(it, "main").isDirectory }
        val debugPackage = File(src, "debug/kotlin/pl/thelpy/app/debug")
        val modelFiles = File(debugPackage, "model").listFiles().orEmpty().filter { it.extension == "kt" }
        val dayChartFiles = File(debugPackage, "daychart").listFiles().orEmpty().filter { it.extension == "kt" }
        return (modelFiles + dayChartFiles + MODEL_SECTION_FILES.map { File(debugPackage, it) })
            .flatMap { file ->
                val lines = file.readLines()
                val pkg = lines.firstNotNullOf { PACKAGE.matchEntire(it.trim())?.groupValues?.get(1) }
                val types = lines.mapNotNull { DECLARATION.find(it)?.groupValues?.get(1) }
                (types + "${file.nameWithoutExtension}Kt").map { "$pkg.$it" }
            }.toSet()
    }

    private companion object {
        /** The debug menu's model section (switches, counts, the latest verdict) lives in these debug files. */
        val MODEL_SECTION_FILES = listOf("ModelDayStats.kt", "DebugMenuSections.kt", "DebugMenuViewModel.kt")
        val PACKAGE = Regex("""package ([\w.]+)""")
        val DECLARATION = Regex("""^(?:[a-z]+ )*(?:class|interface|object) (\w+)""")

        /** The moment path of the model, in every build (D-104). */
        val RELEASE_MODEL =
            listOf(
                "pl.thelpy.app.arousal.ModelVerdictIngest",
                "pl.thelpy.app.arousal.ModelFilters",
                "pl.thelpy.app.arousal.VerdictCodec",
            )

        /** Named by hand as well, so the scan cannot quietly find nothing and pass. */
        val EXPECTED =
            listOf(
                "pl.thelpy.app.debug.model.ModelSurveyListener",
                "pl.thelpy.app.debug.model.ModelPromptEvaluator",
                "pl.thelpy.app.debug.model.DebugModelModule",
                "pl.thelpy.app.debug.ModelDayStats",
                "pl.thelpy.app.debug.ModelDayStatsKt",
                "pl.thelpy.app.debug.DebugMenuSectionsKt",
                "pl.thelpy.app.debug.DebugModelSection",
                "pl.thelpy.app.debug.daychart.DayChartViewModel",
                "pl.thelpy.app.debug.daychart.DayChartScreenKt",
                "pl.thelpy.app.debug.daychart.DayChartDataKt",
                "pl.thelpy.app.debug.daychart.DayChartData",
            )
    }
}
