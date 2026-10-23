package pl.thelpy.convention.release

import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.register

/**
 * Names the watch looks up at runtime (W-012): Room loads `OutboxDatabase_Impl` by name; the system binds and starts
 * the manifest components by name. Each pattern must match a shipped class whose name R8 kept.
 */
private val WEAR_KEPT_NAME_PATTERNS =
    listOf(
        """pl\.thelpy\..+Database_Impl""",
        """pl\.thelpy\.wear\.(WearApplication|MainActivity)""",
        """pl\.thelpy\.wear\.link\.AckListenerService""",
        """pl\.thelpy\.wear\.moment\.(MarkMomentTileService|MarkMomentActivity)""",
        """pl\.thelpy\.wear\.service\.(SensingService|BootReceiver)""",
    )

/**
 * The watch's `release` build type (W-012): R8 full mode with resource shrinking, the module's `proguard-rules.pro`,
 * and the phone's optional release signing (`thelpy.signing.*`, all-or-none, never committed; D-047), so a signed
 * watch release carries the same certificate as the signed phone release, which the Wear Data Layer requires.
 * Unsigned without the properties: the gate only builds and checks it.
 *
 * Per release variant: `check<Variant>R8Output` reads R8's mapping (no device can run the minified app here): the
 * runtime-looked-up names survive, every `@Serializable` wire type keeps `Companion.serializer()`, and no class of
 * `src/debug` or of the other flavor ships. No `releaseCheck` build type: the watch has no base URL to validate, so
 * `simRelease` itself is the gate's variant.
 */
internal fun Project.configureWearReleaseBuild(android: ApplicationExtension) {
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
        buildTypes.getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        lint.checkReleaseBuilds = true
    }

    extensions.configure<ApplicationAndroidComponentsExtension> {
        onVariants(selector().withBuildType("release")) { variant ->
            val name = variant.name.replaceFirstChar(Char::uppercase)
            val flavor = variant.flavorName.orEmpty()
            val otherFlavors = android.productFlavors.names - flavor
            val sourceSets = android.sourceSets.names.filter { !it.startsWith("test") && !it.startsWith("androidTest") }
            val forbidden =
                sourceSets.filter { set ->
                    set == "debug" || set.endsWith("Debug") || otherFlavors.any(set::startsWith)
                }
            val shipped = listOf("main", "release", flavor, "${flavor}Release").filter { it in sourceSets }
            tasks.register<CheckR8OutputTask>("check${name}R8Output") {
                group = "verification"
                description = "Checks the classes R8 shipped in ${variant.name} (W-012)."
                mappingFile.set(variant.artifacts.get(SingleArtifact.OBFUSCATION_MAPPING_FILE))
                forbiddenSources.from(forbidden.map { layout.projectDirectory.dir("src/$it") })
                shippedSources.from(shipped.map { layout.projectDirectory.dir("src/$it") })
                forbiddenClasses.set(FORBIDDEN_LIBRARY_CLASSES)
                keptNamePatterns.set(WEAR_KEPT_NAME_PATTERNS)
                serializablePackagePrefix.set("pl.thelpy.")
                report.set(layout.buildDirectory.file("reports/release/${variant.name}/r8-output.txt"))
            }
        }
    }
}
