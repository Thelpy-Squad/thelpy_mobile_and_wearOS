package pl.thelpy.convention.release

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.util.zip.ZipFile

/**
 * T-083: writes the size breakdown of a release APK and fails above [maxApkBytes] (a regression guard, e.g. R8 or
 * resource shrinking switched off; the minified APK is ~13 MiB, an unminified one is several times larger).
 */
@CacheableTask
abstract class ApkSizeReportTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val apkDirectory: DirectoryProperty

    @get:Input
    abstract val maxApkBytes: Property<Long>

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun reportSize() {
        val apks =
            apkDirectory
                .get()
                .asFile
                .walkTopDown()
                .filter { it.extension == "apk" }
                .sortedBy { it.name }
                .toList()
        if (apks.isEmpty()) throw GradleException("No APK found in ${apkDirectory.get().asFile}")

        val max = maxApkBytes.get()
        val text =
            apks.joinToString("\n") { apk ->
                val entries =
                    ZipFile(apk).use { zip ->
                        zip
                            .entries()
                            .asSequence()
                            .filterNot { it.isDirectory }
                            .map {
                                ApkEntry(it.name, it.compressedSize, it.size)
                            }.toList()
                    }
                formatApkSizeReport(apk.name, apk.length(), max, apkSizeBreakdown(entries))
            }
        val file = report.get().asFile
        file.parentFile.mkdirs()
        file.writeText(text)
        logger.lifecycle(text)

        val tooBig = apks.filter { it.length() > max }
        if (tooBig.isNotEmpty()) {
            throw GradleException(
                "APK over the size budget of $max bytes: ${tooBig.joinToString { "${it.name} (${it.length()})" }}",
            )
        }
    }
}
