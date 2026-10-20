package pl.thelpy.convention

import io.gitlab.arturbosch.detekt.Detekt
import io.gitlab.arturbosch.detekt.extensions.DetektExtension
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.withType
import java.io.File

/**
 * detekt + Compose rules with the shared `config/detekt/detekt.yml` (T-005). The gate runs the type-resolved
 * tasks (`detektMain`, `detektDebug`, `detektMockDebug`, …): `ForbiddenMethodCall` needs type resolution.
 */
internal fun Project.configureDetekt() {
    pluginManager.apply(libs.pluginId("detekt"))

    extensions.configure<DetektExtension> {
        buildUponDefaultConfig = true
        parallel = true
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    }

    dependencies {
        add("detektPlugins", libs.lib("compose-rules-detekt"))
    }

    // detekt 1.23.x embeds Kotlin 2.0.21; KGP 2.3 would otherwise upgrade its compiler (D-004).
    val detektKotlin = libs.findVersion("detektKotlin").get().requiredVersion
    configurations.matching { it.name == "detekt" }.configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group == "org.jetbrains.kotlin") useVersion(detektKotlin)
        }
    }

    tasks.withType<Detekt>().configureEach {
        jvmTarget = KOTLIN_JVM_TARGET.target
        // Generated sources (openapi, KSP, BuildConfig, R) are not ours to lint.
        exclude { element -> element.file.invariantSeparatorsPath.contains("/build/") }
    }
}

private val File.invariantSeparatorsPath: String
    get() = path.replace(File.separatorChar, '/')
