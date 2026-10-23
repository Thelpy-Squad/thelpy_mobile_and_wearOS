package pl.thelpy.convention

import io.github.takahirom.roborazzi.RoborazziExtension
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

/**
 * JVM-side Android tests: JUnit 4 + Robolectric + Roborazzi + Turbine (+ Compose UI tests when Compose is applied).
 * Screenshot baselines are committed in `src/test/screenshots/`. Callers add their shared helper module
 * (`:core:testing` for phone modules, `:core:testing-jvm` for `:wear`).
 */
internal fun Project.configureAndroidUnitTests() {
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
    }

    pluginManager.withPlugin(libs.pluginId("kotlin-compose")) {
        dependencies {
            add("testImplementation", libs.lib("androidx-compose-ui-test-junit4"))
        }
    }
}
