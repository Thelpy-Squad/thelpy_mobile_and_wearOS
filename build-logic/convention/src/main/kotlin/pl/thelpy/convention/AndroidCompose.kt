package pl.thelpy.convention

import com.android.build.api.dsl.CommonExtension
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies

/** Phone Compose: the shared Compose setup plus phone Material 3. */
internal fun Project.configureAndroidCompose(commonExtension: CommonExtension<*, *, *, *, *, *>) {
    configureComposeBase(commonExtension)
    dependencies {
        add("implementation", libs.lib("androidx-compose-material3"))
    }
}

/**
 * Compose for Wear OS (W-001): the shared Compose setup plus Wear Material 3 and Wear foundation. Phone Material 3 is
 * deliberately not added (Wear components only).
 */
internal fun Project.configureWearCompose(commonExtension: CommonExtension<*, *, *, *, *, *>) {
    configureComposeBase(commonExtension)
    dependencies {
        add("implementation", libs.lib("androidx-wear-compose-material3"))
        add("implementation", libs.lib("androidx-wear-compose-foundation"))
        // @WearPreviewDevices / @WearPreviewFontScales.
        add("implementation", libs.lib("androidx-wear-compose-ui-tooling"))
    }
}

private fun Project.configureComposeBase(commonExtension: CommonExtension<*, *, *, *, *, *>) {
    pluginManager.apply(libs.pluginId("kotlin-compose"))
    commonExtension.buildFeatures.compose = true

    dependencies {
        val bom = platform(libs.lib("androidx-compose-bom"))
        add("implementation", bom)
        add("testImplementation", bom)
        add("implementation", libs.lib("androidx-compose-ui"))
        add("implementation", libs.lib("androidx-compose-foundation"))
        add("implementation", libs.lib("androidx-compose-ui-tooling-preview"))
        add("debugImplementation", libs.lib("androidx-compose-ui-tooling"))
        // Registers ComponentActivity so createComposeRule() works under Robolectric.
        add("debugImplementation", libs.lib("androidx-compose-ui-test-manifest"))
    }
}
