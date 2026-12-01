import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.withType
import pl.thelpy.convention.MergedManifestArgument
import pl.thelpy.convention.TARGET_SDK
import pl.thelpy.convention.configureAndroidUnitTests
import pl.thelpy.convention.configureDetekt
import pl.thelpy.convention.configureKotlinAndroid
import pl.thelpy.convention.configureThelpyLint
import pl.thelpy.convention.configureWearCompose
import pl.thelpy.convention.demo.configureDemoSigning
import pl.thelpy.convention.lib
import pl.thelpy.convention.libs
import pl.thelpy.convention.pluginId
import pl.thelpy.convention.release.configureWearReleaseBuild
import pl.thelpy.convention.signing.configureDebugSigning

/**
 * `:wear` only (W-001): the Galaxy Watch app. Compose for Wear OS, Hilt (KSP), kotlinx.serialization, JVM tests
 * (Robolectric/Roborazzi with `:core:testing-jvm`, not the phone's `:core:testing`).
 *
 * Flavor dimension `sensors`: `sim` (synthetic sensors, always buildable, the gate's variant) and `samsung` (Samsung
 * Health Sensor SDK). No backend flavors: the watch never talks to a server. `release` is minified (W-012,
 * [configureWearReleaseBuild]). Unit tests get the variant's merged manifest as the system property
 * `thelpy.mergedManifest` (MergedManifestTest).
 */
class WearApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply(libs.pluginId("android-application"))
            pluginManager.apply(libs.pluginId("kotlin-android"))
            pluginManager.apply(libs.pluginId("kotlin-serialization"))
            pluginManager.apply("thelpy.android.hilt")
            configureDetekt()

            extensions.configure<ApplicationExtension> {
                configureKotlinAndroid(this)
                configureWearCompose(this)
                defaultConfig.targetSdk = TARGET_SDK
                buildFeatures.buildConfig = true

                flavorDimensions += FLAVOR_DIMENSION
                productFlavors {
                    create(SIM_FLAVOR) { dimension = FLAVOR_DIMENSION }
                    create(SAMSUNG_FLAVOR) { dimension = FLAVOR_DIMENSION }
                }

                // release: R8 + resource shrinking, optional thelpy.signing.* signing, R8 output check (W-012).
                configureWearReleaseBuild(this)
                // Debug builds share one certificate with :app when thelpy.debugKeystore is set (W-002).
                configureDebugSigning(this)
                // -Pthelpy.demo=true: release signed with the debug key, like the other app (D-103).
                configureDemoSigning(this)

                lint {
                    configureThelpyLint(this)
                }
            }

            configureAndroidUnitTests()
            dependencies {
                add("implementation", libs.lib("kotlinx-serialization-json"))
                add("testImplementation", project(":core:testing-jvm"))
            }

            extensions.configure<ApplicationAndroidComponentsExtension> {
                onVariants { variant ->
                    val mergedManifest = MergedManifestArgument(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
                    val testTask = "test${variant.name.replaceFirstChar(Char::uppercase)}UnitTest"
                    tasks.withType<Test>().named { it == testTask }.configureEach {
                        jvmArgumentProviders.add(mergedManifest)
                    }
                }
            }
        }
    }

    private companion object {
        const val FLAVOR_DIMENSION = "sensors"
        const val SIM_FLAVOR = "sim"
        const val SAMSUNG_FLAVOR = "samsung"
    }
}
