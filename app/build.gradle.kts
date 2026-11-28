import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.BuildConfigField
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import pl.thelpy.convention.release.RELEASE_CHECK_BUILD_TYPE
import java.util.zip.ZipFile

plugins {
    id("thelpy.android.application")
    id("thelpy.android.hilt")
    id("thelpy.android.test")
    // Type-safe navigation routes (@Serializable) in ThelpyNavHost.
    alias(libs.plugins.kotlin.serialization)
}

// T-083 versioning: versionName (semantic version) is the single source, bumped in a PR; versionCode is derived from
// it (major * 10_000 + minor * 100 + patch), so it grows with every release. CI can override it with
// -Pthelpy.versionCode (e.g. a build number above the derived value).
val appVersionName = "0.1.0"

fun versionCodeOf(versionName: String): Int {
    val parts =
        versionName.split('.').map { requireNotNull(it.toIntOrNull()) { "versionName must be x.y.z: $versionName" } }
    require(
        parts.size == 3 && parts[1] < 100 && parts[2] < 100,
    ) { "versionName must be x.y.z (y, z < 100): $versionName" }
    return parts[0] * 10_000 + parts[1] * 100 + parts[2]
}

val appVersionCode: Int =
    providers.gradleProperty("thelpy.versionCode").orNull?.let { value ->
        requireNotNull(
            value.toIntOrNull()?.takeIf { it > 0 },
        ) { "thelpy.versionCode must be a positive integer: $value" }
    } ?: versionCodeOf(appVersionName)

android {
    namespace = "pl.thelpy.app"

    defaultConfig {
        applicationId = "pl.thelpy.app"
        versionCode = appVersionCode
        versionName = appVersionName
    }
}

// BASE_URL per variant (SPEC §2.2). Read lazily: a missing property must never fail configuration.
val mockBaseUrl = "https://mock.thelpy.local/"
val remoteDebugDefaultBaseUrl = "http://10.0.2.2:4010/"

// T-083: the check-only, never-signed releaseCheck variant (build-logic ReleaseBuild.kt) uses a reserved host that never
// resolves (RFC 2606), so the gate can build and check the release setup without thelpy.baseUrl.
val releaseCheckBaseUrl = "https://example.invalid/"
val baseUrlProperty: Provider<String> = providers.gradleProperty("thelpy.baseUrl")

androidComponents {
    onVariants { variant ->
        val baseUrl: Provider<String> =
            when {
                variant.flavorName == "mock" -> provider { mockBaseUrl }
                variant.buildType == RELEASE_CHECK_BUILD_TYPE -> provider { releaseCheckBaseUrl }
                variant.buildType == "debug" -> baseUrlProperty.orElse(remoteDebugDefaultBaseUrl)
                else -> baseUrlProperty.orElse("")
            }
        variant.buildConfigFields?.put(
            "BASE_URL",
            baseUrl.map { BuildConfigField("String", "\"$it\"", "Backend base URL (SPEC §2.2)") },
        )

        // Arousal field test (branch feat/arousal-test): debug builds only. Release and releaseCheck keep it off.
        variant.buildConfigFields?.put(
            "AROUSAL_TEST",
            BuildConfigField("boolean", (variant.buildType == "debug").toString(), "Arousal field test (debug only)"),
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

        // T-075: ForbiddenDependenciesTest checks the variant's resolved runtime dependencies (no analytics, crash
        // reporting, ML or Play Services beyond the Wearable Data Layer, CLAUDE.md hard rules).
        val runtimeModules =
            tasks.register<WriteRuntimeModulesTask>("write${variantName}RuntimeModules") {
                rootComponent.set(variant.runtimeConfiguration.incoming.resolutionResult.rootComponent)
                output.set(layout.buildDirectory.file("intermediates/thelpy/runtime-modules/${variant.name}.txt"))
            }
        val runtimeModulesArgument = RuntimeModulesArgument(runtimeModules.flatMap { it.output })
        tasks.withType<Test>().named { it == "test${variantName}UnitTest" }.configureEach {
            jvmArgumentProviders.add(mergedManifest)
            jvmArgumentProviders.add(runtimeModulesArgument)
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

/** Writes every external module of a resolved dependency graph as `group:module:version`, one per line, sorted. */
abstract class WriteRuntimeModulesTask : DefaultTask() {
    @get:Input
    abstract val rootComponent: Property<ResolvedComponentResult>

    @get:OutputFile
    abstract val output: RegularFileProperty

    @TaskAction
    fun write() {
        val seen = mutableSetOf<ResolvedComponentResult>()
        val queue = ArrayDeque(listOf(rootComponent.get()))
        while (queue.isNotEmpty()) {
            val component = queue.removeFirst()
            if (seen.add(component)) {
                component.dependencies.filterIsInstance<ResolvedDependencyResult>().forEach { queue.add(it.selected) }
            }
        }
        val modules =
            seen
                .mapNotNull { it.id as? ModuleComponentIdentifier }
                .map { "${it.group}:${it.module}:${it.version}" }
                .sorted()
        output.get().asFile.writeText(modules.joinToString(separator = "\n", postfix = "\n"))
    }
}

/** Passes the file written by [WriteRuntimeModulesTask] to unit tests as the system property `thelpy.runtimeModules`. */
class RuntimeModulesArgument(
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    val modules: Provider<RegularFile>,
) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> =
        listOf("-Dthelpy.runtimeModules=${modules.get().asFile.absolutePath}")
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

// App tests read the golden watch messages in `contracts/wear` (arousal verdicts, VerdictContractFixturesTest).
val wearContracts: Directory = rootProject.layout.projectDirectory.dir("contracts/wear")
tasks.withType<Test>().configureEach {
    inputs
        .files(fileTree(wearContracts))
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("wearContracts")
    systemProperty("thelpy.wearContracts", wearContracts.asFile.absolutePath)
}

// T-083: release-specific unit tests on the check variant; every other test already runs on mockDebug/remoteDebug.
// The privacy guards (T-028, T-065, T-075, PRIVACY_AUDIT N-6) run here too, so a release-only regression (a dependency
// added for release, debug code reaching a release source set) fails the gate; their debug-variant runs stay.
val releaseCheckTests =
    listOf(
        "pl.thelpy.app.MergedManifestTest",
        "pl.thelpy.app.ReleaseHasNoDebugExportTest",
        "pl.thelpy.app.BuildConfigTest",
        "pl.thelpy.app.ForbiddenDependenciesTest",
        "pl.thelpy.app.DebugMenuNotInReleaseTest",
        "pl.thelpy.app.ReleaseHasNoDebugMenuTest",
        "pl.thelpy.app.ReleaseHasNoApiLoggerTest",
        "pl.thelpy.app.ArousalVerdictReceiverBindingTest",
        "pl.thelpy.app.ModelVerdictReleaseGuardTest",
        "pl.thelpy.app.ReleaseHasNoArousalModelTest",
    )
tasks.withType<Test>().named { it == "testRemoteReleaseCheckUnitTest" }.configureEach {
    val expectedClasses = releaseCheckTests.toList()
    val junitXml = reports.junitXml.outputLocation
    filter { expectedClasses.forEach(::includeTestsMatching) }
    // A renamed or moved test class must not silently drop out of the release check.
    doLast {
        val results = junitXml.get().asFile
        val missing = expectedClasses.filterNot { File(results, "TEST-$it.xml").isFile }
        check(missing.isEmpty()) { "Release check tests did not run on remoteReleaseCheck: $missing" }
    }
}

// T-083: the gate's release check, no Gradle properties needed. Builds the R8-minified, resource-shrunk
// remoteReleaseCheck APK and checks its native libraries, R8 output, size, lint-vital findings, merged manifest and the
// release privacy guards (runtime dependency tree, no debug menu or debug export in release).
// The shippable remoteRelease keeps requiring -Pthelpy.baseUrl (D-006).
tasks.register("checkReleaseBuild") {
    group = "verification"
    description = "Release build checks on the check-only remoteReleaseCheck variant (T-083)."
    dependsOn(
        "assembleRemoteReleaseCheck",
        "lintVitalRemoteReleaseCheck",
        "checkRemoteReleaseCheckSqlCipherLibs",
        "checkRemoteReleaseCheckR8Output",
        "reportRemoteReleaseCheckApkSize",
        "testRemoteReleaseCheckUnitTest",
    )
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
    implementation(project(":feature:calendar"))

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
    // Debug menu model switches (arousal field test): debug builds only.
    debugImplementation(libs.androidx.datastore.preferences)
}
