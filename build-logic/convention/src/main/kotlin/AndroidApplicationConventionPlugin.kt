import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import pl.thelpy.convention.TARGET_SDK
import pl.thelpy.convention.configureAndroidCompose
import pl.thelpy.convention.configureDetekt
import pl.thelpy.convention.configureKotlinAndroid
import pl.thelpy.convention.configureThelpyLint
import pl.thelpy.convention.libs
import pl.thelpy.convention.pluginId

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

                buildTypes {
                    getByName("release") {
                        isMinifyEnabled = true
                        isShrinkResources = true
                        proguardFiles(
                            getDefaultProguardFile("proguard-android-optimize.txt"),
                            "proguard-rules.pro",
                        )
                    }
                }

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
