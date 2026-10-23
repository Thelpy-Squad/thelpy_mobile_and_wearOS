import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies
import pl.thelpy.convention.configureAndroidUnitTests

/**
 * JVM-side Android tests: JUnit 4 + Robolectric + Roborazzi + Turbine. Apply together with an Android plugin.
 * Screenshot baselines are committed in `src/test/screenshots/`.
 *
 * Every module except `:core:testing` itself also gets `testImplementation(project(":core:testing"))`: it carries the
 * shared `robolectric.properties` (SDK, `graphicsMode=NATIVE`), `MainDispatcherRule`, Roborazzi helpers and fakes.
 * `:wear` does not use this plugin (its convention sets up tests without the phone helpers, W-001).
 */
class AndroidTestConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            configureAndroidUnitTests()

            dependencies {
                if (path != TESTING_MODULE) add("testImplementation", project(TESTING_MODULE))
            }
        }
    }

    private companion object {
        const val TESTING_MODULE = ":core:testing"
    }
}
