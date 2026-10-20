import kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import pl.thelpy.convention.lib
import pl.thelpy.convention.libs
import pl.thelpy.convention.pluginId

/**
 * `:feature:*` = library + Compose + Hilt + tests + the only modules a feature may depend on
 * (`:core:data`, `:core:designsystem`, `:core:model`, `:core:common`; CLAUDE.md "Architecture").
 */
class AndroidFeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("thelpy.android.library.compose")
            pluginManager.apply("thelpy.android.hilt")
            pluginManager.apply("thelpy.android.test")
            // Type-safe navigation routes are @Serializable.
            pluginManager.apply(libs.pluginId("kotlin-serialization"))

            // Coverage of feature ViewModels only (T-005); screens are covered by screenshot tests.
            pluginManager.apply(libs.pluginId("kover"))
            extensions.configure<KoverProjectExtension> {
                reports.filters.includes.classes("*ViewModel", "*ViewModel$*")
            }

            dependencies {
                add("implementation", project(":core:data"))
                add("implementation", project(":core:designsystem"))
                add("implementation", project(":core:model"))
                add("implementation", project(":core:common"))

                add("implementation", libs.lib("androidx-navigation-compose"))
                add("implementation", libs.lib("androidx-hilt-navigation-compose"))
                add("implementation", libs.lib("androidx-lifecycle-runtime-compose"))
                add("implementation", libs.lib("androidx-lifecycle-viewmodel-compose"))
                add("implementation", libs.lib("kotlinx-serialization-json"))
            }
        }
    }
}
