package pl.thelpy.convention

import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.process.CommandLineArgumentProvider

/**
 * Passes a variant's merged manifest to its unit tests as the system property `thelpy.mergedManifest`; the test task
 * depends on the manifest through this input. Used by `:wear` (`:app` keeps its own copy in `app/build.gradle.kts`).
 */
internal class MergedManifestArgument(
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    val manifest: Provider<RegularFile>,
) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> =
        listOf("-Dthelpy.mergedManifest=${manifest.get().asFile.absolutePath}")
}
