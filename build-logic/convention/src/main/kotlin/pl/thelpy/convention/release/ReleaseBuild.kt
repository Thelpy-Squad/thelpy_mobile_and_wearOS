package pl.thelpy.convention.release

import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.register

/**
 * Check-only copy of `release` (T-083). Same R8, resource shrinking, keep rules and `src/release` sources, but a fixed
 * `https://example.invalid/` BASE_URL (set in `app/build.gradle.kts`) and never signed, so its APK cannot be installed
 * or shipped. It exists so the gate can check the release build without `-Pthelpy.baseUrl`, which `remoteRelease`
 * keeps requiring (D-006). Only the shipped flavor gets this variant.
 */
const val RELEASE_CHECK_BUILD_TYPE: String = "releaseCheck"

/** The flavor that is distributed; `mock` is never released. */
const val SHIPPED_FLAVOR: String = "remote"

/** Release APK budget: the minified `remoteRelease` APK is ~13 MiB (T-083). */
private const val MAX_RELEASE_APK_BYTES = 20L * 1024 * 1024

/** Names looked up at runtime: Room loads `<Database>_Impl` by name, WorkManager persists worker class names. */
private val KEPT_NAME_PATTERNS = listOf("""pl\.thelpy\..+Database_Impl""", """pl\.thelpy\..+Worker""")

/** Debug-only libraries and logging (SPEC §12) that must never be in a release dex. */
internal val FORBIDDEN_LIBRARY_CLASSES: Set<String> =
    setOf(
        "okhttp3.logging.",
        "timber.log.Timber\$DebugTree",
        "androidx.compose.ui.tooling.PreviewActivity",
        "leakcanary.",
    )

private val SIGNING_KEYS = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")

/**
 * Build types `release` and [RELEASE_CHECK_BUILD_TYPE], optional release signing and the per-variant release checks
 * `report<Variant>ApkSize` and `check<Variant>R8Output`.
 */
internal fun Project.configureReleaseBuild(android: ApplicationExtension) {
    val signing = releaseSigningProperties()
    android.apply {
        if (signing != null) {
            signingConfigs.create("release") {
                storeFile = file(signing.getValue("storeFile"))
                storePassword = signing.getValue("storePassword")
                keyAlias = signing.getValue("keyAlias")
                keyPassword = signing.getValue("keyPassword")
            }
        }
        buildTypes {
            val release =
                getByName("release") {
                    isMinifyEnabled = true
                    isShrinkResources = true
                    proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
                    // Unsigned unless the thelpy.signing.* properties are set outside the repository.
                    signingConfig = signingConfigs.findByName("release")
                }
            create(RELEASE_CHECK_BUILD_TYPE) {
                initWith(release)
                signingConfig = null
                matchingFallbacks += "release"
            }
        }
        val checkSuffix = RELEASE_CHECK_BUILD_TYPE.replaceFirstChar(Char::uppercase)
        sourceSets.maybeCreate(RELEASE_CHECK_BUILD_TYPE).setRoot("src/release")
        sourceSets.maybeCreate("test$checkSuffix").setRoot("src/testRelease")
        sourceSets.maybeCreate("$SHIPPED_FLAVOR$checkSuffix").setRoot("src/${SHIPPED_FLAVOR}Release")
        sourceSets
            .maybeCreate("test${SHIPPED_FLAVOR.capitalized()}$checkSuffix")
            .setRoot("src/test${SHIPPED_FLAVOR.capitalized()}Release")
        lint.checkReleaseBuilds = true
    }

    extensions.configure<ApplicationAndroidComponentsExtension> {
        beforeVariants(selector().withBuildType(RELEASE_CHECK_BUILD_TYPE)) { variant ->
            if (variant.flavorName != SHIPPED_FLAVOR) variant.enable = false
        }
        onVariants { variant ->
            if (variant.buildType != "release" && variant.buildType != RELEASE_CHECK_BUILD_TYPE) return@onVariants
            val name = variant.name.capitalized()
            tasks.register<ApkSizeReportTask>("report${name}ApkSize") {
                group = "verification"
                description = "Writes the ${variant.name} APK size breakdown; fails above the budget (T-083)."
                apkDirectory.set(variant.artifacts.get(SingleArtifact.APK))
                maxApkBytes.set(MAX_RELEASE_APK_BYTES)
                report.set(layout.buildDirectory.file("reports/release/${variant.name}/apk-size.txt"))
            }
            val otherFlavors = android.productFlavors.names - setOfNotNull(variant.flavorName)
            val forbiddenSourceSets =
                android.sourceSets.names.filter { set ->
                    !set.startsWith("test") && !set.startsWith("androidTest") &&
                        (set == "debug" || set.endsWith("Debug") || otherFlavors.any(set::startsWith))
                }
            // Extra source dirs of another flavor (src/mockSimWatch, D-082) are not source set roots.
            val otherFlavorDirs =
                layout.projectDirectory
                    .dir("src")
                    .asFile
                    .listFiles()
                    .orEmpty()
                    .filter { dir -> dir.isDirectory && otherFlavors.any(dir.name::startsWith) }
                    .map { it.name }
            tasks.register<CheckR8OutputTask>("check${name}R8Output") {
                group = "verification"
                description = "Checks the classes R8 shipped in ${variant.name} (T-083)."
                mappingFile.set(variant.artifacts.get(SingleArtifact.OBFUSCATION_MAPPING_FILE))
                forbiddenSources.from(
                    (forbiddenSourceSets + otherFlavorDirs).distinct().map { layout.projectDirectory.dir("src/$it") },
                )
                forbiddenClasses.set(FORBIDDEN_LIBRARY_CLASSES)
                keptNamePatterns.set(KEPT_NAME_PATTERNS)
                serializablePackagePrefix.set("pl.thelpy.")
                report.set(layout.buildDirectory.file("reports/release/${variant.name}/r8-output.txt"))
            }
        }
    }
}

/** All four `thelpy.signing.*` properties, or `null` when none is set; a partial set is a configuration error. */
internal fun Project.releaseSigningProperties(): Map<String, String>? {
    val values = SIGNING_KEYS.associateWith { providers.gradleProperty("thelpy.signing.$it").orNull }
    val present = values.filterValues { !it.isNullOrBlank() }
    return when (present.size) {
        0 -> null

        SIGNING_KEYS.size -> present.mapValues { (_, value) -> requireNotNull(value) }

        else -> throw GradleException(
            "Release signing needs all of ${SIGNING_KEYS.joinToString { "thelpy.signing.$it" }}; " +
                "missing: ${(SIGNING_KEYS - present.keys).joinToString()}",
        )
    }
}

private fun String.capitalized(): String = replaceFirstChar(Char::uppercase)
