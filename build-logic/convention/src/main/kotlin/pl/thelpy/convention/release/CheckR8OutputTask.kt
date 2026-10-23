package pl.thelpy.convention.release

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * T-083: checks what R8 actually shipped (its `mapping.txt`), since no emulator can run the minified app:
 * names looked up at runtime survive, `@Serializable` classes keep their serializer lookup, and no debug-only or
 * other-flavor class (or forbidden library class) is in the dex.
 */
@CacheableTask
abstract class CheckR8OutputTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mappingFile: RegularFileProperty

    /** Kotlin/Java sources that must not ship in this variant (`src/debug`, other flavors). */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val forbiddenSources: ConfigurableFileCollection

    /**
     * Sources that do ship in this variant (`src/main`, its flavor, `src/release`). A class declared there too (the
     * same Hilt module name in `src/debug` and `src/release`, W-012) is not reported; optional, empty for `:app`.
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val shippedSources: ConfigurableFileCollection

    /** Library classes (exact names, or prefixes ending in `.` or `$`) that must not ship. */
    @get:Input
    abstract val forbiddenClasses: SetProperty<String>

    @get:Input
    abstract val keptNamePatterns: ListProperty<String>

    @get:Input
    abstract val serializablePackagePrefix: Property<String>

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val prefix = serializablePackagePrefix.get()
        val mapping =
            mappingFile.get().asFile.useLines { lines ->
                R8Mapping.parse(lines) { it.startsWith(prefix) }
            }
        val forbiddenFromSources =
            forbiddenSources.declaredClassNames() - shippedSources.declaredClassNames()
        val rules =
            R8OutputRules(
                keptNames = keptNamePatterns.get().map(::Regex),
                serializablePackagePrefix = prefix,
                forbidden = forbiddenClasses.get() + forbiddenFromSources,
            )
        val violations = findR8OutputViolations(mapping, rules)

        val file = report.get().asFile
        file.parentFile.mkdirs()
        file.writeText(
            buildString {
                appendLine("R8 output check (T-083): ${mappingFile.get().asFile.path}")
                appendLine("shipped classes: ${mapping.shipped.size}, forbidden names checked: ${rules.forbidden.size}")
                if (violations.isEmpty()) appendLine("OK") else violations.forEach { appendLine("VIOLATION $it") }
            },
        )
        if (violations.isNotEmpty()) {
            throw GradleException(
                "R8 output check failed (${violations.size}), see ${file.path}:\n" +
                    violations.joinToString("\n") { "  - $it" },
            )
        }
        logger.lifecycle("R8 output OK: ${mapping.shipped.size} classes shipped, report ${file.path}")
    }

    private fun ConfigurableFileCollection.declaredClassNames(): Set<String> =
        asFileTree
            .matching { include("**/*.kt", "**/*.java") }
            .flatMap { declaredClassNames(it.name, it.readText()) }
            .toSet()
}
