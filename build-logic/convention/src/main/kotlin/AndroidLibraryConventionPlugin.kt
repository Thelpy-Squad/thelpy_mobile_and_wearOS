import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import pl.thelpy.convention.TARGET_SDK
import pl.thelpy.convention.configureDetekt
import pl.thelpy.convention.configureKotlinAndroid
import pl.thelpy.convention.configureThelpyLint
import pl.thelpy.convention.libs
import pl.thelpy.convention.pluginId

/** Unflavored Android library (flavors exist only in `:app`). */
class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply(libs.pluginId("android-library"))
            pluginManager.apply(libs.pluginId("kotlin-android"))
            configureDetekt()

            extensions.configure<LibraryExtension> {
                configureKotlinAndroid(this)
                testOptions.targetSdk = TARGET_SDK
                lint.targetSdk = TARGET_SDK
                configureThelpyLint(lint)
            }
        }
    }
}
