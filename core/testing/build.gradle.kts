plugins {
    id("thelpy.android.library.compose")
    id("thelpy.android.test")
}

android {
    namespace = "pl.thelpy.core.testing"
}

// Test helpers for every Android module (added as testImplementation by `thelpy.android.test`).
// The test libraries are `api` so consumers compile against the helper signatures.
dependencies {
    api(project(":core:testing-jvm"))
    implementation(project(":core:model"))
    implementation(project(":core:common"))

    api(libs.junit4)
    api(libs.kotlinx.coroutines.test)
    api(libs.turbine)
    api(libs.robolectric)
    api(libs.androidx.test.core)
    api(libs.roborazzi)
    api(libs.roborazzi.compose)
    api(libs.roborazzi.junit.rule)
    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui.test.junit4)
    // HiltTestApplication, HiltAndroidRule, @TestInstallIn for app-level Robolectric tests.
    api(libs.hilt.android.testing)

    testImplementation(libs.androidx.lifecycle.viewmodel)
}
