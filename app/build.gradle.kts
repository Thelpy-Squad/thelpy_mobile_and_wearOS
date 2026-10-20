import com.android.build.api.variant.BuildConfigField

plugins {
    id("thelpy.android.application")
    id("thelpy.android.hilt")
    id("thelpy.android.test")
    // Type-safe navigation routes (@Serializable) in ThelpyNavHost.
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "pl.thelpy.app"

    defaultConfig {
        applicationId = "pl.thelpy.app"
        versionCode = 1
        versionName = "0.1.0"
    }
}

// BASE_URL per variant (SPEC §2.2). Read lazily: a missing property must never fail configuration.
val mockBaseUrl = "https://mock.thelpy.local/"
val remoteDebugDefaultBaseUrl = "http://10.0.2.2:4010/"
val baseUrlProperty: Provider<String> = providers.gradleProperty("thelpy.baseUrl")

androidComponents {
    onVariants { variant ->
        val baseUrl: Provider<String> =
            when {
                variant.flavorName == "mock" -> provider { mockBaseUrl }
                variant.buildType == "debug" -> baseUrlProperty.orElse(remoteDebugDefaultBaseUrl)
                else -> baseUrlProperty.orElse("")
            }
        variant.buildConfigFields?.put(
            "BASE_URL",
            baseUrl.map { BuildConfigField("String", "\"$it\"", "Backend base URL (SPEC §2.2)") },
        )
    }
}

// remoteRelease requires an HTTPS thelpy.baseUrl; checked at execution time only.
val validateRemoteReleaseBaseUrl =
    tasks.register("validateRemoteReleaseBaseUrl") {
        val url = baseUrlProperty.orElse("")
        doLast {
            val value = url.get()
            require(value.startsWith("https://") && value.endsWith("/")) {
                "remoteRelease needs -Pthelpy.baseUrl=https://.../ (HTTPS, trailing slash), got: \"$value\""
            }
        }
    }
tasks.named { it == "preRemoteReleaseBuild" }.configureEach {
    dependsOn(validateRemoteReleaseBaseUrl)
}

dependencies {
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:today"))
    implementation(project(":feature:rating"))
    implementation(project(":feature:moments"))
    implementation(project(":feature:tasks"))
    implementation(project(":feature:notes"))
    implementation(project(":feature:help"))
    implementation(project(":feature:settings"))

    implementation(project(":core:designsystem"))
    implementation(project(":core:data"))
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    // DI wiring, mock flavor and debug menu only (CLAUDE.md "Architecture").
    implementation(project(":core:notifications"))
    implementation(project(":core:sensors"))
    implementation(project(":core:network"))

    implementation(libs.androidx.activity.compose)
    // MainActivity : FragmentActivity (BiometricPrompt, SPEC §12).
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.navigation.compose)
    // ThelpyApplication is the WorkManager Configuration.Provider with the Hilt worker factory (T-027).
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    implementation(libs.androidx.lifecycle.runtime.compose)
    // Logging facade; a tree is planted in debug builds only (SPEC §12).
    implementation(libs.timber)
}
