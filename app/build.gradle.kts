import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.BuildConfigField
import java.util.zip.ZipFile

plugins {
    id("thelpy.android.application")
    id("thelpy.android.hilt")
    id("thelpy.android.test")
    // Type-safe navigation routes (@Serializable) in ThelpyNavHost.
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "pl.thelpy.app"

    defaultConfig {
        applicationId = "pl.thelpy.app"
        versionCode = 1
        versionName = "0.1.0"
    }
}

// BASE_URL per variant (SPEC §2.2). Read lazily: a missing property must never fail configuration.
val mockBaseUrl = "https://mock.thelpy.local/"
val remoteDebugDefaultBaseUrl = "http://10.0.2.2:4010/"
val baseUrlProperty: Provider<String> = providers.gradleProperty("thelpy.baseUrl")

androidComponents {
    onVariants { variant ->
        val baseUrl: Provider<String> =
            when {
                variant.flavorName == "mock" -> provider { mockBaseUrl }
                variant.buildType == "debug" -> baseUrlProperty.orElse(remoteDebugDefaultBaseUrl)
                else -> baseUrlProperty.orElse("")
            }
        variant.buildConfigFields?.put(
            "BASE_URL",
            baseUrl.map { BuildConfigField("String", "\"$it\"", "Backend base URL (SPEC §2.2)") },
        )

        // T-070: e.g. `checkRemoteReleaseSqlCipherLibs` (builds the APK; remoteRelease needs -Pthelpy.baseUrl).
        val variantName = variant.name.replaceFirstChar(Char::uppercase)
        tasks.register<CheckApkNativeLibraryTask>("check${variantName}SqlCipherLibs") {
            group = "verification"
            description = "Fails unless the ${variant.name} APK packages libsqlcipher.so (encrypted database, T-070)."
            apkDirectory.set(variant.artifacts.get(SingleArtifact.APK))
            libraryFileName.set("libsqlcipher.so")
        }

        // T-072: MergedManifestTest checks the merged manifest of the variant under test (exported components,
        // permissions, backup). The test task depends on the manifest through this input.
        val mergedManifest = MergedManifestArgument(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
        tasks.withType<Test>().named { it == "test${variantName}UnitTest" }.configureEach {
            jvmArgumentProviders.add(mergedManifest)
        }
    }
}

/** Passes a variant's merged manifest to its unit tests as the system property `thelpy.mergedManifest`. */
class MergedManifestArgument(
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    val manifest: Provider<RegularFile>,
) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> =
        listOf("-Dthelpy.mergedManifest=${manifest.get().asFile.absolutePath}")
}

/** Reads every APK of a variant and requires `lib/<abi>/<libraryFileName>` for at least one ABI. */
abstract class CheckApkNativeLibraryTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val apkDirectory: DirectoryProperty

    @get:Input
    abstract val libraryFileName: Property<String>

    @TaskAction
    fun check() {
        val library = libraryFileName.get()
        val apks =
            apkDirectory
                .get()
                .asFile
                .walkTopDown()
                .filter { it.extension == "apk" }
                .toList()
        require(apks.isNotEmpty()) { "No APK found in ${apkDirectory.get().asFile}" }
        val entry = Regex("lib/([^/]+)/${Regex.escape(library)}")
        apks.forEach { apk ->
            val abis =
                ZipFile(apk).use { zip ->
                    zip
                        .entries()
                        .asSequence()
                        .mapNotNull { entry.matchEntire(it.name)?.groupValues?.get(1) }
                        .toSortedSet()
                }
            check(abis.isNotEmpty()) { "${apk.name} does not contain lib/*/$library" }
            logger.lifecycle("${apk.name}: $library for $abis")
        }
    }
}

// remoteRelease requires an HTTPS thelpy.baseUrl; checked at execution time only.
val validateRemoteReleaseBaseUrl =
    tasks.register("validateRemoteReleaseBaseUrl") {
        val url = baseUrlProperty.orElse("")
        doLast {
            val value = url.get()
            require(value.startsWith("https://") && value.endsWith("/")) {
                "remoteRelease needs -Pthelpy.baseUrl=https://.../ (HTTPS, trailing slash), got: \"$value\""
            }
        }
    }
tasks.named { it == "preRemoteReleaseBuild" }.configureEach {
    dependsOn(validateRemoteReleaseBaseUrl)
}

dependencies {
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:today"))
    implementation(project(":feature:rating"))
    implementation(project(":feature:moments"))
    implementation(project(":feature:tasks"))
    implementation(project(":feature:notes"))
    implementation(project(":feature:help"))
    implementation(project(":feature:settings"))

    implementation(project(":core:designsystem"))
    implementation(project(":core:data"))
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    // DI wiring, mock flavor and debug menu only (CLAUDE.md "Architecture").
    implementation(project(":core:notifications"))
    implementation(project(":core:sensors"))
    implementation(project(":core:network"))

    implementation(libs.androidx.activity.compose)
    // MainActivity : FragmentActivity (BiometricPrompt, SPEC §12).
    implementation(libs.androidx.fragment.ktx)
    // App lock prompt (T-071, SPEC §12).
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.navigation.compose)
    // ThelpyApplication is the WorkManager Configuration.Provider with the Hilt worker factory (T-027).
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    implementation(libs.androidx.lifecycle.runtime.compose)
    // Logging facade; a tree is planted in debug builds only (SPEC §12).
    implementation(libs.timber)
}
