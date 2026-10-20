import io.github.takahirom.roborazzi.RoborazziExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import pl.thelpy.convention.lib
import pl.thelpy.convention.libs
import pl.thelpy.convention.pluginId

/**
 * JVM-side Android tests: JUnit 4 + Robolectric + Roborazzi + Turbine. Apply together with an Android plugin.
 * Screenshot baselines are committed in `src/test/screenshots/`.
 *
 * Every module except `:core:testing` itself also gets `testImplementation(project(":core:testing"))`: it carries the
 * shared `robolectric.properties` (SDK, `graphicsMode=NATIVE`), `MainDispatcherRule`, Roborazzi helpers and fakes.
 */
class AndroidTestConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply(libs.pluginId("roborazzi"))

            extensions.configure<RoborazziExtension> {
                outputDir.set(file("src/test/screenshots"))
            }

            dependencies {
                add("testImplementation", libs.lib("junit4"))
                add("testImplementation", libs.lib("robolectric"))
                add("testImplementation", libs.lib("androidx-test-core"))
                add("testImplementation", libs.lib("androidx-test-ext-junit"))
                add("testImplementation", libs.lib("kotlinx-coroutines-test"))
                add("testImplementation", libs.lib("turbine"))
                add("testImplementation", libs.lib("roborazzi"))
                add("testImplementation", libs.lib("roborazzi-compose"))
                add("testImplementation", libs.lib("roborazzi-junit-rule"))
                if (path != TESTING_MODULE) add("testImplementation", project(TESTING_MODULE))
            }

            pluginManager.withPlugin(libs.pluginId("kotlin-compose")) {
                dependencies {
                    add("testImplementation", libs.lib("androidx-compose-ui-test-junit4"))
                }
            }
        }
    }

    private companion object {
        const val TESTING_MODULE = ":core:testing"
    }
}
