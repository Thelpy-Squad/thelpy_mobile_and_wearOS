package pl.thelpy.convention.boundaries

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction

/** Fails when a production project dependency is not allowed by [THELPY_MODULE_RULES] (T-006). */
@CacheableTask
abstract class CheckModuleBoundariesTask : DefaultTask() {
    /** Edges encoded as `from|configuration|to` (plain strings keep the configuration cache simple). */
    @get:Input
    abstract val edges: ListProperty<String>

    @get:Input
    abstract val jvmModules: SetProperty<String>

    @get:Input
    abstract val androidModules: SetProperty<String>

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val decoded =
            edges.get().map { encoded ->
                val (from, configuration, to) = encoded.split('|')
                ModuleEdge(from = from, configuration = configuration, to = to)
            }
        val violations = findBoundaryViolations(decoded, jvmModules.get(), androidModules.get())
        val file = report.get().asFile
        file.parentFile.mkdirs()
        file.writeText(
            if (violations.isEmpty()) {
                "OK: ${decoded.size} production project dependencies checked\n"
            } else {
                violations.joinToString(separator = "\n", postfix = "\n")
            },
        )
        if (violations.isNotEmpty()) {
            throw GradleException(
                "Module boundary violations (CLAUDE.md \"Architecture\"):\n" +
                    violations.joinToString(separator = "\n") { "  - $it" },
            )
        }
    }
}
