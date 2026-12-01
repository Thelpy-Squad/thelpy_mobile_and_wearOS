import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import pl.thelpy.convention.TARGET_SDK
import pl.thelpy.convention.configureAndroidCompose
import pl.thelpy.convention.configureDetekt
import pl.thelpy.convention.configureKotlinAndroid
import pl.thelpy.convention.configureThelpyLint
import pl.thelpy.convention.demo.configureDemoSigning
import pl.thelpy.convention.libs
import pl.thelpy.convention.pluginId
import pl.thelpy.convention.release.configureReleaseBuild
import pl.thelpy.convention.signing.configureDebugSigning
import pl.thelpy.convention.watch.configureRealWatch

/** `:app` only. Product flavors live here and nowhere else (CLAUDE.md, SPEC §2.2). */
class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply(libs.pluginId("android-application"))
            pluginManager.apply(libs.pluginId("kotlin-android"))
            configureDetekt()

            extensions.configure<ApplicationExtension> {
                configureKotlinAndroid(this)
                configureAndroidCompose(this)
                defaultConfig.targetSdk = TARGET_SDK
                buildFeatures.buildConfig = true

                flavorDimensions += FLAVOR_DIMENSION
                productFlavors {
                    create("mock") {
                        dimension = FLAVOR_DIMENSION
                        applicationIdSuffix = ".mock"
                        resValue("string", "app_name", "Thelpy Mock")
                    }
                    create("remote") {
                        dimension = FLAVOR_DIMENSION
                        resValue("string", "app_name", "Thelpy")
                    }
                }

                // release (R8 full mode, resource shrinking, optional signing) + check-only releaseCheck (T-083).
                configureReleaseBuild(this)
                // Debug builds share one certificate with :wear when thelpy.debugKeystore is set (W-002).
                configureDebugSigning(this)
                // -Pthelpy.demo=true: release signed with the debug key, like the other app (D-103).
                configureDemoSigning(this)
                // Watch source per variant: simulated (mock) or the real watch (remote; mockDebug with
                // -Pthelpy.realWatch=true, D-082). After configureReleaseBuild: needs every build type.
                configureRealWatch(this)

                // lintMockDebug in :app also covers library modules (SPEC §2.2).
                lint {
                    configureThelpyLint(this)
                    checkDependencies = true
                }
            }
        }
    }

    private companion object {
        const val FLAVOR_DIMENSION = "backend"
    }
}
